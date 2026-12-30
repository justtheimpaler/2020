import { Component, OnInit, inject, input, output, signal } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { firstValueFrom } from 'rxjs';

export interface TeamDatabaseSummary { id: number; title: string; enabled: boolean }
export interface TeamUserSummary { id: number; username: string; enabled: boolean; roles: string }
export interface TeamQuerySummary {
  id: number; title: string; databaseTitle: string; enabled: boolean; scheduled: boolean;
  runsLast7Days: number; runsLast30Days: number; runsAllTime: number;
}
export interface TeamSummaryData {
  id: number; name: string; enabled: boolean; databases: TeamDatabaseSummary[];
  users: TeamUserSummary[]; queries: TeamQuerySummary[];
}

@Component({ selector: 'app-team-summary', templateUrl: './team-summary.html' })
export class TeamSummary implements OnInit {
  private readonly http = inject(HttpClient);
  readonly databasesOnly = input(false);
  readonly usersAndRolesOnly = input(false);
  readonly sessionExpired = output<void>();
  readonly teams = signal<TeamSummaryData[]>([]);
  readonly selectedTeamId = signal<number | null>(null);
  readonly busy = signal(false);
  readonly loaded = signal(false);
  readonly error = signal('');
  readonly selectedTeam = () => this.teams().find(team => team.id === this.selectedTeamId()) ?? null;

  ngOnInit(): void { void this.load(); }

  async load(): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true); this.loaded.set(false); this.error.set('');
    try {
      const teams = await firstValueFrom(this.http.get<TeamSummaryData[]>('/api/maintainer/summary'));
      this.teams.set(teams);
      if (!teams.some(team => team.id === this.selectedTeamId())) this.selectedTeamId.set(teams[0]?.id ?? null);
      this.loaded.set(true);
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 401) this.sessionExpired.emit();
      else this.error.set(error instanceof HttpErrorResponse
        ? error.error?.message ?? error.error?.detail ?? 'Unable to load the team summary. Please try again.'
        : 'Unable to load the team summary. Please try again.');
    } finally { this.busy.set(false); }
  }
}
