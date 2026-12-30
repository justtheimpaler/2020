import { Injectable, inject, signal } from '@angular/core';
import { HttpInterceptorFn } from '@angular/common/http';

export interface MaintainedTeam { id: number; name: string; enabled: boolean }

@Injectable({ providedIn: 'root' })
export class TeamContext {
  readonly activeTeam = signal<MaintainedTeam | null>(null);

  setActiveTeam(team: MaintainedTeam | null): void { this.activeTeam.set(team); }

}

export const activeTeamInterceptor: HttpInterceptorFn = (request, next) => {
  const team = inject(TeamContext).activeTeam();
  return next(team ? request.clone({ setHeaders: { 'X-Active-Team': String(team.id) } }) : request);
};
