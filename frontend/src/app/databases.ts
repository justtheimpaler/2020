import { Component, OnInit, inject, input, output, signal } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { firstValueFrom, forkJoin } from 'rxjs';
import type { ManagedJdbcDriver } from './jdbc-drivers';
import type { TeamSummaryData } from './team-summary';
import { TeamContext } from './team-context';
import { ColorSelect } from './color-select';

export interface ManagedDatabase {
  id: number; title: string; url: string; username: string; teamId: number;
  jdbcDriverId: number; enabled: boolean;
  foregroundColorId: number; backgroundColorId: number; accentColorId: number;
}

interface ManagedColor { id: number; rbg: string; lightColor: boolean; vividColor: boolean }

interface DatabaseTeam { id: number; name: string; enabled: boolean }

@Component({ selector: 'app-databases', imports: [ReactiveFormsModule, ColorSelect], templateUrl: './databases.html' })
export class Databases implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly teamContext = inject(TeamContext);
  readonly activeTeam = this.teamContext.activeTeam;
  readonly maintainerMode = input(false);
  readonly sessionExpired = output<void>();
  readonly databasesChanged = output<void>();
  readonly databases = signal<ManagedDatabase[]>([]);
  readonly jdbcDrivers = signal<ManagedJdbcDriver[]>([]);
  readonly colors = signal<ManagedColor[]>([]);
  readonly teams = signal<DatabaseTeam[]>([]);
  readonly selected = signal<ManagedDatabase | null>(null);
  readonly loaded = signal(false);
  readonly busy = signal(false);
  readonly enabling = signal(false);
  readonly error = signal('');
  readonly message = signal('');
  readonly validationErrors = signal<[string, string][]>([]);
  readonly form = new FormGroup({
    title: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(100)] }),
    foregroundColorId: new FormControl<number | null>(null, [Validators.required,
      control => control.value == null || this.colors().some(color => color.id === control.value) ? null : { unavailable: true }]),
    backgroundColorId: new FormControl<number | null>(null, [Validators.required,
      control => control.value == null || this.colors().some(color => color.id === control.value) ? null : { unavailable: true }]),
    accentColorId: new FormControl<number | null>(null, [Validators.required,
      control => control.value == null || this.colors().some(color => color.id === control.value) ? null : { unavailable: true }]),
    url: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.pattern(/^jdbc:.+/), Validators.maxLength(4000)] }),
    username: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(200)] }),
    password: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(4096)] }),
    clearPassword: new FormControl(false, { nonNullable: true }),
    teamId: new FormControl<number | null>(null, { validators: [Validators.required,
      control => control.value == null || this.teams().some(team => team.id === control.value) ? null : { unavailable: true }] }),
    jdbcDriverId: new FormControl<number | null>(null, { validators: [Validators.required,
      control => control.value == null || this.jdbcDrivers().some(driver => driver.id === control.value) ? null : { unavailable: true }] })
  });

  ngOnInit(): void { void this.load(); }

  async load(): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true);
    this.loaded.set(false);
    this.clearMessages();
    try {
      const { databases, drivers, colors, teams } = await firstValueFrom(forkJoin({
        databases: this.http.get<ManagedDatabase[]>('/api/admin/databases'),
        drivers: this.http.get<ManagedJdbcDriver[]>('/api/admin/databases/drivers'),
        colors: this.http.get<ManagedColor[]>('/api/admin/databases/colors'),
        teams: this.maintainerMode()
          ? this.http.get<TeamSummaryData[]>('/api/maintainer/summary')
          : this.http.get<DatabaseTeam[]>('/api/admin/teams')
      }));
      this.databases.set(databases);
      this.jdbcDrivers.set(drivers);
      this.colors.set(colors);
      for (const control of [this.form.controls.foregroundColorId, this.form.controls.backgroundColorId, this.form.controls.accentColorId]) {
        control.updateValueAndValidity({ emitEvent: false });
      }
      if (!this.selected()) this.setDefaultColors();
      this.teams.set(teams.map(team => ({ id: team.id, name: team.name, enabled: team.enabled })));
      if (this.maintainerMode() && this.activeTeam()) this.form.controls.teamId.setValue(this.activeTeam()!.id);
      this.form.controls.teamId.updateValueAndValidity();
      this.form.controls.jdbcDriverId.updateValueAndValidity();
      this.loaded.set(true);
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  selectDatabase(id: number): void {
    if (this.busy()) return;
    this.clearMessages();
    const database = this.databases().find(item => item.id === id) ?? null;
    this.selected.set(database);
    this.resetForm(database);
  }

  cloneDatabase(): void {
    const database = this.selected();
    if (!database || this.busy()) return;
    this.clearMessages();
    this.selected.set(null);
    this.form.reset({ title: `${database.title.slice(0, 94)} (copy)`, ...this.databaseColors(database), url: database.url,
      username: database.username, password: '', clearPassword: false, teamId: database.teamId, jdbcDriverId: database.jdbcDriverId });
    this.message.set('Connection details copied. Enter a password if needed, then add the new database.');
  }

  async save(): Promise<void> {
    if (this.busy() || !this.loaded()) return;
    this.clearMessages();
    this.form.markAllAsTouched();
    if (this.form.invalid) { this.error.set('Enter a title, JDBC URL, username, select all three database colors, and select an enabled JDBC driver.'); return; }
    const editing = this.selected();
    const { clearPassword, teamId, ...fields } = this.form.getRawValue();
    const body = { ...fields, ...(!editing && this.maintainerMode() ? {} : { teamId }),
      password: clearPassword ? '' : (fields.password || (editing ? null : '')) };
    this.busy.set(true);
    try {
      const saved = await firstValueFrom(editing
        ? this.http.put<ManagedDatabase>(`/api/admin/databases/${editing.id}`, body)
        : this.http.post<ManagedDatabase>('/api/admin/databases', body));
      this.databases.update(items => [...items.filter(item => item.id !== saved.id), saved]
        .sort((left, right) => left.title.localeCompare(right.title)));
      this.selected.set(saved);
      this.resetForm(saved);
      this.message.set(editing ? 'Database updated.' : 'Database created disabled. Enable it when its driver and connection details are ready.');
      this.databasesChanged.emit();
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  async setEnabled(enabled: boolean): Promise<void> {
    const database = this.selected();
    if (!database || this.busy()) return;
    this.clearMessages();
    this.busy.set(true);
    this.enabling.set(enabled);
    try {
      await firstValueFrom(this.http.put<void>(`/api/admin/databases/${database.id}/enabled`, { enabled }));
      const updated = { ...database, enabled };
      this.selected.set(updated);
      this.databases.update(items => items.map(item => item.id === database.id ? updated : item));
      this.message.set(enabled ? 'Database enabled.' : 'Database disabled. Interactive and scheduled queries are blocked.');
      this.databasesChanged.emit();
    } catch (error) { this.showError(error); }
    finally {
      this.enabling.set(false);
      this.busy.set(false);
    }
  }

  private resetForm(database: ManagedDatabase | null): void {
    this.form.reset({ title: database?.title ?? '',
      ...this.databaseColors(database),
      url: database?.url ?? '', username: database?.username ?? '', password: '', clearPassword: false,
      teamId: database?.teamId ?? null, jdbcDriverId: database?.jdbcDriverId ?? null });
  }

  private databaseColors(database: ManagedDatabase | null) {
    const defaults = database ? null : this.randomDefaultColors();
    return {
      foregroundColorId: database?.foregroundColorId ?? defaults?.foregroundColorId ?? null,
      backgroundColorId: database?.backgroundColorId ?? defaults?.backgroundColorId ?? null,
      accentColorId: database?.accentColorId ?? defaults?.accentColorId ?? null
    };
  }

  colorValue(id: number | null, fallback: string): string {
    return this.colors().find(color => color.id === id)?.rbg.trim() || fallback;
  }

  private setDefaultColors(): void {
    const defaults = this.randomDefaultColors();
    const fields = ['foregroundColorId', 'backgroundColorId', 'accentColorId'] as const;
    for (const field of fields) {
      const control = this.form.controls[field];
      if (!this.colors().some(color => color.id === control.value)) control.setValue(defaults[field]);
    }
  }

  private randomDefaultColors() {
    const vivid = this.colors().filter(color => color.vividColor);
    const light = this.colors().filter(color => color.lightColor);
    const foreground = this.randomColor(vivid);
    const accent = this.randomColor(vivid.filter(color => color.id !== foreground?.id));
    return {
      foregroundColorId: foreground?.id ?? null,
      backgroundColorId: this.randomColor(light)?.id ?? null,
      accentColorId: accent?.id ?? null
    };
  }

  private randomColor(colors: ManagedColor[]): ManagedColor | undefined {
    return colors.length ? colors[Math.floor(Math.random() * colors.length)] : undefined;
  }

  private clearMessages(): void { this.error.set(''); this.message.set(''); this.validationErrors.set([]); }

  private showError(error: unknown): void {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 401) { this.form.controls.password.reset(); this.sessionExpired.emit(); return; }
      this.validationErrors.set(Object.entries(error.error?.errors ?? {}));
      this.error.set(error.error?.message ?? error.error?.detail ?? (error.status === 403
        ? 'You can manage databases only for teams assigned to your maintainer role.' : 'Unable to load or save databases. Please try again.'));
    } else { this.error.set('Unable to complete the request. Please try again.'); }
  }
}