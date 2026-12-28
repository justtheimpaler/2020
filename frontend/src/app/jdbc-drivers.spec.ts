import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { JdbcDrivers, ManagedJdbcDriver } from './jdbc-drivers';

describe('JDBC driver management', () => {
  let fixture: ComponentFixture<JdbcDrivers>;
  let page: JdbcDrivers;
  let http: HttpTestingController;
  const driver: ManagedJdbcDriver = { id: 4, databaseEngine: 'PostgreSQL', driverLocation: 'postgresql.jar',
    driverClass: 'org.postgresql.Driver', enabled: false };

  beforeEach(async () => {
    TestBed.configureTestingModule({ imports: [JdbcDrivers], providers: [provideHttpClient(), provideHttpClientTesting()] });
    fixture = TestBed.createComponent(JdbcDrivers);
    page = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne('/api/admin/jdbc-drivers').flush([driver]);
    http.expectOne('/api/admin/jdbc-drivers/locations').flush(['postgresql.jar', 'vendor/nested/driver.jar']);
    await fixture.whenStable();
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('creates a disabled driver definition and enables it separately', async () => {
    page.form.patchValue({ databaseEngine: 'MySQL', driverLocation: 'postgresql.jar', driverClass: 'example.Driver' });
    const saving = page.save();
    const request = http.expectOne('/api/admin/jdbc-drivers');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ databaseEngine: 'MySQL', driverLocation: 'postgresql.jar', driverClass: 'example.Driver' });
    request.flush({ ...driver, databaseEngine: 'MySQL', driverClass: 'example.Driver' });
    await saving;

    page.selectDriver(4);
    const enabling = page.setEnabled(true);
    const enableRequest = http.expectOne('/api/admin/jdbc-drivers/4/enabled');
    expect(enableRequest.request.body).toEqual({ enabled: true });
    enableRequest.flush(null);
    await enabling;
    expect(page.selected()?.enabled).toBe(true);
  });

  it('requires an installed JAR and valid Java driver class', () => {
    expect(page.form.valid).toBe(false);
    page.form.patchValue({ databaseEngine: 'PostgreSQL', driverLocation: 'missing.jar', driverClass: 'org.postgresql.Driver' });
    expect(page.form.controls.driverLocation.hasError('unavailable')).toBe(true);
    page.form.controls.driverLocation.setValue('postgresql.jar');
    expect(page.form.controls.driverLocation.valid).toBe(true);
    page.form.controls.driverClass.setValue('not a class');
    expect(page.form.controls.driverClass.invalid).toBe(true);
  });
});
