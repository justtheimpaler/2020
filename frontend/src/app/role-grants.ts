import { Component, OnInit, inject, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { firstValueFrom } from 'rxjs';

export type GrantRole = 'ADMIN' | 'TEAM MAINTAINER' | 'QUERY_USER';
export interface GrantUser { id: number; username: string; enabled: boolean }
export interface GrantRoleDefinition { id: number; name: string; role: GrantRole; teamId: number | null; teamName: string | null; enabled: boolean }
export interface RoleGrant {
  id: number; userId: number; username: string; roleId: number; roleName: string; role: GrantRole;
  teamId: number | null; teamName: string | null;
  grantedAt: string; revokedAt: string | null;
}
interface GrantCatalog { users: GrantUser[]; roles: GrantRoleDefinition[]; grants: RoleGrant[] }

@Component({ selector: 'app-role-grants', imports: [ReactiveFormsModule, DatePipe], templateUrl: './role-grants.html' })
export class RoleGrants implements OnInit {
  private readonly http = inject(HttpClient);
  readonly sessionExpired = output<void>();
  readonly users = signal<GrantUser[]>([]);
  readonly roles = signal<GrantRoleDefinition[]>([]);
  readonly grants = signal<RoleGrant[]>([]);
  readonly loaded = signal(false);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = signal('');
  readonly validationErrors = signal<[string, string][]>([]);
  readonly form = new FormGroup({
    userId: new FormControl<number | null>(null, { validators: [Validators.required, Validators.min(1)] }),
    roleId: new FormControl<number | null>(null, { validators: [Validators.required] })
  });

  ngOnInit(): void { void this.load(); }

  async load(): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true); this.clearMessages(); this.loaded.set(false);
    try {
      const catalog = await firstValueFrom(this.http.get<GrantCatalog>('/api/admin/grants'));
      this.users.set(catalog.users); this.roles.set(catalog.roles); this.grants.set(catalog.grants); this.loaded.set(true);
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  async grantRole(): Promise<void> {
    if (this.busy() || !this.loaded()) return;
    this.clearMessages(); this.form.markAllAsTouched();
    const value = this.form.getRawValue();
    if (!value.userId || !value.roleId) {
      this.error.set('Select a user and named role.'); return;
    }
    this.busy.set(true);
    try {
      const saved = await firstValueFrom(this.http.post<RoleGrant>('/api/admin/grants', {
        userId: value.userId, roleId: value.roleId
      }));
      this.grants.update(items => [saved, ...items]);
      this.form.reset({ userId: null, roleId: null });
      this.message.set('Role granted. The user must sign in again for the change to take effect.');
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  async revoke(grant: RoleGrant): Promise<void> {
    if (this.busy() || grant.revokedAt) return;
    this.clearMessages(); this.busy.set(true);
    try {
      const revoked = await firstValueFrom(this.http.delete<RoleGrant>(`/api/admin/grants/${grant.id}`));
      this.grants.update(items => items.map(item => item.id === grant.id ? revoked : item));
      this.message.set('Role revoked. The user’s existing session has been invalidated.');
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  effectiveStatus(grant: RoleGrant): string {
    if (grant.revokedAt) return 'Revoked';
    if (!this.users().find(user => user.id === grant.userId)?.enabled) return 'User disabled';
    const role = this.roles().find(item => item.id === grant.roleId);
    if (role && !role.enabled) return 'Role disabled';
    if (grant.teamId !== null && !role?.teamId) return 'Role unavailable';
    if (grant.teamId !== null && !this.roles().some(item => item.teamId === grant.teamId && item.enabled)) return 'Team disabled';
    return 'Active';
  }

  private clearMessages(): void { this.error.set(''); this.message.set(''); this.validationErrors.set([]); }

  private showError(error: unknown): void {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 401) { this.sessionExpired.emit(); return; }
      this.validationErrors.set(Object.entries(error.error?.errors ?? {}));
      this.error.set(error.error?.message ?? error.error?.detail ?? (error.status === 403
        ? 'Only administrators can manage role grants.' : 'Unable to load or save role grants. Please try again.'));
    } else this.error.set('Unable to complete the request. Please try again.');
  }
}
