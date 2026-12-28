import { Component, OnInit, inject, output, signal } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { firstValueFrom, forkJoin } from 'rxjs';

export interface ManagedJdbcDriver {
  id: number;
  databaseEngine: string;
  driverLocation: string;
  driverClass: string;
  enabled: boolean;
}

@Component({ selector: 'app-jdbc-drivers', imports: [ReactiveFormsModule], templateUrl: './jdbc-drivers.html' })
export class JdbcDrivers implements OnInit {
  private readonly http = inject(HttpClient);
  readonly sessionExpired = output<void>();
  readonly drivers = signal<ManagedJdbcDriver[]>([]);
  readonly locations = signal<string[]>([]);
  readonly selected = signal<ManagedJdbcDriver | null>(null);
  readonly loaded = signal(false);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = signal('');
  readonly validationErrors = signal<[string, string][]>([]);
  readonly form = new FormGroup({
    databaseEngine: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(200)] }),
    driverLocation: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(4000),
      Validators.pattern(/^(?!.*(?:^|\/)\.{1,2}(?:\/|$))[^/\\:?#\x00-\x1f\x7f]+(?:\/[^/\\:?#\x00-\x1f\x7f]+)*\.jar$/),
      control => !control.value || this.locations().includes(control.value) ? null : { unavailable: true }] }),
    driverClass: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(300),
      Validators.pattern(/^[A-Za-z_$][A-Za-z0-9_$]*(\.[A-Za-z_$][A-Za-z0-9_$]*)*$/)] })
  });

  ngOnInit(): void { void this.load(); }

  async load(): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true);
    this.loaded.set(false);
    this.clearMessages();
    try {
      const { drivers, locations } = await firstValueFrom(forkJoin({
        drivers: this.http.get<ManagedJdbcDriver[]>('/api/admin/jdbc-drivers'),
        locations: this.http.get<string[]>('/api/admin/jdbc-drivers/locations')
      }));
      this.drivers.set(drivers);
      this.locations.set(locations);
      this.form.controls.driverLocation.updateValueAndValidity();
      this.loaded.set(true);
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  selectDriver(id: number): void {
    if (this.busy()) return;
    this.clearMessages();
    const driver = this.drivers().find(item => item.id === id) ?? null;
    this.selected.set(driver);
    this.form.reset({ databaseEngine: driver?.databaseEngine ?? '', driverLocation: driver?.driverLocation ?? '',
      driverClass: driver?.driverClass ?? '' });
  }

  cloneDriver(): void {
    const driver = this.selected();
    if (!driver || this.busy()) return;
    this.clearMessages();
    this.selected.set(null);
    this.form.reset({ databaseEngine: driver.databaseEngine, driverLocation: driver.driverLocation,
      driverClass: driver.driverClass });
    this.message.set('Driver properties copied. Save to create a new disabled JDBC driver.');
  }

  async save(): Promise<void> {
    if (this.busy() || !this.loaded()) return;
    this.clearMessages();
    this.form.markAllAsTouched();
    if (this.form.invalid) { this.error.set('Enter a database engine, select an installed JDBC driver JAR, and provide its driver class.'); return; }
    const editing = this.selected();
    const body = this.form.getRawValue();
    this.busy.set(true);
    try {
      const saved = await firstValueFrom(editing
        ? this.http.put<ManagedJdbcDriver>(`/api/admin/jdbc-drivers/${editing.id}`, body)
        : this.http.post<ManagedJdbcDriver>('/api/admin/jdbc-drivers', body));
      this.drivers.update(items => [...items.filter(item => item.id !== saved.id), saved]
        .sort((left, right) => left.databaseEngine.localeCompare(right.databaseEngine)));
      this.selected.set(saved);
      this.form.reset(body);
      this.message.set(editing ? 'JDBC driver updated.' : 'JDBC driver created disabled. Enable it when its JAR and class are ready.');
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  async setEnabled(enabled: boolean): Promise<void> {
    const driver = this.selected();
    if (!driver || this.busy()) return;
    this.clearMessages();
    this.busy.set(true);
    try {
      await firstValueFrom(this.http.put<void>(`/api/admin/jdbc-drivers/${driver.id}/enabled`, { enabled }));
      const updated = { ...driver, enabled };
      this.selected.set(updated);
      this.drivers.update(items => items.map(item => item.id === driver.id ? updated : item));
      this.message.set(enabled ? 'JDBC driver enabled and available to database connections.' : 'JDBC driver disabled.');
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  private clearMessages(): void { this.error.set(''); this.message.set(''); this.validationErrors.set([]); }

  private showError(error: unknown): void {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 401) { this.sessionExpired.emit(); return; }
      this.validationErrors.set(Object.entries(error.error?.errors ?? {}));
      this.error.set(error.error?.message ?? error.error?.detail ?? (error.status === 403
        ? 'Only administrators can manage JDBC drivers.' : 'Unable to load or save JDBC drivers. Please try again.'));
    } else { this.error.set('Unable to complete the request. Please try again.'); }
  }
}
