import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TeamGrant, TeamUser, Users } from './users';

describe('Team user management', () => {
  let fixture: ComponentFixture<Users>;
  let page: Users;
  let http: HttpTestingController;
  const user: TeamUser = { id: 7, username: 'alice1', enabled: true, roles: 'QUERY USER' };
  const grant: TeamGrant = { id: 8, userId: 7, roleId: 31, roleName: 'Sales Viewer', role: 'QUERY USER',
    grantedBy: 'root01', grantedAt: '2026-12-01T10:00:00', revokedBy: null, revokedAt: null };
  const oldGrant: TeamGrant = { ...grant, id: 6, grantedBy: 'admin01', grantedAt: '2026-11-01T10:00:00',
    revokedBy: 'root01', revokedAt: '2026-11-02T10:00:00' };
  const catalog = { users: [{ id: 7, username: 'alice1', enabled: true }],
    roles: [{ id: 31, name: 'Sales Viewer', role: 'QUERY USER' as const, teamId: 3, teamName: 'Sales', enabled: true }], grants: [grant, oldGrant] };

  beforeEach(async () => {
    await TestBed.configureTestingModule({ imports: [Users], providers: [provideHttpClient(), provideHttpClientTesting()] }).compileComponents();
    fixture = TestBed.createComponent(Users); page = fixture.componentInstance; http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('currentUsername', 'root01');
    fixture.componentRef.setInput('adminMode', true);
    const loading = page.load();
    fixture.detectChanges();
    http.expectOne('/api/admin/teams').flush([{ id: 3, name: 'Sales', enabled: true }]);
    await Promise.resolve();
    await Promise.resolve();
    http.expectOne('/api/admin/users/team?teamId=3').flush([user]);
    http.expectOne('/api/admin/grants/team?teamId=3').flush(catalog);
    await loading; fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('starts with Add user and lists team users with comma-separated roles', () => {
    const text = fixture.nativeElement.textContent;
    expect(page.selectedTeamId()).toBe(3);
    expect(text.indexOf('Add user')).toBeLessThan(text.indexOf('Users roles'));
    expect(text.indexOf('Users roles')).toBeLessThan(text.indexOf('Grant roles'));
    expect(fixture.nativeElement.querySelector('#users-team').value).toBe('3');
    expect(fixture.nativeElement.querySelector('[aria-labelledby="users-roles-title"] tbody').textContent).toContain('QUERY USER');
    expect(fixture.nativeElement.querySelector('#grant-team-user').value).toBe('7');
    expect(fixture.nativeElement.querySelector('[aria-labelledby="grant-team-roles-title"] tbody').textContent).toContain('root01');
    const historyButton: HTMLButtonElement = fixture.nativeElement.querySelector('.grant-history-toggle');
    expect(historyButton.textContent.trim()).toBe('View grant history');
    historyButton.click(); fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[aria-labelledby="grant-team-roles-title"] tbody tr').textContent).not.toContain('admin01');
    const historyTable = fixture.nativeElement.querySelector('.grant-history-dialog tbody');
    expect(historyTable.querySelectorAll('tr')).toHaveLength(2);
    expect(historyTable.textContent).toContain('admin01');
    expect(historyTable.textContent).toContain('root01');
    expect(fixture.nativeElement.querySelector('.grant-history-dialog thead').textContent).not.toContain('Status');
    expect(fixture.nativeElement.querySelector('.grant-history-dialog').getAttribute('aria-modal')).toBe('true');
    fixture.nativeElement.querySelector('.grant-history-dialog').dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.grant-history-dialog')).toBeNull();
    expect(document.activeElement).toBe(historyButton);
  });

  it('warns a maintainer before changing their own roles, but not for others or admins', () => {
    fixture.componentRef.setInput('adminMode', false);
    fixture.componentRef.setInput('currentUsername', 'alice1');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.notice.warning').textContent)
      .toContain('Changing your own roles will immediately log you out');

    fixture.componentRef.setInput('currentUsername', 'boss01');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.notice.warning')).toBeNull();

    fixture.componentRef.setInput('adminMode', true);
    fixture.componentRef.setInput('currentUsername', 'alice1');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.notice.warning')).toBeNull();
  });

  it('creates a team member with only a username and team scope', async () => {
    page.addForm.controls.username.setValue('bob123');
    const saving = page.addUser();
    const request = http.expectOne('/api/admin/users/team?teamId=3');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ username: 'bob123' });
    request.flush({ id: 9, username: 'bob123', enabled: true, roles: null });
    await saving; fixture.detectChanges();
    expect(page.selectedUserId()).toBe(9);
    expect(page.message()).toContain('added');
  });

  it('offers only ungranted roles and preserves revoked history when granting again', async () => {
    page.selectUser(7);
    fixture.detectChanges();
    expect(page.availableRoles()).toEqual([]);
    const revoking = page.revoke(grant);
    http.expectOne('/api/admin/grants/8').flush({ ...grant, revokedBy: 'root01', revokedAt: '2026-12-02T10:00:00' });
    await Promise.resolve();
    http.expectOne('/api/admin/users/team?teamId=3').flush([{ ...user, roles: null }]);
    http.expectOne('/api/admin/grants/team?teamId=3').flush({ ...catalog, grants: [] });
    await revoking; fixture.detectChanges();
    expect(page.availableRoles().map(role => role.id)).toEqual([31]);
    page.grantForm.controls.roleId.setValue(31);
    const granting = page.grantRole();
    const request = http.expectOne('/api/admin/grants');
    expect(request.request.body).toEqual({ userId: 7, roleId: 31 });
    request.flush({ ...grant, id: 10, grantedAt: '2026-12-03T10:00:00' });
    await Promise.resolve();
    const reloadUsers = http.expectOne('/api/admin/users/team?teamId=3');
    const reloadGrants = http.expectOne('/api/admin/grants/team?teamId=3');
    reloadUsers.flush([{ ...user, roles: 'QUERY USER' }]);
    reloadGrants.flush({ ...catalog, grants: [{ ...grant, id: 10, grantedAt: '2026-12-03T10:00:00' }] });
    await granting;
    expect(page.activeGrants().map(item => item.id)).toEqual([10]);
  });

  it('scopes maintainer API requests to the active team header context', async () => {
    const maintainer = TestBed.createComponent(Users);
    maintainer.componentRef.setInput('currentUsername', 'boss01');
    maintainer.componentRef.setInput('teamId', 3);
    maintainer.detectChanges();
    http.expectOne('/api/admin/users/team').flush([user]);
    http.expectOne('/api/admin/grants/team').flush(catalog);
    await maintainer.whenStable();
    maintainer.destroy();
  });
});
