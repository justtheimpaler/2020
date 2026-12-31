import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { RoleGrant, RoleGrants } from './role-grants';

describe('Role grant management', () => {
  let fixture: ComponentFixture<RoleGrants>;
  let page: RoleGrants;
  let http: HttpTestingController;
  const active: RoleGrant = { id: 8, userId: 7, username: 'alice1', roleId: 31, roleName: 'Sales Maintainer', role: 'TEAM MAINTAINER', teamId: 3,
    teamName: 'Sales Team', grantedBy: 1, grantedAt: '2026-12-01T10:00:00', revokedBy: null, revokedAt: null };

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

  it('lists role grant history without a duplicate account selector', () => {
    expect(fixture.nativeElement.querySelector('#role-grants-title').textContent).toBe('Roles');
    expect(fixture.nativeElement.querySelector('#grant-user')).toBeNull();
    expect(fixture.nativeElement.querySelector('#grant-role').options[0].textContent.trim()).toBe('--- Select a role ---');
    expect(fixture.nativeElement.textContent).toContain('Sales Team');
    expect(fixture.nativeElement.textContent).toContain('Granted By');
    expect(fixture.nativeElement.querySelector('tbody').textContent).toContain('#1');
    expect(page.effectiveStatus(active)).toBe('Active');
  });

  it('filters grant history by the shared selected account', () => {
    page.grants.set([active, { ...active, id: 9, userId: 8, username: 'bob123' }]);
    fixture.componentRef.setInput('selectedUser', { id: 7, username: 'alice1', enabled: true });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('tbody tr')).toHaveLength(1);
    expect(fixture.nativeElement.querySelector('tbody').textContent).toContain('alice1');
    expect(fixture.nativeElement.querySelector('tbody').textContent).not.toContain('bob123');
  });

  it('marks grants ineffective when their team or user is disabled', () => {
    page.roles.set([{ id: 31, name: 'Sales Maintainer', role: 'TEAM MAINTAINER', teamId: 3, teamName: 'Sales Team', enabled: false }]);
    expect(page.effectiveStatus(active)).toBe('Role disabled');
    page.users.set([{ id: 7, username: 'alice1', enabled: false }]);
    expect(page.effectiveStatus(active)).toBe('User disabled');
  });

  it('assigns the selected named role to a user', async () => {
    fixture.componentRef.setInput('selectedUser', { id: 7, username: 'alice1', enabled: true });
    page.form.setValue({ roleId: 32 });
    const saving = page.grantRole();
    const request = http.expectOne('/api/admin/grants');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ userId: 7, roleId: 32 });
    request.flush({ ...active, id: 9, roleId: 32, roleName: 'System Admin', role: 'ADMIN', teamId: null, teamName: null });
    await saving;
    expect(page.grants()[0].role).toBe('ADMIN');
    expect(page.message()).toContain('Role granted');
  });

  it('requires a shared account selection and named role', async () => {
    page.form.setValue({ roleId: null });
    await page.grantRole();
    http.expectNone('/api/admin/grants');
    expect(page.error()).toContain('named role');
    fixture.componentRef.setInput('selectedUser', { id: 7, username: 'alice1', enabled: true });
    await page.grantRole();
    http.expectNone('/api/admin/grants');
    expect(page.error()).toContain('named role');
  });

  it('revokes an active grant and preserves it in the local history', async () => {
    const revoking = page.revoke(active);
    const request = http.expectOne('/api/admin/grants/8');
    expect(request.request.method).toBe('DELETE');
    request.flush({ ...active, revokedBy: 1, revokedAt: '2026-12-02T10:00:00' });
    await revoking;
    expect(page.grants()[0].revokedAt).not.toBeNull();
    expect(page.message()).toContain('Role revoked');
  });

  it('lets maintainers select New User and enter a username for role granting', async () => {
    fixture.componentRef.setInput('maintainerMode', true);
    const loading = page.load();
    http.expectOne('/api/admin/grants').flush({
      users: [],
      roles: [{ id: 31, name: 'Sales Viewer', role: 'QUERY USER', teamId: 3, teamName: 'Sales Team', enabled: true }],
      grants: []
    });
    await loading;
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#team-member').options[0].textContent.trim()).toBe('--- New User ---');
    expect(fixture.nativeElement.querySelector('#team-user-lookup')).not.toBeNull();
    page.usernameLookup.set('bob123');
    page.form.setValue({ roleId: 31 });
    const assigning = page.grantRole();
    const request = http.expectOne('/api/admin/grants');
    expect(request.request.body).toEqual({ username: 'bob123', roleId: 31 });
    request.flush({ ...active, id: 12, userId: 9, username: 'bob123', roleId: 31, roleName: 'Sales Viewer', role: 'QUERY USER' });
    await assigning;
    expect(page.selectedMember()?.username).toBe('bob123');
    expect(page.message()).toContain('Role granted');
  });

  it('shows only the selected existing user’s grants and hides the new username input', async () => {
    fixture.componentRef.setInput('maintainerMode', true);
    const loading = page.load();
    const other: RoleGrant = { ...active, id: 9, userId: 8, username: 'other1' };
    http.expectOne('/api/admin/grants').flush({
      users: [{ id: 7, username: 'alice1', enabled: true }, { id: 8, username: 'other1', enabled: true }],
      roles: [{ id: 31, name: 'Sales Maintainer', role: 'TEAM MAINTAINER', teamId: 3, teamName: 'Sales Team', enabled: true }],
      grants: [active, other]
    });
    await loading;
    page.selectMember(7);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#team-user-lookup')).toBeNull();
    expect(fixture.nativeElement.querySelectorAll('tbody tr')).toHaveLength(1);
    expect(fixture.nativeElement.querySelector('tbody').textContent).toContain('alice1');
    expect(fixture.nativeElement.querySelector('tbody').textContent).not.toContain('other1');
    expect(fixture.nativeElement.textContent).toContain('Revoke');
  });

  it('creates team role definitions and toggles their enabled state', async () => {
    fixture.componentRef.setInput('maintainerMode', true);
    const loading = page.load();
    http.expectOne('/api/admin/grants').flush({ users: [], roles: [], grants: [] });
    await loading;
    page.newRoleName.set('Sales Viewer');
    const creating = page.createRole();
    const createRequest = http.expectOne('/api/admin/grants/roles');
    expect(createRequest.request.body).toEqual({ name: 'Sales Viewer', role: 'QUERY USER' });
    createRequest.flush({ id: 41, name: 'Sales Viewer', role: 'QUERY USER', teamId: 3, teamName: 'Sales', enabled: true });
    await creating;
    const toggling = page.toggleRole(page.roles()[0]);
    const updateRequest = http.expectOne('/api/admin/grants/roles/41');
    expect(updateRequest.request.method).toBe('PUT');
    expect(updateRequest.request.body).toEqual({ name: 'Sales Viewer', enabled: false });
    updateRequest.flush({ id: 41, name: 'Sales Viewer', role: 'QUERY USER', teamId: 3, teamName: 'Sales', enabled: false });
    await toggling;
    expect(page.roles()[0].enabled).toBe(false);
  });
});
