import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { RoleGrant, RoleGrants } from './role-grants';

describe('Role grant management', () => {
  let fixture: ComponentFixture<RoleGrants>;
  let page: RoleGrants;
  let http: HttpTestingController;
  const active: RoleGrant = { id: 8, userId: 7, username: 'alice1', roleId: 31, roleName: 'Sales Maintainer', role: 'TEAM MAINTAINER', teamId: 3,
    teamName: 'Sales Team', grantedAt: '2026-12-01T10:00:00', revokedAt: null };

  beforeEach(async () => {
    await TestBed.configureTestingModule({ imports: [RoleGrants], providers: [provideHttpClient(), provideHttpClientTesting()] }).compileComponents();
    fixture = TestBed.createComponent(RoleGrants); page = fixture.componentInstance; http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne('/api/admin/grants').flush({
      users: [{ id: 7, username: 'alice1', enabled: true }],
      roles: [{ id: 31, name: 'Sales Maintainer', role: 'TEAM MAINTAINER', teamId: 3, teamName: 'Sales Team', enabled: true },
        { id: 32, name: 'System Admin', role: 'ADMIN', teamId: null, teamName: null, enabled: true }], grants: [active]
    });
    await fixture.whenStable(); fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('lists role grant history and uses initial selector prompts', () => {
    expect(fixture.nativeElement.querySelector('#role-grants-title').textContent).toBe('Grant or Revoke Roles');
    expect(fixture.nativeElement.querySelector('#grant-user').options[0].textContent.trim()).toBe('--- Select a user ---');
    expect(fixture.nativeElement.querySelector('#grant-role').options[0].textContent.trim()).toBe('--- Select a role ---');
    expect(fixture.nativeElement.textContent).toContain('Sales Team');
    expect(page.effectiveStatus(active)).toBe('Active');
  });

  it('marks grants ineffective when their team or user is disabled', () => {
    page.roles.set([{ id: 31, name: 'Sales Maintainer', role: 'TEAM MAINTAINER', teamId: 3, teamName: 'Sales Team', enabled: false }]);
    expect(page.effectiveStatus(active)).toBe('Role disabled');
    page.users.set([{ id: 7, username: 'alice1', enabled: false }]);
    expect(page.effectiveStatus(active)).toBe('User disabled');
  });

  it('assigns the selected named role to a user', async () => {
    page.form.setValue({ userId: 7, roleId: 32 });
    const saving = page.grantRole();
    const request = http.expectOne('/api/admin/grants');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ userId: 7, roleId: 32 });
    request.flush({ ...active, id: 9, roleId: 32, roleName: 'System Admin', role: 'ADMIN', teamId: null, teamName: null });
    await saving;
    expect(page.grants()[0].role).toBe('ADMIN');
    expect(page.message()).toContain('Role granted');
  });

  it('requires both a user and named role', async () => {
    page.form.setValue({ userId: 7, roleId: null });
    await page.grantRole();
    http.expectNone('/api/admin/grants');
    expect(page.error()).toContain('named role');
  });

  it('revokes an active grant and preserves it in the local history', async () => {
    const revoking = page.revoke(active);
    const request = http.expectOne('/api/admin/grants/8');
    expect(request.request.method).toBe('DELETE');
    request.flush({ ...active, revokedAt: '2026-12-02T10:00:00' });
    await revoking;
    expect(page.grants()[0].revokedAt).not.toBeNull();
    expect(page.message()).toContain('Role revoked');
  });
});
