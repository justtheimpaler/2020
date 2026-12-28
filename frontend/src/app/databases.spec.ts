import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Databases, ManagedDatabase } from './databases';
import { App } from './app';

describe('Database management', () => {
  let fixture: ComponentFixture<Databases>;
  let page: Databases;
  let http: HttpTestingController;
  const database: ManagedDatabase = { id: 7, title: 'Reports', configCode: 'reports',
    url: 'jdbc:postgresql://localhost/reports', username: 'reader', jdbcDriverId: 4, enabled: false };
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
    http.expectOne('/api/admin/jdbc-drivers/enabled').flush(drivers);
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
    expect(page.form.controls.jdbcDriverId.value).toBeNull();
  });

  it('saves a selected driver ID when creating and editing a database', async () => {
    page.form.patchValue({ title: database.title, configCode: database.configCode, url: database.url,
      username: database.username, jdbcDriverId: 5 });
    const creating = page.save();
    const createRequest = http.expectOne('/api/admin/databases');
    expect(createRequest.request.body).toEqual({ title: 'Reports', configCode: 'reports',
      url: database.url, username: 'reader', password: '', jdbcDriverId: 5 });
    createRequest.flush({ ...database, jdbcDriverId: 5 });
    await creating;

    page.selectDatabase(7);
    page.form.controls.jdbcDriverId.setValue(5);
    const updating = page.save();
    const updateRequest = http.expectOne('/api/admin/databases/7');
    expect(updateRequest.request.body.jdbcDriverId).toBe(5);
    updateRequest.flush({ ...database, jdbcDriverId: 5 });
    await updating;
  });

  it('enables and disables databases using their saved details', async () => {
    page.selectDatabase(7);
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