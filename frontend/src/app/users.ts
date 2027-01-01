import { Component, ElementRef, OnChanges, OnInit, SimpleChanges, afterRenderEffect, computed, inject, input, output, signal, viewChild } from '@angular/core';
import { DatePipe } from '@angular/common';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { firstValueFrom } from 'rxjs';

export type UserRole = 'ADMIN' | 'TEAM MAINTAINER' | 'QUERY USER';
export interface TeamUser { id: number; username: string; enabled: boolean; roles: string | null }
export interface TeamOption { id: number; name: string; enabled: boolean }
export interface TeamRole { id: number; name: string; role: UserRole; teamId: number | null; teamName: string | null; enabled: boolean }
export interface TeamGrant {
  id: number; userId: number; roleId: number; roleName: string; role: UserRole;
  grantedBy: string; grantedAt: string; revokedBy: string | null; revokedAt: string | null;
}
interface TeamCatalog { users: { id: number; username: string; enabled: boolean }[]; roles: TeamRole[]; grants: TeamGrant[] }

@Component({ selector: 'app-users', imports: [ReactiveFormsModule, DatePipe], templateUrl: './users.html' })
export class Users implements OnInit, OnChanges {
  private readonly http = inject(HttpClient);
  private readonly historyDialog = viewChild<ElementRef<HTMLElement>>('historyDialog');
  private historyTrigger: HTMLButtonElement | null = null;
  readonly currentUsername = input.required<string>();
  readonly adminMode = input(false);
  readonly teamId = input<number | null>(null);
  readonly sessionExpired = output<void>();
  readonly usersChanged = output<void>();
  readonly teams = signal<TeamOption[]>([]);
  readonly selectedTeamId = signal<number | null>(null);
  readonly users = signal<TeamUser[]>([]);
  readonly roles = signal<TeamRole[]>([]);
  readonly grants = signal<TeamGrant[]>([]);
  readonly selectedUserId = signal<number | null>(null);
  readonly historyVisible = signal(false);
  readonly selectedUser = computed(() => this.users().find(user => user.id === this.selectedUserId()) ?? null);
  readonly activeGrants = computed(() => this.grants().filter(grant => grant.userId === this.selectedUserId() && !grant.revokedAt));
  readonly historyGrants = computed(() => this.grants().filter(grant => grant.userId === this.selectedUserId()));
  readonly availableRoles = computed(() => {
    const granted = new Set(this.activeGrants().map(grant => grant.roleId));
    return this.roles().filter(role => role.enabled && !granted.has(role.id));
  });
  readonly loaded = signal(false);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = signal('');
  readonly validationErrors = signal<[string, string][]>([]);
  readonly addForm = new FormGroup({ username: new FormControl('', { nonNullable: true,
    validators: [Validators.required, Validators.pattern(/^[A-Za-z0-9][A-Za-z0-9._@-]{5,99}$/)] }) });
  readonly grantForm = new FormGroup({ roleId: new FormControl<number | null>(null, { validators: [Validators.required] }) });

  constructor() {
    afterRenderEffect(() => {
      if (this.historyVisible()) this.historyDialog()?.nativeElement.focus();
    });
  }

  ngOnInit(): void { void this.load(); }

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['teamId'] && !changes['teamId'].firstChange && !this.adminMode())
      void this.selectTeam(this.teamId() ?? 0);
  }

  async load(): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true); this.loaded.set(false); this.clearMessages();
    try {
      if (this.adminMode()) {
        this.teams.set(await firstValueFrom(this.http.get<TeamOption[]>('/api/admin/teams')));
        const selected = this.teams().find(team => team.id === this.selectedTeamId() && team.enabled)
          ?? this.teams().find(team => team.enabled) ?? null;
        this.selectedTeamId.set(selected?.id ?? null);
      } else this.selectedTeamId.set(this.teamId());
      await this.loadTeam();
      this.loaded.set(true);
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  async selectTeam(id: number): Promise<void> {
    if (this.busy()) return;
    this.selectedTeamId.set(id || null);
    this.selectedUserId.set(null);
    this.historyVisible.set(false);
    this.grantForm.reset({ roleId: null });
    this.loaded.set(false); this.clearMessages(); this.busy.set(true);
    try { await this.loadTeam(); this.loaded.set(true); }
    catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  selectUser(id: number): void {
    this.selectedUserId.set(id || null);
    this.historyVisible.set(false);
    this.grantForm.reset({ roleId: null });
    this.clearMessages();
  }

  openGrantHistory(trigger: HTMLButtonElement): void {
    this.historyTrigger = trigger;
    this.historyVisible.set(true);
  }

  closeGrantHistory(): void {
    this.historyVisible.set(false);
    this.historyTrigger?.focus();
    this.historyTrigger = null;
  }

  async addUser(): Promise<void> {
    if (this.busy() || !this.loaded()) return;
    this.clearMessages(); this.addForm.markAllAsTouched();
    const username = this.addForm.controls.username.value.trim();
    if (this.addForm.invalid || !this.selectedTeamId()) { this.error.set('Enter a valid username and select a team.'); return; }
    this.busy.set(true);
    try {
      const created = await firstValueFrom(this.http.post<TeamUser>(this.teamUrl(), { username }));
      this.users.update(items => [...items.filter(item => item.id !== created.id), created]
        .sort((a, b) => a.username.localeCompare(b.username)));
      this.selectedUserId.set(created.id);
      this.historyVisible.set(false);
      this.addForm.reset({ username: '' });
      this.message.set('User added to this team.');
      this.usersChanged.emit();
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  async grantRole(): Promise<void> {
    const user = this.selectedUser();
    const roleId = this.grantForm.controls.roleId.value;
    if (this.busy() || !this.loaded() || !user || !roleId) return;
    this.clearMessages(); this.busy.set(true);
    try {
      await firstValueFrom(this.http.post<TeamGrant>('/api/admin/grants', { userId: user.id, roleId }));
      await this.loadTeam();
      this.grantForm.reset({ roleId: null });
      this.message.set('Role granted.');
      this.usersChanged.emit();
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  async revoke(grant: TeamGrant): Promise<void> {
    if (this.busy() || grant.revokedAt) return;
    this.clearMessages(); this.busy.set(true);
    try {
      await firstValueFrom(this.http.delete<TeamGrant>(`/api/admin/grants/${grant.id}`));
      this.grants.update(items => items.filter(item => item.id !== grant.id));
      await this.loadTeam();
      this.grantForm.reset({ roleId: null });
      this.message.set('Role revoked. Its grant history is retained.');
      this.usersChanged.emit();
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  private async loadTeam(): Promise<void> {
    if (!this.selectedTeamId()) { this.users.set([]); this.roles.set([]); this.grants.set([]); return; }
    const params = this.adminMode() ? `?teamId=${this.selectedTeamId()}` : '';
    const [users, catalog] = await Promise.all([
      firstValueFrom(this.http.get<TeamUser[]>(`/api/admin/users/team${params}`)),
      firstValueFrom(this.http.get<TeamCatalog>(`/api/admin/grants/team${params}`))
    ]);
    this.users.set(users);
    this.roles.set(catalog.roles);
    this.grants.set(catalog.grants);
    if (!users.some(user => user.id === this.selectedUserId())) this.selectedUserId.set(users[0]?.id ?? null);
  }

  private teamUrl(): string { return `/api/admin/users/team?teamId=${this.selectedTeamId()}`; }
  private clearMessages(): void { this.error.set(''); this.message.set(''); this.validationErrors.set([]); }
  private showError(error: unknown): void {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 401) { this.sessionExpired.emit(); return; }
      this.validationErrors.set(Object.entries(error.error?.errors ?? {}));
      this.error.set(error.error?.message ?? error.error?.detail ?? (error.status === 403
        ? 'You can manage users only in the selected team.' : 'Unable to load or save team users. Please try again.'));
    } else this.error.set('Unable to complete the request. Please try again.');
  }
}