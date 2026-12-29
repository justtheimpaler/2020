import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ManagedTeam, Teams } from './teams';

describe('Team management', () => {
  let fixture: ComponentFixture<Teams>;
  let teams: Teams;
  let http: HttpTestingController;
  const existing: ManagedTeam = { id: 3, name: 'Sales Team', enabled: true, createdAt: '2026-12-01T10:00:00',
    createdBy: 1, modifiedAt: null, modifiedBy: null };

  beforeEach(async () => {
    await TestBed.configureTestingModule({ imports: [Teams], providers: [provideHttpClient(), provideHttpClientTesting()] }).compileComponents();
    fixture = TestBed.createComponent(Teams); teams = fixture.componentInstance; http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne('/api/admin/teams').flush([existing]);
    await fixture.whenStable(); fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('lists teams and shows the new-team prompt', () => {
    expect(fixture.nativeElement.querySelector('#teams-title').textContent).toBe('Manage Teams');
    expect(fixture.nativeElement.querySelector('#manage-team').options[0].textContent.trim()).toBe('--- New team ---');
    expect(fixture.nativeElement.textContent).toContain('Sales Team');
  });

  it('creates enabled teams with their audit metadata', async () => {
    teams.form.controls.name.setValue('Research Team');
    const saving = teams.save();
    const request = http.expectOne('/api/admin/teams');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ name: 'Research Team', enabled: true });
    request.flush({ ...existing, id: 4, name: 'Research Team' });
    await saving; fixture.detectChanges();
    expect(teams.teams().map(team => team.name)).toEqual(['Research Team', 'Sales Team']);
    expect(teams.message()).toBe('Team created.');
  });

  it('updates team name and enabled state without deleting grants', async () => {
    teams.selectTeam(existing.id);
    teams.form.setValue({ name: 'Sales', enabled: false });
    const saving = teams.save();
    const request = http.expectOne('/api/admin/teams/3');
    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toEqual({ name: 'Sales', enabled: false });
    request.flush({ ...existing, name: 'Sales', enabled: false, modifiedAt: '2026-12-02T10:00:00', modifiedBy: 1 });
    await saving;
    expect(teams.selected()?.enabled).toBe(false);
    expect(teams.message()).toBe('Team updated.');
  });
});
