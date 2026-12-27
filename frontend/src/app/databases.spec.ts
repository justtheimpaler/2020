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
    url: 'jdbc:postgresql://localhost/reports', username: 'reader',
    driverLocation: 'postgresql-42.7.15.jar', driverClass: 'org.postgresql.Driver', enabled: false };
  const drivers = ['postgresql-42.7.15.jar', 'postgres/postgresql.jar', 'vendor/nested/driver.jar'];

  beforeEach(async () => {
    TestBed.configureTestingModule({ imports: [Databases], providers: [provideHttpClient(), provideHttpClientTesting()] });
    fixture = TestBed.createComponent(Databases);
    page = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne('/api/admin/databases').flush([database]);
    http.expectOne('/api/admin/databases/drivers').flush(drivers);
    await fixture.whenStable();
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('offers installed JAR paths relative to lib in a required dropdown, including subfolders', () => {
    const select: HTMLSelectElement = fixture.nativeElement.querySelector('#database-driver');
    expect(select.tagName).toBe('SELECT');
    expect(select.required).toBe(true);
    expect(select.value).toBe('');
    expect(Array.from(select.options).map(option => option.value)).toEqual(['', ...drivers]);
    expect(Array.from(select.options).slice(1).map(option => option.textContent?.trim())).toEqual(drivers);
    expect(fixture.nativeElement.querySelector('input[formControlName="driverLocation"]')).toBeNull();
  });

  it('preserves a saved nested driver path and sends a newly selected relative path on edit', async () => {
    page.databases.set([{ ...database, driverLocation: drivers[1] }]);
    page.selectDatabase(7);
    fixture.detectChanges();
    const select: HTMLSelectElement = fixture.nativeElement.querySelector('#database-driver');
    expect(select.value).toBe(drivers[1]);
    select.value = drivers[2];
    select.dispatchEvent(new Event('change'));
    const saving = page.save();
    const request = http.expectOne('/api/admin/databases/7');
    expect(request.request.body.driverLocation).toBe('vendor/nested/driver.jar');
    request.flush({ ...database, driverLocation: drivers[2] });
    await saving;
    expect(page.form.controls.driverLocation.value).toBe(drivers[2]);
    page.selectDatabase(0);
    expect(page.form.controls.driverLocation.value).toBe('');
    expect(page.form.controls.driverClass.value).toBe('');
  });

  it('shows a missing saved JAR without silently replacing it and blocks saving it', async () => {
    page.databases.set([{ ...database, driverLocation: 'removed/driver.jar' }]);
    page.selectDatabase(7);
    fixture.detectChanges();
    const select: HTMLSelectElement = fixture.nativeElement.querySelector('#database-driver');
    expect(select.value).toBe('removed/driver.jar');
    expect(select.selectedOptions[0].disabled).toBe(true);
    expect(select.selectedOptions[0].textContent).toContain('(unavailable)');
    expect(page.form.controls.driverLocation.hasError('unavailable')).toBe(true);
    expect(fixture.nativeElement.querySelector('button[type="submit"]').disabled).toBe(true);
    await page.save();
    http.expectNone('/api/admin/databases/7');
    expect(page.error()).toContain('select an available driver JAR');
  });

  it('refreshes available JARs and revalidates the current path without discarding edits', async () => {
    page.selectDatabase(7);
    page.form.controls.title.setValue('Unsaved title');
    for (const available of [drivers.slice(1), drivers]) {
      const loading = page.load();
      http.expectOne('/api/admin/databases').flush([database]);
      expect(page.loaded()).toBe(false);
      expect(page.busy()).toBe(true);
      http.expectOne('/api/admin/databases/drivers').flush(available);
      await loading;
      expect(page.form.controls.driverLocation.valid).toBe(available.includes(database.driverLocation));
      expect(page.form.controls.driverLocation.value).toBe(database.driverLocation);
      expect(page.form.controls.title.value).toBe('Unsaved title');
    }
  });

  it('explains an empty driver list and requires installing a JAR before saving', async () => {
    const loading = page.load();
    http.expectOne('/api/admin/databases').flush([database]);
    http.expectOne('/api/admin/databases/drivers').flush([]);
    await loading;
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No JDBC driver JARs found');
    expect(fixture.nativeElement.querySelector('button[type="submit"]').disabled).toBe(true);
    page.form.patchValue(database);
    await page.save();
    http.expectNone('/api/admin/databases');
  });

  it('keeps saving disabled if listing drivers fails and supports retrying', async () => {
    const loading = page.load();
    http.expectOne('/api/admin/databases').flush([database]);
    http.expectOne('/api/admin/databases/drivers').flush({ message: 'Unable to list JDBC driver JARs under lib' },
      { status: 503, statusText: 'Service unavailable' });
    await loading;
    expect(page.loaded()).toBe(false);
    expect(page.busy()).toBe(false);
    expect(page.error()).toContain('Unable to list JDBC driver JARs');
    page.form.patchValue(database);
    await page.save();
    http.expectNone('/api/admin/databases');
    const retrying = page.load();
    http.expectOne('/api/admin/databases').flush([database]);
    http.expectOne('/api/admin/databases/drivers').flush(drivers);
    await retrying;
    expect(page.loaded()).toBe(true);
    expect(page.error()).toBe('');
  });

  it('requires manual entry of a valid JDBC driver class without defaults or suggestion options', () => {
    const control = page.form.controls.driverClass;
    const input: HTMLInputElement = fixture.nativeElement.querySelector('#database-driver-class');
    expect(control.value).toBe('');
    expect(input.value).toBe('');
    expect(input.required).toBe(true);
    expect(input.getAttribute('list')).toBeNull();
    expect(input.getAttribute('placeholder')).toBeNull();
    expect(fixture.nativeElement.querySelector('#jdbc-driver-classes')).toBeNull();
    expect(fixture.nativeElement.querySelector('#database-driver-class-hint').textContent).not.toContain('org.postgresql.Driver');
    expect(fixture.nativeElement.querySelector('#database-driver-class-hint').textContent).not.toContain('com.mysql.cj.jdbc.Driver');
    for (const name of ['', '1Driver', 'org..Driver', 'org/postgresql/Driver', 'x'.repeat(301)]) {
      control.setValue(name);
      expect(control.invalid, name).toBe(true);
    }
    for (const name of ['org.postgresql.Driver', 'com.mysql.cj.jdbc.Driver', 'example.CustomDriver']) {
      control.setValue(name);
      expect(control.valid, name).toBe(true);
    }
  });

  it('does not infer or replace a driver class from the URL or JAR when creating a database', async () => {
    page.form.patchValue({ ...database, driverClass: '' });
    for (const name of ['', 'org.postgresql.Driver', 'com.mysql.cj.jdbc.Driver', 'example.CustomDriver']) {
      page.form.controls.driverClass.setValue(name);
      for (const url of ['jdbc:mysql://localhost/reports', database.url]) {
        page.form.controls.url.setValue(url);
        fixture.nativeElement.querySelector('#database-url').dispatchEvent(new Event('change'));
        const select: HTMLSelectElement = fixture.nativeElement.querySelector('#database-driver');
        select.value = drivers[1];
        select.dispatchEvent(new Event('change'));
        expect(page.form.controls.driverClass.value).toBe(name);
      }
    }
    page.form.controls.driverClass.setValue('');
    await page.save();
    http.expectNone('/api/admin/databases');
    expect(page.form.controls.driverClass.hasError('required')).toBe(true);
  });

  it('preserves saved driver classes, including empty values, when editing URLs or JARs', () => {
    for (const name of ['', 'org.postgresql.Driver', 'com.mysql.cj.jdbc.Driver', 'example.CustomDriver']) {
      page.databases.set([{ ...database, driverClass: name }]);
      page.selectDatabase(7);
      fixture.detectChanges();
      const input: HTMLInputElement = fixture.nativeElement.querySelector('#database-driver-class');
      expect(input.value).toBe(name);
      for (const url of ['jdbc:mysql://localhost/reports', database.url]) {
        page.form.controls.url.setValue(url);
        fixture.nativeElement.querySelector('#database-url').dispatchEvent(new Event('change'));
        const select: HTMLSelectElement = fixture.nativeElement.querySelector('#database-driver');
        select.value = drivers[2];
        select.dispatchEvent(new Event('change'));
        expect(page.form.controls.driverClass.value).toBe(name);
        expect(input.value).toBe(name);
      }
    }
  });

  it('preserves a saved MySQL class and sends class changes on edit', async () => {
    page.databases.set([{ ...database, url: 'jdbc:mysql://localhost/reports', driverClass: 'com.mysql.cj.jdbc.Driver' }]);
    page.selectDatabase(7);
    expect(page.form.controls.driverClass.value).toBe('com.mysql.cj.jdbc.Driver');
    page.form.controls.driverClass.setValue('example.CustomDriver');
    const saving = page.save();
    const request = http.expectOne('/api/admin/databases/7');
    expect(request.request.body.driverClass).toBe('example.CustomDriver');
    request.flush({ ...database, driverClass: 'example.CustomDriver' });
    await saving;
    expect(page.selected()?.driverClass).toBe('example.CustomDriver');
    expect(page.form.controls.driverClass.value).toBe('example.CustomDriver');
  });

  it('requires a driver JAR path relative to lib', () => {
    const control = page.form.controls.driverLocation;
    for (const location of ['postgresql-42.7.15.jar', 'postgres/postgresql.jar', 'vendor/nested/driver.jar']) {
      control.setValue(location);
      expect(control.valid, location).toBe(true);
    }
    for (const location of ['/opt/drivers/postgresql.jar', 'classpath:org.postgresql.Driver', '../outside.jar',
      'vendor/../../outside.jar', 'vendor/./driver.jar', './driver.jar', 'vendor//driver.jar',
      'vendor\\driver.jar', 'C:/driver.jar', 'https://example.com/driver.jar', '']) {
      control.setValue(location);
      expect(control.invalid, location).toBe(true);
    }
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#database-driver-hint').textContent).toContain('without lib/');
  });

  it('creates a disabled connection and clears the password on success', async () => {
    page.form.patchValue({ title: database.title, configCode: database.configCode, url: database.url,
      username: database.username, password: 'a secret' });
    const driverClass: HTMLInputElement = fixture.nativeElement.querySelector('#database-driver-class');
    driverClass.value = database.driverClass;
    driverClass.dispatchEvent(new Event('input'));
    const select: HTMLSelectElement = fixture.nativeElement.querySelector('#database-driver');
    select.value = drivers[1];
    select.dispatchEvent(new Event('change'));
    const saving = page.save();
    const request = http.expectOne('/api/admin/databases');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ title: database.title, configCode: database.configCode, url: database.url,
      username: database.username, password: 'a secret', driverLocation: drivers[1], driverClass: database.driverClass });
    request.flush({ ...database, driverLocation: drivers[1] });
    await saving;
    expect(page.selected()?.id).toBe(7);
    expect(page.form.controls.password.value).toBe('');
    expect(page.message()).toContain('created disabled');
  });

  it('does not require or fetch a saved password and sends null to retain it on edit', async () => {
    page.selectDatabase(7);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#database-password').type).toBe('password');
    expect(fixture.nativeElement.querySelector('#database-code').readOnly).toBe(true);
    expect(page.form.controls.password.value).toBe('');
    const saving = page.save();
    const request = http.expectOne('/api/admin/databases/7');
    expect(request.request.method).toBe('PUT');
    expect(request.request.body.password).toBeNull();
    request.flush(database);
    await saving;
  });

  it('supports explicitly clearing a stored password', async () => {
    page.selectDatabase(7);
    page.form.controls.clearPassword.setValue(true);
    const saving = page.save();
    const request = http.expectOne('/api/admin/databases/7');
    expect(request.request.body.password).toBe('');
    request.flush(database);
    await saving;
    expect(page.form.controls.clearPassword.value).toBe(false);
  });

  it('enables and disables connections without saving unsaved edits', async () => {
    page.selectDatabase(7);
    page.form.controls.title.setValue('Unsaved title');
    for (const enabled of [true, false]) {
      const updating = page.setEnabled(enabled);
      const request = http.expectOne('/api/admin/databases/7/enabled');
      expect(request.request.body).toEqual({ enabled });
      fixture.detectChanges();
      if (enabled) expect(fixture.nativeElement.querySelector('#database-enabling-status')?.textContent).toContain('Enabling database');
      else expect(fixture.nativeElement.querySelector('#database-enabling-status')).toBeNull();
      request.flush(null);
      await updating;
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('#database-enabling-status')).toBeNull();
      expect(page.selected()?.enabled).toBe(enabled);
      expect(page.databases()[0].enabled).toBe(enabled);
      expect(page.form.controls.title.value).toBe('Unsaved title');
    }
    expect(page.message()).toContain('scheduled queries are blocked');
  });

  it('retains the saved status and shows field errors if a driver cannot load', async () => {
    page.selectDatabase(7);
    const updating = page.setEnabled(true);
    http.expectOne('/api/admin/databases/7/enabled').flush({ message: 'Invalid connection',
      errors: { driverLocation: 'Driver not found' } }, { status: 400, statusText: 'Bad request' });
    await updating;
    expect(page.selected()?.enabled).toBe(false);
    expect(page.validationErrors()).toEqual([['driverLocation', 'Driver not found']]);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Driver not found');
  });

  it('rejects invalid creation and retains edits on duplicate codes', async () => {
    await page.save();
    http.expectNone('/api/admin/databases');
    page.form.patchValue(database);
    const saving = page.save();
    http.expectOne('/api/admin/databases').flush({ message: 'This database code is already in use' },
      { status: 409, statusText: 'Conflict' });
    await saving;
    expect(page.error()).toContain('already in use');
    expect(page.form.controls.configCode.value).toBe('reports');
  });

  it('clears entered passwords when the session expires', async () => {
    let expired = false;
    page.sessionExpired.subscribe(() => expired = true);
    page.selectDatabase(7);
    page.form.controls.password.setValue('secret');
    const updating = page.setEnabled(true);
    http.expectOne('/api/admin/databases/7/enabled').flush({}, { status: 401, statusText: 'Unauthorized' });
    await updating;
    expect(expired).toBe(true);
    expect(page.form.controls.password.value).toBe('');
  });
});

describe('Database navigation permissions', () => {
  it('only shows and navigates to the database page for administrators', async () => {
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
      const buttons = Array.from(fixture.nativeElement.querySelectorAll('nav button') as NodeListOf<HTMLButtonElement>);
      expect(buttons.some(button => button.textContent?.trim() === 'Databases')).toBe(role === 'admin');
      await app.navigate('databases');
      expect(app.screen()).toBe(role === 'admin' ? 'databases' : 'library');
      fixture.detectChanges();
      if (role === 'admin') {
        http.expectOne('/api/admin/databases').flush([]);
        http.expectOne('/api/admin/databases/drivers').flush([]);
        await fixture.whenStable();
      }
      fixture.destroy();
    }
    http.verify();
  });
});