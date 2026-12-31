import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TeamSummary, TeamSummaryData } from './team-summary';

describe('Team summary', () => {
  let fixture: ComponentFixture<TeamSummary>;
  let summary: TeamSummary;
  let http: HttpTestingController;
  const data: TeamSummaryData[] = [{
    id: 8, name: 'Research', enabled: true,
    databases: [{ id: 4, title: 'Research DB', enabled: false }],
    users: [
      { id: 9, username: 'analyst', enabled: false, roles: 'QUERY USER' },
      { id: 10, username: 'maintainer', enabled: true, roles: 'QUERY USER, TEAM MAINTAINER' }
    ],
    queries: [{ id: 12, title: 'Weekly status', databaseTitle: 'Research DB', enabled: false, scheduled: true,
      runsLast7Days: 6, runsLast30Days: 18, runsAllTime: 250 }]
  }];

  beforeEach(async () => {
    await TestBed.configureTestingModule({ imports: [TeamSummary], providers: [provideHttpClient(), provideHttpClientTesting()] }).compileComponents();
    fixture = TestBed.createComponent(TeamSummary);
    summary = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne('/api/maintainer/summary').flush(data);
    await fixture.whenStable();
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('shows database, team users with role types, and query activity totals', () => {
    expect(fixture.nativeElement.textContent).toContain('Research DB');
    expect(fixture.nativeElement.textContent).toContain('analyst');
    expect(fixture.nativeElement.textContent).toContain('QUERY USER');
    expect(fixture.nativeElement.textContent).toContain('TEAM MAINTAINER');
    expect(fixture.nativeElement.textContent).toContain('maintainer');
    expect(fixture.nativeElement.textContent).toContain('Weekly status');
    expect(fixture.nativeElement.textContent).toContain('Scheduled');
    expect(fixture.nativeElement.textContent).toContain('6');
    expect(fixture.nativeElement.textContent).toContain('18');
    expect(fixture.nativeElement.textContent).toContain('250');
    expect(fixture.nativeElement.textContent).toContain('Disabled');
  });

  it('retains the selection when a refreshed response contains the same team', async () => {
    summary.selectedTeamId.set(8);
    const loading = summary.load();
    http.expectOne('/api/maintainer/summary').flush(data);
    await loading;
    expect(summary.selectedTeamId()).toBe(8);
  });
});
