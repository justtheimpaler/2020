import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { firstValueFrom } from 'rxjs';

export type GrantRole = 'ADMIN' | 'TEAM MAINTAINER' | 'QUERY USER';
export interface GrantUser { id: number; username: string; enabled: boolean }
export interface GrantRoleDefinition {
  id: number; name: string; role: GrantRole; teamId: number | null; teamName: string | null; enabled: boolean;
  createdBy?: string | null; createdAt?: string | null; modifiedBy?: string | null; modifiedAt?: string | null;
}
export interface GrantTeam { id: number; name: string; enabled: boolean }
export interface RoleGrant {
  id: number; userId: number; username: string; roleId: number; roleName: string; role: GrantRole;
  teamId: number | null; teamName: string | null;
  grantedBy: number; grantedAt: string; revokedBy: number | null; revokedAt: string | null;
}
interface GrantCatalog { users: GrantUser[]; roles: GrantRoleDefinition[]; grants: RoleGrant[] }

@Component({ selector: 'app-role-grants', imports: [ReactiveFormsModule, DatePipe], templateUrl: './role-grants.html' })
export class RoleGrants implements OnInit {
  private readonly http = inject(HttpClient);
  readonly maintainerMode = input(false);
  readonly roleManagementMode = input(false);
  readonly activeTeamId = input<number | null>(null);
  readonly sessionExpired = output<void>();
  readonly grantsChanged = output<void>();
  readonly roleDefinitionsChanged = output<void>();
  readonly selectedUser = input<GrantUser | null>(null);
  readonly selectedMember = signal<GrantUser | null>(null);
  readonly activeUser = computed(() => this.maintainerMode() ? this.selectedMember() : this.selectedUser());
  readonly usernameLookup = signal('');
  readonly newRoleName = signal('');
  readonly newRoleType = signal<GrantRole>('QUERY USER');
  readonly selectedTeamId = signal<number | null>(null);
  readonly teams = signal<GrantTeam[]>([]);
  readonly creationTeamId = computed(() => this.maintainerMode() ? this.activeTeamId() : this.selectedTeamId());
  readonly users = signal<GrantUser[]>([]);
  readonly roles = signal<GrantRoleDefinition[]>([]);
  readonly visibleRoleDefinitions = computed(() => this.maintainerMode()
    ? this.roles().filter(role => role.role !== 'TEAM MAINTAINER') : this.roles());
  readonly grants = signal<RoleGrant[]>([]);
  readonly visibleGrants = computed(() => {
    const userId = this.activeUser()?.id;
    if (this.maintainerMode() && userId === undefined) return [];
    return userId === undefined ? this.grants() : this.grants().filter(grant => grant.userId === userId);
  });
  readonly loaded = signal(false);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = signal('');
  readonly validationErrors = signal<[string, string][]>([]);
  readonly form = new FormGroup({
    roleId: new FormControl<number | null>(null, { validators: [Validators.required] })
  });

  ngOnInit(): void { void this.load(); }

  async load(): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true); this.clearMessages(); this.loaded.set(false);
    try {
      let catalog: GrantCatalog;
      let teams: GrantTeam[] = [];
      if (this.roleManagementMode() && !this.maintainerMode()) {
        [catalog, teams] = await Promise.all([
          firstValueFrom(this.http.get<GrantCatalog>('/api/admin/grants')),
          firstValueFrom(this.http.get<GrantTeam[]>('/api/admin/teams'))
        ]);
      } else catalog = await firstValueFrom(this.http.get<GrantCatalog>('/api/admin/grants'));
      this.users.set(catalog.users); this.roles.set(catalog.roles); this.grants.set(catalog.grants); this.loaded.set(true);
      this.teams.set(teams);
      if (this.roleManagementMode() && !this.maintainerMode()) {
        const selectedTeamId = this.selectedTeamId();
        const selectedTeam = teams.find(team => team.id === selectedTeamId && team.enabled);
        this.selectedTeamId.set(selectedTeam?.id ?? teams.find(team => team.enabled)?.id ?? null);
      }
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  async grantRole(): Promise<void> {
    if (this.busy() || !this.loaded()) return;
    this.clearMessages(); this.form.markAllAsTouched();
    const user = this.activeUser();
    const username = this.usernameLookup().trim() || user?.username || '';
    const { roleId } = this.form.getRawValue();
    if ((!this.maintainerMode() && !user) || (this.maintainerMode() && !/^[A-Za-z0-9][A-Za-z0-9._@-]{5,99}$/.test(username)) || !roleId) {
      this.error.set('Select a user and named role.'); return;
    }
    this.busy.set(true);
    try {
      const saved = await firstValueFrom(this.http.post<RoleGrant>('/api/admin/grants', {
        ...(this.maintainerMode() ? { username } : { userId: user!.id }), roleId
      }));
      this.grants.update(items => [saved, ...items]);
      if (this.maintainerMode()) {
        const selected = { id: saved.userId, username: saved.username, enabled: true };
        this.users.update(items => [...items.filter(item => item.id !== selected.id), selected]
          .sort((left, right) => left.username.localeCompare(right.username)));
        this.selectedMember.set(selected);
        this.usernameLookup.set('');
      }
      this.form.reset({ roleId: null });
      this.message.set('Role granted. The user must sign in again for the change to take effect.');
      this.grantsChanged.emit();
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  async createRole(): Promise<void> {
    if (this.busy() || !this.loaded()) return;
    const name = this.newRoleName().trim();
    if (!name || name.length > 100) { this.error.set('Enter a role name of at most 100 characters.'); return; }
    const roleType = this.maintainerMode() ? 'QUERY USER' : this.newRoleType();
    const teamId = roleType === 'ADMIN' ? null : this.creationTeamId();
    if (roleType !== 'ADMIN' && teamId === null) { this.error.set('Select a team for this role.'); return; }
    if (roleType === 'TEAM MAINTAINER' && teamId !== null && this.hasEnabledMaintainer(teamId)) {
      this.error.set('This team already has an enabled Team Maintainer role. Disable it before creating another.'); return;
    }
    this.busy.set(true); this.clearMessages();
    try {
      const role = await firstValueFrom(this.http.post<GrantRoleDefinition>('/api/admin/grants/roles', {
        name, role: roleType, teamId
      }));
      this.roles.update(items => [...items, role].sort((a, b) => a.name.localeCompare(b.name)));
      this.newRoleName.set('');
      this.message.set('Role created.');
      this.roleDefinitionsChanged.emit();
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  async toggleRole(role: GrantRoleDefinition): Promise<void> {
    if (this.busy()) return;
    if (!role.enabled && role.role === 'TEAM MAINTAINER' && role.teamId !== null && this.hasEnabledMaintainer(role.teamId)) {
      this.error.set('This team already has an enabled Team Maintainer role.'); return;
    }
    this.busy.set(true); this.clearMessages();
    try {
      const saved = await firstValueFrom(this.http.put<GrantRoleDefinition>(`/api/admin/grants/roles/${role.id}`, {
        name: role.name, enabled: !role.enabled
      }));
      this.roles.update(items => items.map(item => item.id === saved.id ? saved : item));
      this.message.set(saved.enabled ? 'Role enabled.' : 'Role disabled.');
      this.roleDefinitionsChanged.emit();
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  selectMember(id: number): void {
    this.selectedMember.set(this.users().find(user => user.id === id) ?? null);
    this.usernameLookup.set('');
    this.clearMessages();
  }

  hasEnabledMaintainer(teamId: number): boolean {
    return this.roles().some(role => role.role === 'TEAM MAINTAINER' && role.teamId === teamId && role.enabled);
  }

  async revoke(grant: RoleGrant): Promise<void> {
    if (this.busy() || grant.revokedAt) return;
    this.clearMessages(); this.busy.set(true);
    try {
      const revoked = await firstValueFrom(this.http.delete<RoleGrant>(`/api/admin/grants/${grant.id}`));
      this.grants.update(items => items.map(item => item.id === grant.id ? revoked : item));
      this.message.set('Role revoked. The user’s existing session has been invalidated.');
      this.grantsChanged.emit();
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
        ? 'You can manage only roles in teams assigned to your maintainer role.' : 'Unable to load or save role grants. Please try again.'));
    } else this.error.set('Unable to complete the request. Please try again.');
  }
}
