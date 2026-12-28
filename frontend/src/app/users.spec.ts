import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ManagedAccount, StatusPeriod, Users } from './users';

describe('User management', () => {
  let fixture: ComponentFixture<Users>;
  let users: Users;
  let http: HttpTestingController;
  const alice: ManagedAccount = { id: 7, username: 'alice1', enabled: true, role: 'MAINTAINER', databaseIds: [2] };
  const root: ManagedAccount = { id: 1, username: 'root01', enabled: true, role: 'ADMIN', databaseIds: [] };
  const history: StatusPeriod[] = [{ id: 1, enabled: true, from: '2026-12-01T10:00:00Z', until: null,
    changedBy: null, source: 'MIGRATION' }];

  beforeEach(async () => {
    TestBed.configureTestingModule({ imports: [Users], providers: [provideHttpClient(), provideHttpClientTesting()] });
    fixture = TestBed.createComponent(Users);
    users = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('currentUsername', 'root01');
    fixture.detectChanges();
    http.expectOne('/api/admin/users').flush([alice, root]);
    http.expectOne('/api/admin/catalog').flush({ users: [], queries: [], databases: [
      { id: 1, title: 'Accounting', enabled: true }, { id: 2, title: 'Sales', enabled: true }
    ] });
    http.expectOne('/api/admin/users/settings').flush({ ssoEnabled: true, automaticPassword: false });
    await Promise.resolve();
    await fixture.whenStable();
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  async function selectUser(id = 7): Promise<void> {
    const loading = users.selectUser(id);
    http.expectOne(`/api/admin/users/${id}/history`).flush(history);
    await loading;
    fixture.detectChanges();
  }

  async function loadSettings(ssoEnabled: boolean, automaticPassword = false): Promise<void> {
    const loading = users.load();
    http.expectOne('/api/admin/users').flush([alice, root]);
    http.expectOne('/api/admin/catalog').flush({ users: [], queries: [], databases: [] });
    http.expectOne('/api/admin/users/settings').flush({ ssoEnabled, automaticPassword });
    await loading;
    fixture.detectChanges();
  }

  async function disableSso(): Promise<void> { await loadSettings(false); }

  it('leaves new SSO-enabled user passwords entirely to the server', async () => {
    await loadSettings(true, true);
    expect((fixture.nativeElement.querySelector('#manage-user') as HTMLSelectElement).options[0].textContent?.trim())
      .toBe('--- New user ---');
    expect(fixture.nativeElement.querySelector('#managed-password')).toBeNull();
    expect(fixture.nativeElement.querySelector('label[for="managed-password"]')).toBeNull();
    expect(fixture.nativeElement.querySelector('#managed-password-hint')).toBeNull();
    expect(users.form.controls.password.disabled).toBe(true);
    users.form.patchValue({ username: 'new-user', password: 'short' });
    const saving = users.save();
    const request = http.expectOne('/api/admin/users');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ username: 'new-user', role: 'USER', databaseIds: [] });
    request.flush({ id: 9, username: 'new-user', enabled: true, role: 'USER', databaseIds: [] });
    await Promise.resolve();
    http.expectOne('/api/admin/users/9/history').flush(history);
    await saving;
    fixture.detectChanges();
    expect(users.error()).toBe('');
    expect(users.message()).toContain('created');
    expect(users.form.controls.password.enabled).toBe(true);
    expect(fixture.nativeElement.querySelector('#managed-password').required).toBe(false);
    await users.selectUser(0);
    fixture.detectChanges();
    expect(users.form.controls.password.disabled).toBe(true);
    expect(fixture.nativeElement.querySelector('#managed-password')).toBeNull();
  });

  it('preserves optional password resets for existing SSO-enabled users', async () => {
    await loadSettings(true, true);
    await selectUser();
    expect(users.form.controls.password.enabled).toBe(true);
    expect(fixture.nativeElement.querySelector('#managed-password').required).toBe(false);
    users.form.controls.password.setValue('abc123');
    const saving = users.save();
    const request = http.expectOne('/api/admin/users/7');
    expect(request.request.body).toMatchObject({ password: 'abc123' });
    request.flush(alice);
    await Promise.resolve();
    http.expectOne('/api/admin/users/7/history').flush(history);
    await saving;
    expect(users.message()).toBe('User updated.');
  });

  it('does not request a password for invalid new SSO-enabled usernames', async () => {
    await loadSettings(true, true);
    users.form.controls.username.setValue('short');
    await users.save();
    http.expectNone('/api/admin/users');
    expect(users.error()).toContain('valid username');
    expect(users.error()).not.toContain('password');
  });

  it('creates users without asking for or submitting a password when SSO_ENABLED is false', async () => {
    await disableSso();
    expect(fixture.nativeElement.querySelector('#managed-password')).toBeNull();
    expect(fixture.nativeElement.querySelector('label[for="managed-password"]')).toBeNull();
    expect(fixture.nativeElement.querySelector('#managed-password-hint')).toBeNull();
    expect(users.form.controls.password.disabled).toBe(true);
    users.form.patchValue({ username: 'new-user', password: 'short' });
    const saving = users.save();
    const request = http.expectOne('/api/admin/users');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ username: 'new-user', role: 'USER', databaseIds: [] });
    request.flush({ id: 9, username: 'new-user', enabled: true, role: 'USER', databaseIds: [] });
    await Promise.resolve();
    http.expectOne('/api/admin/users/9/history').flush(history);
    await saving;
    expect(users.error()).toBe('');
    expect(users.message()).toContain('created');
  });

  it('edits users without showing or submitting a password reset when SSO_ENABLED is false', async () => {
    await disableSso();
    await selectUser(1);
    expect(fixture.nativeElement.querySelector('#managed-password')).toBeNull();
    expect(fixture.nativeElement.textContent).not.toContain('Reset password');
    let expired = false;
    users.sessionExpired.subscribe(() => expired = true);
    users.form.controls.password.setValue('stale-password');
    const saving = users.save();
    const request = http.expectOne('/api/admin/users/1');
    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toEqual({ username: 'root01', role: 'ADMIN', databaseIds: [] });
    request.flush(root);
    await Promise.resolve();
    http.expectOne('/api/admin/users/1/history').flush(history);
    await saving;
    expect(expired).toBe(false);
    expect(users.message()).toBe('User updated.');
  });

  it('does not ask for passwords in validation errors when SSO_ENABLED is false', async () => {
    await disableSso();
    users.form.controls.username.setValue('short');
    await users.save();
    http.expectNone('/api/admin/users');
    expect(users.error()).toContain('valid username');
    expect(users.error()).not.toContain('password');
  });

  it('blocks saves after settings fail to load and supports retrying', async () => {
    const loading = users.load();
    http.expectOne('/api/admin/users').flush([alice, root]);
    http.expectOne('/api/admin/catalog').flush({ users: [], queries: [], databases: [] });
    http.expectOne('/api/admin/users/settings').flush({}, { status: 503, statusText: 'Unavailable' });
    await loading;
    fixture.detectChanges();
    expect(users.loaded()).toBe(false);
    expect(fixture.nativeElement.querySelector('form > fieldset').disabled).toBe(true);
    users.form.patchValue({ username: 'new-user', password: 'abc123' });
    await users.save();
    http.expectNone('/api/admin/users');
    await disableSso();
    expect(users.loaded()).toBe(true);
    expect(users.error()).toBe('');
  });

  it('requires at least six characters for usernames and new passwords', () => {
    for (const control of [users.form.controls.username, users.form.controls.password]) {
      control.setValue('abc12');
      expect(control.invalid).toBe(true);
      control.setValue('abc123');
      expect(control.valid).toBe(true);
    }
    expect(fixture.nativeElement.querySelector('#managed-username').minLength).toBe(6);
    expect(fixture.nativeElement.querySelector('#managed-password').minLength).toBe(6);
  });

  it('creates users with explicit maintainer database assignments and clears the password on success', async () => {
    users.form.setValue({ username: 'new-maintainer', password: 'abc123', role: 'MAINTAINER' });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('option[value="MAINTAINER"]').textContent).toBe('Maintainer');
    expect(fixture.nativeElement.textContent).toContain('Assigned databases');
    const checkbox = document.createElement('input');
    checkbox.checked = true;
    users.toggleDatabase(2, checkbox);
    const saving = users.save();
    const request = http.expectOne('/api/admin/users');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ username: 'new-maintainer', password: 'abc123', role: 'MAINTAINER', databaseIds: [2] });
    request.flush({ ...alice, id: 9, username: 'new-maintainer' });
    await Promise.resolve();
    http.expectOne('/api/admin/users/9/history').flush([{ ...history[0], source: 'CREATED', changedBy: 'root' }]);
    await saving;
    expect(users.selected()?.id).toBe(9);
    expect(users.form.controls.password.value).toBe('');
    expect(users.message()).toContain('created');
  });

  it('loads account details and renders active/inactive intervals and migration caveats', async () => {
    const loading = users.selectUser(7);
    http.expectOne('/api/admin/users/7/history').flush([
      { ...history[0], until: '2026-12-02T11:00:00Z' },
      { id: 2, enabled: false, from: '2026-12-02T11:00:00Z', until: null, changedBy: 'root', source: 'STATUS_CHANGED' }
    ]);
    await loading;
    fixture.detectChanges();
    expect(users.form.controls.username.value).toBe('alice1');
    expect(users.databaseIds()).toEqual([2]);
    const text = fixture.nativeElement.querySelector('[aria-labelledby="user-history-title"]').textContent;
    expect(text).toContain('Active');
    expect(text).toContain('Inactive');
    expect(text).toContain('2026-12-02 11:00:00.000');
    expect(text).toContain('Present');
    expect(text).toContain('earlier history unknown');
    expect(text).toContain('root');
  });

  it('edits usernames and roles without requiring a password reset and clears maintainer databases on demotion', async () => {
    await selectUser();
    expect(fixture.nativeElement.querySelector('#managed-password').required).toBe(false);
    expect(fixture.nativeElement.textContent).toContain('Reset password');
    users.form.patchValue({ username: 'renamed', role: 'USER' });
    users.changeRole();
    const saving = users.save();
    const request = http.expectOne('/api/admin/users/7');
    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toMatchObject({ username: 'renamed', password: '', role: 'USER', databaseIds: [] });
    request.flush({ ...alice, username: 'renamed', role: 'USER', databaseIds: [] });
    await Promise.resolve();
    http.expectOne('/api/admin/users/7/history').flush(history);
    await saving;
    expect(users.users().some(user => user.username === 'renamed')).toBe(true);
  });

  it('disables and reenables users immediately while preserving unsaved form edits and refreshing history', async () => {
    await selectUser();
    users.form.controls.username.setValue('unsaved');
    for (const enabled of [false, true]) {
      const saving = users.setEnabled(enabled);
      const request = http.expectOne('/api/admin/users/7/enabled');
      expect(request.request.body).toEqual({ enabled });
      request.flush(null);
      await Promise.resolve();
      http.expectOne('/api/admin/users/7/history').flush([{ ...history[0], enabled }]);
      await saving;
      expect(users.selected()?.enabled).toBe(enabled);
      expect(users.users().find(user => user.id === 7)?.enabled).toBe(enabled);
      expect(users.form.controls.username.value).toBe('unsaved');
    }
  });

  it('prevents disabling or demoting the current administrator', async () => {
    await selectUser(1);
    const button: HTMLButtonElement = Array.from(fixture.nativeElement.querySelectorAll('button') as NodeListOf<HTMLButtonElement>)
      .find(button => button.textContent?.trim() === 'Disable user')!;
    expect(button.disabled).toBe(true);
    await users.setEnabled(false);
    http.expectNone('/api/admin/users/1/enabled');
    users.form.controls.role.setValue('USER');
    await users.save();
    http.expectNone('/api/admin/users/1');
    expect(users.error()).toContain('own administrator');
  });

  it('requires a new password on creation and preserves fields on validation or conflict errors', async () => {
    expect(fixture.nativeElement.querySelector('#managed-password').required).toBe(true);
    users.form.controls.username.setValue('new-user');
    await users.save();
    http.expectNone('/api/admin/users');
    users.form.controls.password.setValue('a-long-new-password');
    const saving = users.save();
    http.expectOne('/api/admin/users').flush({ message: 'This username is already in use', errors: { username: 'Choose another name' } },
      { status: 409, statusText: 'Conflict' });
    await saving;
    expect(users.form.controls.username.value).toBe('new-user');
    expect(users.error()).toContain('already in use');
    expect(users.validationErrors()).toEqual([['username', 'Choose another name']]);
  });

  it('keeps state unchanged when a status update fails and exposes failed history loading for retry', async () => {
    await selectUser();
    const saving = users.setEnabled(false);
    http.expectOne('/api/admin/users/7/enabled').flush({ message: 'Access revoked' }, { status: 403, statusText: 'Forbidden' });
    await saving;
    expect(users.selected()?.enabled).toBe(true);
    const loading = users.reloadHistory();
    http.expectOne('/api/admin/users/7/history').flush({}, { status: 503, statusText: 'Unavailable' });
    await loading;
    expect(users.historyLoaded()).toBe(false);
    expect(users.history()).toEqual([]);
  });

  it('requests a new login after changing the current administrator credentials', async () => {
    await selectUser(1);
    let expired = false;
    users.sessionExpired.subscribe(() => expired = true);
    users.form.controls.password.setValue('abc123');
    const saving = users.save();
    http.expectOne('/api/admin/users/1').flush(root);
    await saving;
    expect(expired).toBe(true);
    http.expectNone('/api/admin/users/1/history');
  });
});