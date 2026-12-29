import { Component, OnInit, inject, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { firstValueFrom } from 'rxjs';

export type GrantRole = 'ADMIN' | 'MAINTAINER' | 'REPORTER';
export interface GrantUser { id: number; username: string; enabled: boolean }
export interface GrantTeam { id: number; name: string; enabled: boolean }
export interface RoleGrant {
  id: number; userId: number; username: string; role: GrantRole; teamId: number | null; teamName: string | null;
  grantedAt: string; revokedAt: string | null;
}
interface GrantCatalog { users: GrantUser[]; teams: GrantTeam[]; grants: RoleGrant[] }

@Component({ selector: 'app-role-grants', imports: [ReactiveFormsModule, DatePipe], templateUrl: './role-grants.html' })
export class RoleGrants implements OnInit {
  private readonly http = inject(HttpClient);
  readonly sessionExpired = output<void>();
  readonly users = signal<GrantUser[]>([]);
  readonly teams = signal<GrantTeam[]>([]);
  readonly grants = signal<RoleGrant[]>([]);
  readonly loaded = signal(false);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = signal('');
  readonly validationErrors = signal<[string, string][]>([]);
  readonly form = new FormGroup({
    userId: new FormControl<number | null>(null, { validators: [Validators.required, Validators.min(1)] }),
    role: new FormControl<GrantRole | null>(null, { validators: [Validators.required] }),
    teamId: new FormControl<number | null>(null)
  });

  ngOnInit(): void { void this.load(); }

  async load(): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true); this.clearMessages(); this.loaded.set(false);
    try {
      const catalog = await firstValueFrom(this.http.get<GrantCatalog>('/api/admin/grants'));
      this.users.set(catalog.users); this.teams.set(catalog.teams); this.grants.set(catalog.grants); this.loaded.set(true);
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  roleChanged(): void {
    if (this.form.controls.role.value === 'ADMIN') this.form.controls.teamId.reset(null);
    this.form.controls.teamId.updateValueAndValidity();
  }

  async grantRole(): Promise<void> {
    if (this.busy() || !this.loaded()) return;
    this.clearMessages(); this.form.markAllAsTouched();
    const value = this.form.getRawValue();
    if (!value.userId || !value.role || (value.role !== 'ADMIN' && !value.teamId)) {
      this.error.set('Select a user, role, and team for maintainer or reporter grants.'); return;
    }
    this.busy.set(true);
    try {
      const saved = await firstValueFrom(this.http.post<RoleGrant>('/api/admin/grants', {
        userId: value.userId, role: value.role, teamId: value.role === 'ADMIN' ? null : value.teamId
      }));
      this.grants.update(items => [saved, ...items]);
      this.form.reset({ userId: null, role: null, teamId: null });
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
    if (grant.teamId !== null && !this.teams().find(team => team.id === grant.teamId)?.enabled) return 'Team disabled';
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
