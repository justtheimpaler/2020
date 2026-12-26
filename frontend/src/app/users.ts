import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { firstValueFrom } from 'rxjs';
import type { AdminCatalog } from './admin';

export type UserRole = 'USER' | 'MAINTAINER' | 'ADMIN';
export interface ManagedAccount {
  id: number; username: string; enabled: boolean; role: UserRole; databaseIds: number[];
}
export interface StatusPeriod {
  id: number; enabled: boolean; from: string; until: string | null; changedBy: string | null;
  source: 'MIGRATION' | 'CREATED' | 'STATUS_CHANGED';
}

@Component({ selector: 'app-users', imports: [ReactiveFormsModule, DatePipe], templateUrl: './users.html' })
export class Users implements OnInit {
  private readonly http = inject(HttpClient);
  readonly currentUsername = input.required<string>();
  readonly sessionExpired = output<void>();
  readonly usersChanged = output<void>();
  readonly users = signal<ManagedAccount[]>([]);
  readonly databases = signal<AdminCatalog['databases']>([]);
  readonly selected = signal<ManagedAccount | null>(null);
  readonly databaseIds = signal<number[]>([]);
  readonly history = signal<StatusPeriod[]>([]);
  readonly historyLoaded = signal(false);
  readonly loaded = signal(false);
  readonly ssoEnabled = signal<boolean | null>(null);
  readonly automaticPassword = signal(false);
  readonly passwordEditable = computed(() => this.ssoEnabled() && (this.selected() !== null || !this.automaticPassword()));
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = signal('');
  readonly validationErrors = signal<[string, string][]>([]);
  readonly form = new FormGroup({
    username: new FormControl('', { nonNullable: true, validators: [Validators.required,
      Validators.pattern(/^[A-Za-z0-9][A-Za-z0-9._@-]{5,99}$/)] }),
    password: new FormControl('', { nonNullable: true, validators: [Validators.minLength(6), Validators.maxLength(72)] }),
    role: new FormControl<UserRole>('USER', { nonNullable: true, validators: [Validators.required] })
  });

  ngOnInit(): void { void this.load(); }

  async load(): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true);
    this.loaded.set(false);
    this.clearMessages();
    try {
      const [users, catalog, settings] = await Promise.all([
        firstValueFrom(this.http.get<ManagedAccount[]>('/api/admin/users')),
        firstValueFrom(this.http.get<AdminCatalog>('/api/admin/catalog')),
        firstValueFrom(this.http.get<{ ssoEnabled: boolean; automaticPassword: boolean }>('/api/admin/users/settings'))
      ]);
      this.users.set(users);
      this.databases.set(catalog.databases);
      this.ssoEnabled.set(settings.ssoEnabled);
      this.automaticPassword.set(settings.automaticPassword);
      this.configurePasswordControl();
      this.loaded.set(true);
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  async selectUser(id: number): Promise<void> {
    if (this.busy()) return;
    this.clearMessages();
    const user = this.users().find(user => user.id === id) ?? null;
    this.selected.set(user);
    this.form.reset({ username: user?.username ?? '', password: '', role: user?.role ?? 'USER' });
    this.configurePasswordControl();
    this.databaseIds.set([...(user?.databaseIds ?? [])]);
    this.history.set([]);
    this.historyLoaded.set(false);
    if (!user) return;
    await this.reloadHistory();
  }

  async reloadHistory(): Promise<void> {
    const user = this.selected();
    if (!user || this.busy()) return;
    this.busy.set(true);
    this.clearMessages();
    try { await this.fetchHistory(user.id); }
    catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  changeRole(): void {
    if (this.form.controls.role.value !== 'MAINTAINER') this.databaseIds.set([]);
  }

  toggleDatabase(id: number, checkbox: HTMLInputElement): void {
    if (this.busy() || this.form.controls.role.value !== 'MAINTAINER') {
      checkbox.checked = this.databaseIds().includes(id); return;
    }
    this.databaseIds.update(ids => checkbox.checked ? [...new Set([...ids, id])] : ids.filter(value => value !== id));
  }

  async save(): Promise<void> {
    if (this.busy() || !this.loaded()) return;
    this.clearMessages();
    this.form.markAllAsTouched();
    const editing = this.selected();
    const fields = this.form.getRawValue();
    if (this.form.invalid || (this.passwordEditable() && !editing && !fields.password)) {
      this.error.set(this.passwordEditable()
        ? 'Enter a valid username (at least 6 characters), user type, and password (at least 6 characters for new or reset passwords).'
        : 'Enter a valid username (at least 6 characters) and user type.'); return;
    }
    if (editing?.username === this.currentUsername() && fields.role !== 'ADMIN') {
      this.error.set('You cannot remove your own administrator role.'); return;
    }
    this.busy.set(true);
    try {
      const body = { username: fields.username, role: fields.role,
        ...(this.passwordEditable() ? { password: fields.password } : {}),
        databaseIds: fields.role === 'MAINTAINER' ? this.databaseIds() : [] };
      const saved = await firstValueFrom(editing
        ? this.http.put<ManagedAccount>(`/api/admin/users/${editing.id}`, body)
        : this.http.post<ManagedAccount>('/api/admin/users', body));
      this.users.update(users => [...users.filter(user => user.id !== saved.id), saved]
        .sort((left, right) => left.username.localeCompare(right.username)));
      this.selected.set(saved);
      this.databaseIds.set([...saved.databaseIds]);
      this.form.reset({ username: saved.username, role: saved.role, password: '' });
      this.configurePasswordControl();
      this.message.set(editing ? 'User updated.' : 'User created and enabled.');
      if (editing?.username === this.currentUsername() && (saved.username !== editing.username || body.password)) {
        this.sessionExpired.emit(); return;
      }
      await this.fetchHistory(saved.id);
      this.usersChanged.emit();
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  async setEnabled(enabled: boolean): Promise<void> {
    const user = this.selected();
    if (!user || this.busy() || (!enabled && user.username === this.currentUsername())) return;
    this.busy.set(true);
    this.clearMessages();
    try {
      await firstValueFrom(this.http.put<void>(`/api/admin/users/${user.id}/enabled`, { enabled }));
      const updated = { ...user, enabled };
      this.selected.set(updated);
      this.users.update(users => users.map(item => item.id === user.id ? updated : item));
      this.message.set(enabled ? 'User enabled.' : 'User disabled. Existing sessions are no longer valid.');
      await this.fetchHistory(user.id);
      this.usersChanged.emit();
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  private configurePasswordControl(): void {
    if (this.passwordEditable()) this.form.controls.password.enable();
    else {
      this.form.controls.password.reset('');
      this.form.controls.password.disable();
    }
  }

  private async fetchHistory(id: number): Promise<void> {
    this.historyLoaded.set(false);
    this.history.set([]);
    this.history.set(await firstValueFrom(this.http.get<StatusPeriod[]>(`/api/admin/users/${id}/history`)));
    this.historyLoaded.set(true);
  }

  private clearMessages(): void { this.error.set(''); this.message.set(''); this.validationErrors.set([]); }

  private showError(error: unknown): void {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 401) { this.sessionExpired.emit(); return; }
      this.validationErrors.set(Object.entries(error.error?.errors ?? {}));
      this.error.set(error.error?.message ?? error.error?.detail ?? (error.status === 403
        ? 'Only administrators can manage users.' : 'Unable to load or save users. Please try again.'));
    } else { this.error.set('Unable to complete the request. Please try again.'); }
  }
}