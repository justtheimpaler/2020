import { Component, OnInit, inject, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { firstValueFrom } from 'rxjs';

export interface ManagedTeam {
  id: number; name: string; enabled: boolean; createdAt: string; createdBy: number;
  modifiedAt: string | null; modifiedBy: number | null;
}

@Component({ selector: 'app-teams', imports: [ReactiveFormsModule, DatePipe], templateUrl: './teams.html' })
export class Teams implements OnInit {
  private readonly http = inject(HttpClient);
  readonly sessionExpired = output<void>();
  readonly teams = signal<ManagedTeam[]>([]);
  readonly selected = signal<ManagedTeam | null>(null);
  readonly loaded = signal(false);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = signal('');
  readonly validationErrors = signal<[string, string][]>([]);
  readonly form = new FormGroup({
    name: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(100)] }),
    enabled: new FormControl(true, { nonNullable: true })
  });

  ngOnInit(): void { void this.load(); }

  async load(): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true); this.clearMessages(); this.loaded.set(false);
    try {
      this.teams.set(await firstValueFrom(this.http.get<ManagedTeam[]>('/api/admin/teams')));
      this.loaded.set(true);
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  selectTeam(id: number): void {
    const team = this.teams().find(item => item.id === id) ?? null;
    this.selected.set(team);
    this.form.reset({ name: team?.name ?? '', enabled: team?.enabled ?? true });
    this.clearMessages();
  }

  async save(): Promise<void> {
    if (this.busy() || !this.loaded()) return;
    this.form.markAllAsTouched(); this.clearMessages();
    if (this.form.invalid) { this.error.set('Enter a team name of at most 100 characters.'); return; }
    const selected = this.selected();
    this.busy.set(true);
    try {
      const saved = await firstValueFrom(selected
        ? this.http.put<ManagedTeam>(`/api/admin/teams/${selected.id}`, this.form.getRawValue())
        : this.http.post<ManagedTeam>('/api/admin/teams', this.form.getRawValue()));
      this.teams.update(items => [...items.filter(item => item.id !== saved.id), saved]
        .sort((left, right) => left.name.localeCompare(right.name)));
      this.selectTeam(saved.id);
      this.message.set(selected ? 'Team updated.' : 'Team created.');
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  private clearMessages(): void { this.error.set(''); this.message.set(''); this.validationErrors.set([]); }

  private showError(error: unknown): void {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 401) { this.sessionExpired.emit(); return; }
      this.validationErrors.set(Object.entries(error.error?.errors ?? {}));
      this.error.set(error.error?.message ?? error.error?.detail ?? (error.status === 403
        ? 'Only administrators can manage teams.' : 'Unable to load or save teams. Please try again.'));
    } else this.error.set('Unable to complete the request. Please try again.');
  }
}
