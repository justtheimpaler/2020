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
    expect((fixture.nativeElement.querySelector('#manage-jdbc-driver') as HTMLSelectElement).options[0].textContent?.trim())
      .toBe('--- New JDBC driver ---');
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

  it('clones a driver as a new disabled definition', async () => {
    page.selectDriver(4);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#jdbc-drivers-title').textContent).toBe('Manage JDBC Drivers');
    expect(fixture.nativeElement.querySelector('#jdbc-driver-engine-hint').textContent.trim())
      .toBe('Generic name of the database type, such as PostgreSQL, Oracle, DB2, MySQL, etc.');
    const statusButtons = Array.from(fixture.nativeElement.querySelectorAll('button') as NodeListOf<HTMLButtonElement>)
      .map(button => button.textContent?.trim()).filter(label => label?.toLowerCase().includes('jdbc driver') && !label.startsWith('Refresh'));
    expect(statusButtons.slice(0, 2)).toEqual(['Enable JDBC driver', 'Clone as new JDBC Driver']);
    expect(fixture.nativeElement.querySelector('.jdbc-driver-clone')).not.toBeNull();
    page.cloneDriver();
    expect(page.selected()).toBeNull();
    expect(page.form.getRawValue()).toEqual({ databaseEngine: driver.databaseEngine,
      driverLocation: driver.driverLocation, driverClass: driver.driverClass });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('button[type="submit"]').textContent).toContain('Add JDBC driver');
    const saving = page.save();
    const request = http.expectOne('/api/admin/jdbc-drivers');
    expect(request.request.method).toBe('POST');
    request.flush({ ...driver, id: 5, enabled: false });
    await saving;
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
