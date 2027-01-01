import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Databases, ManagedDatabase } from './databases';
import { App } from './app';
import { TeamContext } from './team-context';

describe('Database management', () => {
  let fixture: ComponentFixture<Databases>;
  let page: Databases;
  let http: HttpTestingController;
  const database: ManagedDatabase = { id: 7, title: 'Reports',
    url: 'jdbc:postgresql://localhost/reports', username: 'reader', teamId: 3, jdbcDriverId: 4, enabled: false,
    foregroundColorId: 39, backgroundColorId: 5, accentColorId: 2 };
  const colors = [
    { id: 2, rbg: '#e53935', lightColor: false, vividColor: true },
    { id: 5, rbg: '#ffb300', lightColor: false, vividColor: true },
    { id: 39, rbg: '#455a64', lightColor: false, vividColor: true },
    { id: 41, rbg: '#f0f8ff', lightColor: true, vividColor: false },
    { id: 70, rbg: '#000000', lightColor: false, vividColor: false }
  ];
  const teams = [{ id: 3, name: 'Analytics', enabled: true }];
  const drivers = [
    { id: 4, databaseEngine: 'PostgreSQL', driverLocation: 'postgresql-42.7.15.jar', driverClass: 'org.postgresql.Driver', enabled: true },
    { id: 5, databaseEngine: 'MySQL', driverLocation: 'mysql-connector.jar', driverClass: 'com.mysql.cj.jdbc.Driver', enabled: true }
  ];

  beforeEach(async () => {
    TestBed.configureTestingModule({ imports: [Databases], providers: [provideHttpClient(), provideHttpClientTesting()] });
    fixture = TestBed.createComponent(Databases);
    page = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne('/api/admin/databases').flush([database]);
    http.expectOne('/api/admin/databases/drivers').flush(drivers);
    http.expectOne('/api/admin/databases/colors').flush(colors);
    http.expectOne('/api/admin/teams').flush(teams);
    await fixture.whenStable();
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('renders enabled JDBC definitions as dropdown options', () => {
    const select: HTMLSelectElement = fixture.nativeElement.querySelector('#database-driver');
    expect(select.tagName).toBe('SELECT');
    expect(select.required).toBe(true);
    expect(select.options).toHaveLength(3);
    expect(select.options[1].textContent).toContain('PostgreSQL');
    expect(select.options[1].textContent).toContain('org.postgresql.Driver');
    expect(select.options[0].textContent?.trim()).toBe('--- Select an enabled JDBC driver ---');
    expect((fixture.nativeElement.querySelector('#manage-database') as HTMLSelectElement).options[0].textContent?.trim())
      .toBe('--- New database ---');
    expect(page.form.controls.jdbcDriverId.value).toBeNull();
  });

  it('shows a bold read-only account warning beside the username field', () => {
    const username: HTMLInputElement = fixture.nativeElement.querySelector('#database-username');
    const hint = username.nextElementSibling as HTMLElement;
    expect(hint.classList.contains('field-hint')).toBe(true);
    expect(hint.querySelector('strong')?.textContent?.trim()).toBe('Note: always use a read-only database account.');
  });

  it('renders the three database theme colors side by side directly below the name', () => {
    const title = fixture.nativeElement.querySelector('#database-title') as HTMLInputElement;
    const colorSelectors = Array.from(fixture.nativeElement.querySelectorAll('.database-color-fields app-color-select')) as HTMLElement[];
    expect(colorSelectors.map(selector => selector.querySelector('button')?.id)).toEqual([
      'database-foreground-color', 'database-background-color', 'database-accent-color'
    ]);
    const colorRow = fixture.nativeElement.querySelector('.database-color-fields') as HTMLElement;
    expect(colorRow.previousElementSibling).toBe(title.parentElement?.parentElement);
    expect(colorSelectors).toHaveLength(3);
    const defaults = page.form.getRawValue();
    expect([2, 5, 39]).toContain(defaults.foregroundColorId);
    expect(defaults.backgroundColorId).toBe(41);
    expect([2, 5, 39]).toContain(defaults.accentColorId);
    expect(defaults.accentColorId).not.toBe(defaults.foregroundColorId);
  });

  it('previews the selected database color scheme and updates it when selections change', () => {
    const preview = fixture.nativeElement.querySelector('.database-color-preview .database-heading') as HTMLElement;
    expect(preview.textContent).toContain('Example database');
    expect(preview.style.getPropertyValue('--database-foreground')).toBe('#e53935');
    expect(preview.style.getPropertyValue('--database-background')).toBe('#e53935');
    expect(preview.style.getPropertyValue('--database-accent')).toBe('#e53935');

    page.form.patchValue({ foregroundColorId: 39, backgroundColorId: 5, accentColorId: 2 });
    fixture.detectChanges();
    expect(preview.style.getPropertyValue('--database-foreground')).toBe('#455a64');
    expect(preview.style.getPropertyValue('--database-background')).toBe('#ffb300');
    expect(preview.style.getPropertyValue('--database-accent')).toBe('#e53935');
  });

  it('saves a selected driver ID when creating and editing a database', async () => {
    page.form.patchValue({ title: database.title, url: database.url,
      username: database.username, teamId: 3, jdbcDriverId: 5, foregroundColorId: 39, backgroundColorId: 5, accentColorId: 2 });
    const creating = page.save();
    const createRequest = http.expectOne('/api/admin/databases');
    expect(createRequest.request.body).toEqual({ title: 'Reports',
      foregroundColorId: 39, backgroundColorId: 5, accentColorId: 2,
      url: database.url, username: 'reader', password: '', teamId: 3, jdbcDriverId: 5 });
    createRequest.flush({ ...database, jdbcDriverId: 5 });
    await creating;

    page.selectDatabase(7);
    expect(page.form.getRawValue()).toMatchObject({ foregroundColorId: database.foregroundColorId,
      backgroundColorId: database.backgroundColorId, accentColorId: database.accentColorId });
    page.form.controls.jdbcDriverId.setValue(5);
    const updating = page.save();
    const updateRequest = http.expectOne('/api/admin/databases/7');
    expect(updateRequest.request.body.jdbcDriverId).toBe(5);
    updateRequest.flush({ ...database, jdbcDriverId: 5 });
    await updating;
  });

  it('clones a database as a new record without copying the saved password', async () => {
    page.selectDatabase(7);
    page.cloneDatabase();
    expect(page.selected()).toBeNull();
    expect(page.form.getRawValue()).toEqual({ title: 'Reports (copy)', url: database.url,
      foregroundColorId: database.foregroundColorId, backgroundColorId: database.backgroundColorId, accentColorId: database.accentColorId,
      username: database.username, password: '', clearPassword: false, teamId: 3, jdbcDriverId: database.jdbcDriverId });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#database-title').value).toBe('Reports (copy)');
    expect(fixture.nativeElement.querySelector('button[type="submit"]').textContent).toContain('Add database');
    const saving = page.save();
    const request = http.expectOne('/api/admin/databases');
    expect(request.request.method).toBe('POST');
    expect(request.request.body.password).toBe('');
    expect(request.request.body).not.toHaveProperty('configCode');
    request.flush({ ...database, id: 8, title: 'Reports (copy)' });
    await saving;
  });

  it('enables and disables databases using their saved details', async () => {
    page.selectDatabase(7);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#databases-title').textContent).toBe('Manage Databases');
    expect(fixture.nativeElement.querySelector('label[for="database-title"]').textContent.trim()).toBe('Name *');
    expect(Array.from(fixture.nativeElement.querySelectorAll('.database-status-actions button') as NodeListOf<HTMLButtonElement>)
      .map(button => button.textContent?.trim())).toEqual(['Enable database', 'Clone as new database']);
    for (const enabled of [true, false]) {
      const updating = page.setEnabled(enabled);
      const request = http.expectOne('/api/admin/databases/7/enabled');
      expect(request.request.body).toEqual({ enabled });
      request.flush(null);
      await updating;
    }
    expect(page.selected()?.enabled).toBe(false);
    expect(page.message()).toContain('scheduled queries are blocked');
  });

  it('shows an unavailable saved driver and blocks saving it', async () => {
    page.databases.set([{ ...database, jdbcDriverId: 999 }]);
    page.selectDatabase(7);
    fixture.detectChanges();
    expect(page.form.controls.jdbcDriverId.hasError('unavailable')).toBe(true);
    expect(fixture.nativeElement.querySelector('button[type="submit"]').disabled).toBe(true);
    await page.save();
    http.expectNone('/api/admin/databases/7');
  });

  it('loads the maintainer-scoped team list and keeps connection editing available', async () => {
    TestBed.inject(TeamContext).setActiveTeam({ id: 3, name: 'Analytics', enabled: true });
    fixture.componentRef.setInput('maintainerMode', true);
    const loading = page.load();
    http.expectOne('/api/admin/databases').flush([database]);
    http.expectOne('/api/admin/databases/drivers').flush(drivers);
    http.expectOne('/api/admin/databases/colors').flush(colors);
    http.expectOne('/api/maintainer/summary').flush([{ id: 3, name: 'Analytics', enabled: true, databases: [], users: [], queries: [] }]);
    await loading;
    fixture.detectChanges();
    expect(page.teams().map(team => team.id)).toEqual([3]);
    expect(fixture.nativeElement.querySelector('#database-url')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('.admin-panel > .muted').textContent.trim()).toBe(
      'Manage databases. JDBC driver definitions are managed by the administrator. '
      + 'Disabling a database blocks its interactive and scheduled queries without removing queries or assignments.');
    expect(fixture.nativeElement.textContent).not.toContain('Owning team: Analytics');
    expect(fixture.nativeElement.querySelector('select#database-team')).toBeNull();

    page.form.patchValue({ title: 'Reports', url: database.url, username: 'reader', jdbcDriverId: 4,
      foregroundColorId: 39, backgroundColorId: 5, accentColorId: 2 });
    const saving = page.save();
    const request = http.expectOne('/api/admin/databases');
    expect(request.request.body).toEqual({ title: 'Reports', url: database.url,
      foregroundColorId: 39, backgroundColorId: 5, accentColorId: 2,
      username: 'reader', password: '', jdbcDriverId: 4 });
    request.flush(database);
    await saving;
  });
});

describe('JDBC driver navigation permissions', () => {
  it('exposes JDBC driver administration only to administrators', async () => {
    TestBed.configureTestingModule({ imports: [App], providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    for (const role of ['user', 'maintainer', 'admin']) {
      const fixture = TestBed.createComponent(App);
      const app = fixture.componentInstance;
      fixture.detectChanges();
      http.expectOne('/api/config/badge').flush({ badge: '' });
      await Promise.resolve();
      http.expectOne('/api/config/version').flush({ version: 'test-version' });
      await Promise.resolve();
      http.expectOne('/api/auth/csrf').flush({ token: 'test-token' });
      await Promise.resolve();
      http.expectOne('/api/auth/me').flush({}, { status: 401, statusText: 'Unauthorized' });
      await fixture.whenStable();
      app.user.set({ username: 'tester', admin: role === 'admin', maintainer: role === 'maintainer' });
      fixture.detectChanges();
      const navigation = Array.from(fixture.nativeElement.querySelectorAll('nav button') as NodeListOf<HTMLButtonElement>);
      expect(navigation.some(button => button.textContent?.trim() === 'JDBC Drivers')).toBe(role === 'admin');
      await app.navigate('jdbc-drivers');
      expect(app.screen()).toBe(role === 'admin' ? 'jdbc-drivers' : 'library');
      fixture.detectChanges();
      if (role === 'admin') {
        http.expectOne('/api/admin/jdbc-drivers').flush([]);
        http.expectOne('/api/admin/jdbc-drivers/locations').flush([]);
        await fixture.whenStable();
      }
      fixture.destroy();
    }
    http.verify();
  });
});