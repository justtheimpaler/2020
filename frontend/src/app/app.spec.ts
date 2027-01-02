import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { By } from '@angular/platform-browser';
import { App, QueryCard } from './app';
import { Admin } from './admin';
import { RoleGrants } from './role-grants';
import { Users } from './users';
import { scheduleForm } from './schedule';
import { vi } from 'vitest';
import { activeTeamInterceptor } from './team-context';

describe('20/20', () => {
  let app: App;
  let http: HttpTestingController;
  let fixture: ComponentFixture<App>;
  const query: QueryCard = {
    id: 102, title: 'Account transactions', description: 'Filter by amount',
    actions: { preview: true, csv: true, xlsx: false, email: false },
    scheduled: false,
    cronSchedule: null,
    parameters: [{ id: 1, name: 'amount', label: 'Minimum amount', type: 'NUMERIC',
      required: true, pattern: null, maxLength: 20, minimum: 0, maximum: 100 }]
  };
  const balances: QueryCard = {
    ...query, id: 101, title: 'Account balances', description: 'Current balances for all accounts.',
    scheduled: true, cronSchedule: '0 0 8 * * ?', parameters: []
  };
  const clients: QueryCard = {
    ...query, id: 201, title: 'Client directory', description: 'Current client information.', scheduled: true, parameters: []
  };
  const accountingTheme = { foregroundColor: '#30343b', backgroundColor: '#f6b26b', accentColor: '#fff8f0' };
  const salesTheme = { foregroundColor: '#172033', backgroundColor: '#f7f3ea', accentColor: '#168c83' };

  function showCatalog(): void {
    app.user.set({ username: 'alice' });
    app.groups.set([
      { id: 1, title: 'Accounting', queries: [query, balances], ...accountingTheme },
      { id: 2, title: 'Sales', queries: [clients], ...salesTheme }
    ]);
    fixture.detectChanges();
  }

  function search(term: string): HTMLInputElement {
    const input: HTMLInputElement = fixture.nativeElement.querySelector('#query-search');
    input.value = term;
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    return input;
  }

  beforeEach(async () => {
    TestBed.configureTestingModule({
      imports: [App], providers: [provideHttpClient(withInterceptors([activeTeamInterceptor])), provideHttpClientTesting()]
    });
    fixture = TestBed.createComponent(App);
    app = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne('/api/config/badge').flush({ badge: 'DEMO' });
    await Promise.resolve();
    http.expectOne('/api/config/version').flush({ version: '1.0.0-SNAPSHOT' });
    await Promise.resolve();
    http.expectOne('/api/auth/csrf').flush({ token: 'test-token' });
    await Promise.resolve();
    http.expectOne('/api/auth/me').flush({}, { status: 401, statusText: 'Unauthorized' });
    await fixture.whenStable();
  });

  afterEach(() => http.verify());

  it('precedes every query title with an icon in its saved color', () => {
    app.user.set({ username: 'alice' });
    app.groups.set([{ id: 1, title: 'Accounting', queries: [
      { ...query, queryColor: '#b91c1c' }, { ...balances, queryColor: '#15803d' }, clients
    ] }]);
    fixture.detectChanges();
    const icons: SVGElement[] = Array.from(fixture.nativeElement.querySelectorAll('.query-card h3 > .query-icon'));
    expect(icons).toHaveLength(3);
    expect(icons.map(icon => icon.style.color)).toEqual(['rgb(185, 28, 28)', 'rgb(21, 128, 61)', 'rgb(49, 95, 229)']);
    for (const icon of icons) {
      expect(icon.parentElement?.firstElementChild).toBe(icon);
      expect(icon.getAttribute('aria-hidden')).toBe('true');
      expect(icon.getAttribute('focusable')).toBe('false');
    }
  });

  it('starts logged out without showing an error for a missing session', () => {
    expect(app.user()).toBeNull();
    expect(app.initializing()).toBe(false);
    expect(app.error()).toBe('');
  });

  it('renders the configured app badge next to the tagline and omits blank badges', () => {
    const tagline: HTMLElement = fixture.nativeElement.querySelector('.tagline');
    const badge: HTMLElement = fixture.nativeElement.querySelector('.header-badge');
    expect(app.appBadge()).toBe('DEMO');
    expect(badge.textContent?.trim()).toBe('DEMO');
    expect(tagline.nextElementSibling).toBe(badge);

    app.appBadge.set('   ');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.header-badge')).toBeNull();
  });

  it('opens the rendered User Manual in an accessible icon-button dialog', async () => {
    showCatalog();
    const button: HTMLButtonElement = fixture.nativeElement.querySelector('.user-manual-button');
    expect(button.getAttribute('aria-label')).toBe('User Manual');
    expect(button.title).toBe('User Manual');
    expect(button.textContent?.trim()).toBe('');
    expect(button.querySelector('svg[aria-hidden="true"]')).not.toBeNull();
    expect(button.nextElementSibling?.textContent?.trim()).toBe('alice');

    button.focus();
    button.click();
    fixture.detectChanges();
    const loading = app.openUserManual();
    const request = http.expectOne('/assets/USER_MANUAL.md');
    expect(request.request.method).toBe('GET');
    expect(fixture.nativeElement.querySelector('.user-manual-panel[role="dialog"][aria-modal="true"]')).not.toBeNull();
    request.flush('# Getting Started\n\nRead **this manual** and [installation details](INSTALLATION_MANUAL.md).');
    await loading;
    fixture.detectChanges();

    const panel: HTMLElement = fixture.nativeElement.querySelector('.user-manual-panel');
    expect(panel.getAttribute('aria-labelledby')).toBe('user-manual-title');
    expect(panel.querySelector('.markdown-content h1')?.textContent).toBe('Getting Started');
    expect(panel.querySelector('.markdown-content strong')?.textContent).toBe('this manual');
    expect(panel.querySelector<HTMLAnchorElement>('.markdown-content a')?.getAttribute('href'))
      .toBe('/assets/INSTALLATION_MANUAL.md');
    expect(document.activeElement).toBe(panel);

    panel.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.user-manual-panel')).toBeNull();
    expect(document.activeElement).toBe(button);

    button.click();
    fixture.detectChanges();
    http.expectNone('/assets/USER_MANUAL.md');
    fixture.nativeElement.querySelector('.user-manual-backdrop').click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.user-manual-panel')).toBeNull();
  });

  it('only exposes administration navigation and screens to administrators', async () => {
    showCatalog();
    expect(fixture.nativeElement.querySelector('.admin-navigation')).toBeNull();
    await app.navigate('access');
    await app.navigate('teams');
    await app.navigate('databases');
    await app.navigate('users');
    expect(app.screen()).toBe('library');
    http.expectNone('/api/admin/catalog');

    app.user.set({ username: 'admin', admin: true });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('.admin-navigation button')).toHaveLength(8);
    expect(Array.from(fixture.nativeElement.querySelectorAll('.admin-navigation button') as NodeListOf<HTMLButtonElement>)
      .map(button => button.getAttribute('aria-label') ?? button.textContent?.trim())).toEqual([
        'Query Library', 'Queries', 'Users', 'Roles', 'Databases', 'Teams', 'JDBC Drivers', 'Team summary'
      ]);
    const teamSummaryButton: HTMLButtonElement = fixture.nativeElement.querySelector('.team-summary-button');
    expect(teamSummaryButton.title).toBe('Team summary');
    const teamSummaryIcon: SVGElement = teamSummaryButton.querySelector('svg[aria-hidden="true"]')!;
    expect(teamSummaryIcon.getAttribute('width')).toBe('22');
    expect(teamSummaryIcon.getAttribute('height')).toBe('22');
    expect(teamSummaryButton.classList.contains('team-summary-button')).toBe(true);
    expect(teamSummaryButton.parentElement).toBe(fixture.nativeElement.querySelector('.admin-navigation').lastElementChild);
    expect(Array.from(fixture.nativeElement.querySelectorAll('.admin-navigation button') as NodeListOf<HTMLButtonElement>)
      .some(button => button.textContent?.trim() === 'Queries')).toBe(true);
    expect(Array.from(fixture.nativeElement.querySelectorAll('.admin-navigation button') as NodeListOf<HTMLButtonElement>)
      .some(button => button.textContent?.trim() === 'Teams')).toBe(true);
    expect(Array.from(fixture.nativeElement.querySelectorAll('.admin-navigation button') as NodeListOf<HTMLButtonElement>)
      .some(button => button.textContent?.trim() === 'Users')).toBe(true);
    await app.navigate('access');
    fixture.detectChanges();
    http.expectOne('/api/admin/grants').flush({ users: [], roles: [], grants: [] });
    http.expectOne('/api/admin/teams').flush([]);
    http.expectOne('/api/admin/catalog').flush({ users: [], roles: [], databases: [], queries: [] });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#role-grants-title').textContent).toBe('Manage Roles');
    expect(fixture.nativeElement.querySelector('#access-title').textContent).toBe('Query access');
    await app.navigate('create');
    fixture.detectChanges();
    http.expectOne('/api/admin/catalog').flush({ users: [], roles: [], databases: [], queries: [] });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#create-title').textContent).toBe('Manage Queries');
    await app.navigate('teams');
    fixture.detectChanges();
    http.expectOne('/api/admin/teams').flush([]);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#teams-title').textContent).toBe('Manage Teams');
    await app.navigate('users');
    fixture.detectChanges();
    http.expectOne('/api/admin/teams').flush([]);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#add-team-user-title').textContent).toBe('Add user');
    expect(fixture.nativeElement.querySelector('#users-roles-title').textContent).toBe('Users roles');
    expect(fixture.nativeElement.querySelector('#grant-team-roles-title').textContent).toBe('Grant roles');
  });

  it('resets administrator navigation and catalog state when a session expires', () => {
    app.user.set({ username: 'admin', admin: true });
    app.loginForm.controls.username.setValue('admin');
    app.screen.set('create');
    app.adminSessionExpired();
    fixture.detectChanges();
    expect(app.user()).toBeNull();
    expect(app.loginForm.controls.username.value).toBe('');
    expect(fixture.nativeElement.querySelector('#username').value).toBe('');
    expect(app.screen()).toBe('library');
    expect(app.groups()).toEqual([]);
    expect(app.error()).toContain('session expired');
  });

  it('clears the username when an API response returns an expired session to login', async () => {
    showCatalog();
    app.loginForm.controls.username.setValue('alice');
    const refreshing = app.refresh();
    http.expectOne('/api/queries').flush({}, { status: 401, statusText: 'Unauthorized' });
    await refreshing;
    fixture.detectChanges();
    expect(app.user()).toBeNull();
    expect(app.loginForm.controls.username.value).toBe('');
    expect(fixture.nativeElement.querySelector('#username').value).toBe('');
    expect(app.error()).toContain('session expired');
  });

  it('keeps the entered username after a failed sign-in so it can be retried', async () => {
    app.loginForm.setValue({ username: 'alice', password: 'incorrect' });
    const login = app.login();
    http.expectOne('/api/auth/csrf').flush({ token: 'before' });
    await Promise.resolve();
    http.expectOne('/api/auth/login').flush({}, { status: 401, statusText: 'Unauthorized' });
    await login;
    fixture.detectChanges();
    expect(app.user()).toBeNull();
    expect(app.loginForm.controls.username.value).toBe('alice');
    expect(fixture.nativeElement.querySelector('#username').value).toBe('alice');
    expect(app.error()).toContain('Invalid username or password');
  });

  it('requires one team for a multi-team maintainer and switches scoped management within the session', async () => {
    app.user.set({ username: 'maintainer', maintainer: true });
    app.maintainedTeams.set([
      { id: 3, name: 'Analytics', enabled: true }, { id: 4, name: 'Operations', enabled: true }
    ]);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.admin-navigation')).not.toBeNull();
    expect(fixture.nativeElement.querySelectorAll('.admin-navigation button')).toHaveLength(0);
    expect(fixture.nativeElement.querySelector('#team-selection-title').textContent).toBe('Choose a team to continue');
    expect(fixture.nativeElement.querySelector('#active-team-select').closest('.admin-navigation')).not.toBeNull();

    const selecting = app.chooseTeam(3);
    const initialCatalog = http.expectOne('/api/queries');
    expect(initialCatalog.request.headers.get('X-Active-Team')).toBe('3');
    initialCatalog.flush([]);
    await selecting;
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.admin-navigation button').textContent.trim()).toBe('Query Library');
    expect(fixture.nativeElement.querySelector('.active-team-banner label').textContent.trim()).toBe('Team:');
    expect(fixture.nativeElement.querySelector('#active-team-select').value).toBe('3');
    expect(Array.from(fixture.nativeElement.querySelectorAll('.admin-navigation button') as NodeListOf<HTMLButtonElement>)
      .map(button => button.getAttribute('aria-label') ?? button.textContent?.trim())).toEqual([
        'Query Library', 'Queries', 'Users', 'Roles', 'Databases', 'Team summary'
      ]);
    expect(fixture.nativeElement.querySelector('.active-team-banner').nextElementSibling)
      .toBe(fixture.nativeElement.querySelector('.team-summary-button'));
    await app.navigate('users');
    fixture.detectChanges();
    const teamUsers = http.expectOne('/api/admin/users/team');
    expect(teamUsers.request.headers.get('X-Active-Team')).toBe('3');
    teamUsers.flush([{ id: 4, username: 'analyst', enabled: true, roles: 'QUERY USER' }]);
    const grants = http.expectOne('/api/admin/grants/team');
    expect(grants.request.headers.get('X-Active-Team')).toBe('3');
    grants.flush({
      users: [{ id: 4, username: 'analyst', enabled: true }],
      roles: [{ id: 31, name: 'Analytics viewer', role: 'QUERY USER', teamId: 3, teamName: 'Analytics', enabled: true }],
      grants: []
    });
    await Promise.resolve();
    await Promise.resolve();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(app.screen()).toBe('users');
    expect(fixture.nativeElement.querySelector('#team-users-page-title').textContent).toBe('Manage Users');
    expect(fixture.nativeElement.textContent).toContain('analyst');
    expect(fixture.nativeElement.textContent).toContain('Analytics viewer');
    expect(fixture.nativeElement.querySelector('app-users')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('app-role-grants')).toBeNull();
    await app.navigate('databases');
    fixture.detectChanges();
    const databaseList = http.expectOne('/api/admin/databases');
    expect(databaseList.request.headers.get('X-Active-Team')).toBe('3');
    databaseList.flush([{ id: 8, title: 'Reports', url: 'jdbc:postgresql://db/reports', username: 'reader', teamId: 3, jdbcDriverId: 4, enabled: true }]);
    http.expectOne('/api/admin/databases/drivers').flush([{ id: 4, databaseEngine: 'PostgreSQL', driverLocation: 'postgresql.jar', driverClass: 'org.postgresql.Driver', enabled: true }]);
    http.expectOne('/api/admin/databases/colors').flush([{ id: 39, rbg: '#455a64' }]);
    http.expectOne('/api/maintainer/summary').flush([{
      id: 3, name: 'Analytics', enabled: true, databases: [{ id: 8, title: 'Reports', enabled: true }], users: [], queries: []
    }]);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(app.screen()).toBe('databases');
    expect(fixture.nativeElement.querySelector('#databases-title').textContent).toBe('Manage Databases');
    expect(fixture.nativeElement.textContent).toContain('Reports');
    expect(fixture.nativeElement.querySelector('#summary-users-title')).toBeNull();
    expect(fixture.nativeElement.querySelector('#database-url')).not.toBeNull();

    const switcher: HTMLSelectElement = fixture.nativeElement.querySelector('#active-team-select');
    switcher.value = '4';
    const switched = app.chooseTeam(+switcher.value);
    fixture.detectChanges();
    const newCatalog = http.expectOne('/api/queries');
    expect(newCatalog.request.headers.get('X-Active-Team')).toBe('4');
    newCatalog.flush([]);
    await switched;
    fixture.detectChanges();
    expect(app.activeTeam()?.name).toBe('Operations');
    expect(app.screen()).toBe('library');
    expect(fixture.nativeElement.querySelector('.active-team-banner').textContent).toContain('Operations');
  });

  it('automatically selects the only assigned team before showing the main menu', async () => {
    app.loginForm.setValue({ username: 'maintainer', password: 'secret' });
    const login = app.login();
    http.expectOne('/api/auth/csrf').flush({ token: 'before' });
    await Promise.resolve();
    http.expectOne('/api/auth/login').flush({ username: 'maintainer', maintainer: true });
    await Promise.resolve();
    http.expectOne('/api/auth/csrf').flush({ token: 'after' });
    await Promise.resolve();
    http.expectOne('/api/maintainer/summary/teams').flush([{ id: 5, name: 'Research', enabled: true }]);
    await Promise.resolve();
    const catalog = http.expectOne('/api/queries');
    expect(catalog.request.headers.get('X-Active-Team')).toBe('5');
    catalog.flush([]);
    await login;
    fixture.detectChanges();
    expect(app.activeTeam()?.name).toBe('Research');
    expect(fixture.nativeElement.querySelector('.admin-navigation')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('#active-team-select')).toBeNull();
    expect(fixture.nativeElement.querySelector('.active-team-banner').textContent).toContain('Research');
    expect(fixture.nativeElement.querySelector('.active-team-banner').nextElementSibling)
      .toBe(fixture.nativeElement.querySelector('.team-summary-button'));
  });

  it('focuses the username on initial login and when a session ends', async () => {
    fixture.detectChanges();
    await fixture.whenStable();
    expect(document.activeElement).toBe(fixture.nativeElement.querySelector('#username'));
    showCatalog();
    app.adminSessionExpired();
    fixture.detectChanges();
    await fixture.whenStable();
    expect(document.activeElement).toBe(fixture.nativeElement.querySelector('#username'));
  });

  it('opens the user management page only for administrators', async () => {
    app.user.set({ username: 'admin', admin: true });
    await app.navigate('users');
    fixture.detectChanges();
    http.expectOne('/api/admin/teams').flush([]);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#add-team-user-title').textContent).toBe('Add user');
    expect(fixture.nativeElement.querySelector('#users-roles-title').textContent).toBe('Users roles');
    expect(fixture.nativeElement.querySelector('#grant-team-roles-title').textContent).toBe('Grant roles');
  });

  it('shows a team selector for administrators and waits for a team before loading members', async () => {
    app.user.set({ username: 'admin', admin: true });
    await app.navigate('users');
    fixture.detectChanges();
    http.expectOne('/api/admin/teams').flush([{ id: 3, name: 'Sales', enabled: true }]);
    await Promise.resolve();
    await Promise.resolve();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#users-team').value).toBe('3');
    http.expectOne('/api/admin/users/team?teamId=3').flush([]);
    http.expectOne('/api/admin/grants/team?teamId=3').flush({ users: [], roles: [], grants: [] });
    await Promise.resolve();
    await Promise.resolve();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#grant-team-user').value).toBe('');
  });

  it('renders boolean parameters as checkboxes and submits required false and true values', async () => {
    showCatalog();
    for (const checked of [false, true]) {
      app.choose({ ...query, parameters: [{ ...query.parameters[0], name: 'flag', type: 'BOOLEAN',
        maxLength: null, minimum: null, maximum: null }] }, 'preview');
      fixture.detectChanges();
      const checkbox: HTMLInputElement = fixture.nativeElement.querySelector('#param-flag');
      expect(checkbox.type).toBe('checkbox');
      expect(checkbox.checked).toBe(false);
      expect(checkbox.required).toBe(false);
      if (checked) checkbox.click();
      expect(app.parameterForm.controls['flag'].value).toBe(checked);
      expect(app.parameterForm.valid).toBe(true);
      const running = app.run();
      const request = http.expectOne('/api/queries/102/preview');
      expect(request.request.body).toEqual({ parameters: { flag: String(checked) } });
      request.flush({ columns: ['flag'], rows: [[checked]], truncated: false });
      await running;
    }
  });

  it('renders configured single-choice radios in the query dialog and submits the selected value', async () => {
    showCatalog();
    const choiceQuery = { ...query, parameters: [{ ...query.parameters[0], name: 'status', label: 'Status',
      type: 'STRING_SELECT_ONE_RADIO' as const, required: true, optionValues: 'Open,Closed,Pending',
      maxLength: null, minimum: null, maximum: null }] };
    app.choose(choiceQuery, 'preview');
    fixture.detectChanges();
    const radios: NodeListOf<HTMLInputElement> = fixture.nativeElement.querySelectorAll('input[type="radio"]');
    expect(Array.from(radios, radio => radio.value)).toEqual(['Open', 'Closed', 'Pending']);
    radios[1].click();
    expect(app.parameterForm.controls['status'].value).toBe('Closed');
    const running = app.run();
    const request = http.expectOne('/api/queries/102/preview');
    expect(request.request.body).toEqual({ parameters: { status: 'Closed' } });
    request.flush({ columns: ['status'], rows: [['Closed']], truncated: false });
    await running;
  });

  it('displays the backend version on loading, sign-in, and catalog screens', () => {
    const expected = '20/20 · Version 1.0.0-SNAPSHOT';
    expect(app.version()).toBe('1.0.0-SNAPSHOT');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('footer.app-footer').textContent.trim()).toBe(expected);

    app.initializing.set(true);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('footer.app-footer').textContent.trim()).toBe(expected);

    app.initializing.set(false);
    showCatalog();
    expect(fixture.nativeElement.querySelector('footer.app-footer').textContent.trim()).toBe(expected);
    expect(fixture.nativeElement.querySelectorAll('footer.app-footer')).toHaveLength(1);
  });

  it('logs in, refreshes CSRF, and loads the authorized catalog', async () => {
    app.loginForm.setValue({ username: 'alice', password: 'test-password' });
    const login = app.login();
    http.expectOne('/api/auth/csrf').flush({ token: 'before' });
    await Promise.resolve();
    const request = http.expectOne('/api/auth/login');
    expect(request.request.body).toEqual({ username: 'alice', password: 'test-password' });
    request.flush({ username: 'alice' });
    await Promise.resolve();
    http.expectOne('/api/auth/csrf').flush({ token: 'after' });
    await Promise.resolve();
    http.expectOne('/api/queries').flush([{ id: 1, title: 'Accounting', queries: [query] }]);
    await login;
    expect(app.user()?.username).toBe('alice');
    expect(app.groups()[0].title).toBe('Accounting');
    expect(app.loginForm.controls.password.value).toBe('');
  });

  it('always renders preview and both downloads but no email for non-scheduled queries', async () => {
    app.user.set({ username: 'alice' });
    app.groups.set([{ id: 1, title: 'Accounting', queries: [query] }]);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.database-group h2').textContent).toContain('Accounting');
    const actions = fixture.nativeElement.querySelector('.actions').textContent;
    expect(actions).toContain('Preview');
    expect(actions).toContain('CSV');
    expect(actions).toContain('XLSX');
    expect(actions).not.toContain('Send email');
    expect(fixture.nativeElement.querySelectorAll('.actions button')).toHaveLength(3);
    expect(fixture.nativeElement.querySelectorAll('.actions .action-icon')).toHaveLength(3);
  });

  it('renders distinct color classes on decorative action icons and preserves labels and disabled states', () => {
    app.user.set({ username: 'alice' });
    app.groups.set([{ id: 1, title: 'Accounting', queries: [{
      ...query, scheduled: true, actions: { preview: false, csv: false, xlsx: false, email: false }
    }] }]);
    fixture.detectChanges();
    const buttons = Array.from(fixture.nativeElement.querySelectorAll('.actions button') as NodeListOf<HTMLButtonElement>);
    expect(buttons.map(button => button.textContent?.trim())).toEqual(['Preview', 'CSV', 'XLSX', 'Run now']);
    const actions = ['preview', 'csv', 'xlsx', 'email'];
    for (const [index, button] of buttons.entries()) {
      const icon = button.querySelector('svg.action-icon');
      expect(icon).not.toBeNull();
      expect(icon?.classList.contains(`action-icon--${actions[index]}`)).toBe(true);
      expect(icon?.getAttribute('aria-hidden')).toBe('true');
      expect(icon?.getAttribute('focusable')).toBe('false');
      expect(icon?.getAttribute('stroke')).toBe('currentColor');
      expect(button.querySelector('span')?.textContent?.trim()).toBe(button.textContent?.trim());
      expect(button.disabled).toBe(false);
    }
    app.busy.set(true);
    fixture.detectChanges();
    for (const [index, button] of buttons.entries()) {
      expect(button.disabled).toBe(true);
      expect(button.querySelector(`svg.action-icon--${actions[index]}`)).not.toBeNull();
    }
  });

  it('chooses the correct action when clicking each decorative icon', () => {
    app.user.set({ username: 'alice' });
    const choose = vi.spyOn(app, 'choose').mockImplementation(() => {});
    app.groups.set([{ id: 1, title: 'Accounting', queries: [{
      ...query, scheduled: true, actions: { preview: false, csv: false, xlsx: false, email: false }
    }] }]);
    fixture.detectChanges();
    const icons: NodeListOf<SVGElement> = fixture.nativeElement.querySelectorAll('.actions .action-icon');
    for (const [index, action] of (['preview', 'csv', 'xlsx', 'email'] as const).entries()) {
      icons[index].dispatchEvent(new MouseEvent('click', { bubbles: true }));
      expect(choose).toHaveBeenLastCalledWith(expect.objectContaining({ id: query.id }), action);
    }
    choose.mockRestore();
  });

  it('renders database icons before titles with all three configured theme colors', () => {
    showCatalog();
    const headings: NodeListOf<HTMLElement> = fixture.nativeElement.querySelectorAll('.database-heading');
    for (const [index, theme] of [accountingTheme, salesTheme].entries()) {
      expect(headings[index].style.getPropertyValue('--database-foreground')).toBe(theme.foregroundColor);
      expect(headings[index].style.getPropertyValue('--database-background')).toBe(theme.backgroundColor);
      expect(headings[index].style.getPropertyValue('--database-accent')).toBe(theme.accentColor);
    }
    expect(headings[0].querySelector('h2')?.id).toBe('database-1');
    const icons: NodeListOf<SVGElement> = fixture.nativeElement.querySelectorAll('.database-icon');
    expect(icons).toHaveLength(2);
    for (const [index, icon] of Array.from(icons).entries()) {
      expect(icon.parentElement).toBe(headings[index].querySelector('h2'));
      expect(icon.getAttribute('aria-hidden')).toBe('true');
      expect(icon.getAttribute('focusable')).toBe('false');
    }
  });

  it('preserves configured database colors while filtering queries', () => {
    showCatalog();
    search('amount');
    const heading: HTMLElement = fixture.nativeElement.querySelector('.database-heading');
    expect(heading.style.getPropertyValue('--database-foreground')).toBe(accountingTheme.foregroundColor);
    expect(heading.style.getPropertyValue('--database-background')).toBe(accountingTheme.backgroundColor);
    expect(heading.style.getPropertyValue('--database-accent')).toBe(accountingTheme.accentColor);
    expect(app.filteredGroups()[0].foregroundColor).toBe(accountingTheme.foregroundColor);
  });

  it('uses fallback heading colors for missing, null, or blank catalog colors', () => {
    app.user.set({ username: 'alice' });
    app.groups.set([{ id: 1, title: 'Accounting', queries: [query], backgroundColor: null, accentColor: '   ' }]);
    fixture.detectChanges();
    const heading: HTMLElement = fixture.nativeElement.querySelector('.database-heading');
    expect(heading.style.getPropertyValue('--database-foreground')).toBe('#17243f');
    expect(heading.style.getPropertyValue('--database-background')).toBe('#e8eef8');
    expect(heading.style.getPropertyValue('--database-accent')).toBe('#315fe5');
  });

  it('searches titles case-insensitively and trims surrounding whitespace', () => {
    showCatalog();
    search('  ACCOUNT  ');

    expect(app.filteredGroups().map(group => group.id)).toEqual([1]);
    expect(fixture.nativeElement.querySelectorAll('.query-card')).toHaveLength(2);
    expect(fixture.nativeElement.querySelector('.database-group .count').textContent).toContain('2 queries');
    expect(fixture.nativeElement.querySelector('.database-group h2').textContent).toContain('Accounting');
  });

  it('searches descriptions even when the title does not match', () => {
    showCatalog();
    search('AMOUNT');

    expect(app.filteredGroups()[0].queries.map(card => card.id)).toEqual([102]);
    expect(fixture.nativeElement.querySelectorAll('.query-card')).toHaveLength(1);
    expect(fixture.nativeElement.querySelector('.query-card h3').textContent).toContain('Account transactions');
    expect(fixture.nativeElement.querySelector('.database-group .count').textContent).toContain('1 query');
  });

  it('keeps matching database groups without changing the original catalog', () => {
    showCatalog();
    const original = app.groups();
    search('current');

    expect(app.filteredGroups().map(group => group.queries.map(card => card.id))).toEqual([[101], [201]]);
    expect(fixture.nativeElement.querySelectorAll('.database-group')).toHaveLength(2);
    expect(fixture.nativeElement.querySelectorAll('.query-card')).toHaveLength(2);
    expect(app.groups()).toBe(original);
    expect(app.groups()[0].queries).toEqual([query, balances]);
  });

  it('treats a blank or whitespace-only search as no filter', () => {
    showCatalog();
    search('   ');

    expect(app.filteredGroups()).toBe(app.groups());
    expect(fixture.nativeElement.querySelectorAll('.query-card')).toHaveLength(3);
  });

  it('shows a no-match status and treats search terms as literal text', () => {
    showCatalog();
    search('.*');

    expect(app.filteredGroups()).toEqual([]);
    expect(fixture.nativeElement.querySelectorAll('.database-group')).toHaveLength(0);
    expect(fixture.nativeElement.querySelector('.empty[role="status"]').textContent).toContain('No queries match your search');
    expect(fixture.nativeElement.textContent).not.toContain('No queries have been assigned');
  });

  it('clears the filter with the reset icon and returns focus to the search field', () => {
    showCatalog();
    const reset: HTMLButtonElement = fixture.nativeElement.querySelector('button[aria-label="Reset query search"]');
    expect(reset.disabled).toBe(true);
    expect(reset.querySelector('svg[aria-hidden="true"]')).not.toBeNull();
    const input = search('amount');
    expect(reset.disabled).toBe(false);
    expect(fixture.nativeElement.querySelectorAll('.query-card')).toHaveLength(1);

    reset.click();
    fixture.detectChanges();

    expect(app.searchTerm()).toBe('');
    expect(input.value).toBe('');
    expect(reset.disabled).toBe(true);
    expect(document.activeElement).toBe(input);
    expect(fixture.nativeElement.querySelectorAll('.query-card')).toHaveLength(3);
  });

  it('keeps the no-assigned-queries message for users with an empty catalog', () => {
    app.user.set({ username: 'no-queries' });
    fixture.detectChanges();
    search('amount');

    expect(fixture.nativeElement.querySelector('.empty[role="status"]').textContent.trim())
      .toBe('No queries have been assigned to your account. Contact the team administrator.');
    expect(fixture.nativeElement.textContent).not.toContain('No queries match your search');
  });

  it('reapplies the current search when the catalog is refreshed', async () => {
    showCatalog();
    search('current');
    const refresh = app.refresh();
    http.expectOne('/api/queries').flush([{ id: 2, title: 'Sales', queries: [clients] }]);
    await refresh;
    fixture.detectChanges();

    expect(app.searchTerm()).toBe('current');
    expect(app.filteredGroups().map(group => group.id)).toEqual([2]);
    expect(fixture.nativeElement.querySelectorAll('.query-card')).toHaveLength(1);
  });

  it('clears the username and search when signing out and returns to the login screen', async () => {
    showCatalog();
    app.loginForm.controls.username.setValue('alice');
    search('amount');
    const logout = app.logout();
    http.expectOne('/api/auth/logout').flush({});
    await Promise.resolve();
    http.expectOne('/api/auth/csrf').flush({ token: 'after-logout' });
    await logout;
    fixture.detectChanges();

    expect(app.loginForm.controls.username.value).toBe('');
    expect(fixture.nativeElement.querySelector('#username').value).toBe('');
    expect(app.searchTerm()).toBe('');
    expect(app.filteredGroups()).toEqual([]);
    expect(fixture.nativeElement.querySelector('#query-search')).toBeNull();
  });

  it('opens interactive parameters without running and blocks invalid values', async () => {
    showCatalog();
    app.choose(query, 'preview');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="dialog"]')).not.toBeNull();
    http.expectNone('/api/queries/102/preview');
    expect(app.selected()?.query.id).toBe(102);
    await app.run();
    expect(app.parameterError('amount')).toContain('required');
    app.parameterForm.controls['amount'].setValue('-1');
    await app.run();
    expect(app.parameterError('amount')).toContain('Minimum');
    http.expectNone('/api/queries/102/preview');
  });

  it('preserves query badges and displays English schedules instead of raw cron expressions', () => {
    showCatalog();
    const badges: NodeListOf<HTMLElement> = fixture.nativeElement.querySelectorAll('.query-card .badge');
    expect(Array.from(badges, badge => badge.textContent?.trim())).toEqual(['Parameters', 'Scheduled', 'Scheduled']);
    expect(Array.from(badges, badge => badge.classList.contains('badge--parameters'))).toEqual([true, false, false]);
    const schedules: NodeListOf<HTMLElement> = fixture.nativeElement.querySelectorAll('.query-schedule');
    expect(schedules).toHaveLength(2);
    expect(schedules[0].textContent).toContain('At 08:00');
    expect(schedules[0].textContent).toContain("server's time zone");
    expect(schedules[0].textContent).not.toContain('0 0 8 * * ?');
    expect(schedules[1].textContent).toContain('No schedule configured');
    expect(fixture.nativeElement.querySelector('.query-card code')).toBeNull();
  });

  it('shows a decorative clock beside email schedules only for scheduled queries', () => {
    showCatalog();
    const cards: NodeListOf<HTMLElement> = fixture.nativeElement.querySelectorAll('.query-card');
    expect(fixture.nativeElement.querySelectorAll('.query-schedule .schedule-icon')).toHaveLength(2);
    for (const card of Array.from(cards)) {
      const schedule = card.querySelector('.query-schedule');
      const clock = card.querySelector('.schedule-icon');
      if (schedule) {
        expect(clock?.closest('.query-schedule')).toBe(schedule);
        expect(clock?.getAttribute('aria-hidden')).toBe('true');
        expect(clock?.getAttribute('focusable')).toBe('false');
      } else {
        expect(clock).toBeNull();
      }
    }
  });

  it('describes structured schedules in English with month, last-day, and weekday restrictions', () => {
    const form = scheduleForm();
    form.controls.dayOfMonth.patchValue({ mode: 'LAST_DAY' });
    form.controls.weekday.patchValue({ mode: 'VALUES', values: [1, 5] });
    form.controls.month.patchValue({ mode: 'VALUES', values: [2, 6] });
    app.user.set({ username: 'alice' });
    app.groups.set([{ id: 1, title: 'Accounting', queries: [
      { ...balances, schedule: form.getRawValue(), cronSchedule: '0 0 3 * * ?' },
      { ...query, schedule: form.getRawValue() }
    ] }]);
    fixture.detectChanges();

    const summaries: NodeListOf<HTMLElement> = fixture.nativeElement.querySelectorAll('.query-schedule');
    expect(summaries).toHaveLength(1);
    const text = summaries[0].textContent;
    expect(text).toContain('At 08:00');
    expect(text).toContain('last day of the month');
    expect(text).toContain('February');
    expect(text).toContain('June');
    expect(text).toContain('only on Monday and Friday');
    expect(text).not.toContain('Day of the month:');
    expect(text).not.toContain('At 03:00');
  });

  it.each([null, '', '   ', 'not-a-cron'])('handles missing or invalid legacy schedules safely (%s)', cronSchedule => {
    app.user.set({ username: 'alice' });
    app.groups.set([{ id: 1, title: 'Accounting', queries: [{ ...balances, cronSchedule }] }]);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.query-schedule').textContent).toContain(cronSchedule?.trim()
      ? 'Invalid or unsupported cron schedule' : 'No schedule configured');
  });

  it.each([
    { kind: 'ranges', cronSchedule: '0 0 3 * * ?' },
    { kind: 'last-day', cronSchedule: '0 0 3 * * ?' },
    { kind: 'legacy-cron', cronSchedule: '0 0 8 L * ?' },
    { kind: 'missing-null', cronSchedule: null },
    { kind: 'missing-empty', cronSchedule: '' },
    { kind: 'missing-whitespace', cronSchedule: '   ' }
  ])('matches the query editor summary for the same saved $kind schedule', async ({ kind, cronSchedule }) => {
    const form = scheduleForm();
    if (kind === 'ranges') {
      form.controls.dayOfMonth.patchValue({ mode: 'RANGE', from: 1, to: 3 });
      form.controls.hour.patchValue({ mode: 'RANGE', from: 8, to: 10 });
      form.controls.month.patchValue({ mode: 'RANGE', from: 1, to: 3 });
    } else {
      form.controls.dayOfMonth.patchValue({ mode: 'LAST_DAY' });
      form.controls.month.patchValue({ mode: 'VALUES', values: [2, 6] });
    }
    form.controls.weekday.patchValue({ mode: 'RANGE', from: 1, to: 5 });
    const card: QueryCard = { ...balances, schedule: ['ranges', 'last-day'].includes(kind) ? form.getRawValue() : null,
      cronSchedule };
    app.user.set({ username: 'admin', admin: true });
    await app.navigate('create');
    fixture.detectChanges();
    http.expectOne('/api/admin/catalog').flush({ users: [], roles: [], databases: [{ id: 1, title: 'Accounting', enabled: true }],
      queries: [{ id: card.id, databaseId: 1, databaseTitle: 'Accounting', title: card.title, enabled: true }] });
    await fixture.whenStable();
    const admin = fixture.debugElement.query(By.directive(Admin)).componentInstance as Admin;
    const loading = admin.selectQuery(card.id);
    http.expectOne(`/api/admin/queries/${card.id}`).flush({ id: card.id, enabled: true, assignedRoles: 1,
      definition: { ...card, databaseId: 1, sql: 'select 1', previewLimit: 1000,
        emailTo: 'reports@example.com', emailSubject: null } });
    await loading;
    fixture.detectChanges();
    const editorText = fixture.nativeElement.querySelector('#schedule-summary').textContent
      .replace(/\s+/g, ' ').replace('Schedule summary:', '').trim();

    const navigating = app.navigate('library');
    http.expectOne('/api/queries').flush([{ id: 1, title: 'Accounting', queries: [card] }]);
    await navigating;
    fixture.detectChanges();
    const libraryText = fixture.nativeElement.querySelector('.query-schedule').textContent
      .replace(/\s+/g, ' ').replace('Email schedule:', '').trim();
    expect(libraryText).toBe(editorText);
    http.expectNone(request => request.method === 'PUT' || request.method === 'POST');
  });

  it('omits the Parameters badge for parameterless query 204 without hiding other query badges', () => {
    app.user.set({ username: 'alice' });
    app.groups.set([{ id: 2, title: 'Sales', queries: [
      query, { ...query, id: 204, parameters: [] }, clients
    ] }]);
    fixture.detectChanges();

    const cards: NodeListOf<HTMLElement> = fixture.nativeElement.querySelectorAll('.query-card');
    expect(cards).toHaveLength(3);
    expect(cards[0].querySelector('.badge--parameters')?.textContent?.trim()).toBe('Parameters');
    expect(cards[1].querySelector('.badge')).toBeNull();
    expect(cards[1].querySelectorAll('.actions button')).toHaveLength(3);
    expect(cards[2].querySelector('.badge')?.textContent?.trim()).toBe('Scheduled');
  });

  it('allows immediate manual execution of scheduled queries without opening a parameter dialog', async () => {
    showCatalog();
    app.choose(balances, 'preview');
    fixture.detectChanges();

    expect(app.busy()).toBe(true);
    expect(fixture.nativeElement.querySelector('[role="dialog"]')).toBeNull();
    const request = http.expectOne('/api/queries/101/preview');
    expect(request.request.body).toEqual({ parameters: {} });
    request.flush({ columns: ['balance'], rows: [[42]], truncated: false });
    await fixture.whenStable();

    expect(app.result()?.rows).toEqual([[42]]);
    expect(app.selected()).toBeNull();
    expect(app.busy()).toBe(false);
  });

  it('keeps the preview clipboard status area mounted before and after copying', () => {
    showCatalog();
    app.result.set({ columns: ['account'], rows: [['Checking']], truncated: false });
    fixture.detectChanges();

    const status: HTMLElement = fixture.nativeElement.querySelector('.copy-status-slot');
    expect(status).not.toBeNull();
    expect(status.textContent?.trim()).toBe('');
    app.copyStatus.set('Preview data copied to the clipboard in tabular and HTML formats.');
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('.copy-status-slot')).toBe(status);
    expect(status.textContent).toContain('Preview data copied to the clipboard');
  });

  it('filters preview rows by text and sorts them by clicking a column heading', () => {
    showCatalog();
    app.result.set({ columns: ['account', 'balance'], rows: [['Savings', 20], ['Checking', 3], ['Reserve', 12]], truncated: false });
    fixture.detectChanges();

    const balanceHeader: HTMLButtonElement = fixture.nativeElement.querySelectorAll('.preview-sort-button')[1];
    balanceHeader.click();
    fixture.detectChanges();
    expect(app.previewRows().map(row => row[1])).toEqual([3, 12, 20]);
    expect(balanceHeader.parentElement?.getAttribute('aria-sort')).toBe('ascending');

    const searchInput: HTMLInputElement = fixture.nativeElement.querySelector('#preview-row-search');
    searchInput.value = 'sav';
    searchInput.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(app.previewRows()).toEqual([['Savings', 20]]);
    expect(fixture.nativeElement.querySelector('.results-heading .count').textContent).toContain('1 of 3');

    (fixture.nativeElement.querySelector('[aria-label="Reset row search"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(app.previewSearchTerm()).toBe('');
    expect(app.previewSort()).toEqual({ column: 1, direction: 'asc' });
    expect(app.previewRows().map(row => row[0])).toEqual(['Checking', 'Reserve', 'Savings']);
  });

  it('immediately previews parameterless interactive queries without reusing previous parameters', async () => {
    showCatalog();
    app.choose(query, 'preview');
    app.parameterForm.controls['amount'].setValue('12.5');
    app.choose({ ...balances, scheduled: false, cronSchedule: null }, 'preview');
    fixture.detectChanges();

    expect(app.busy()).toBe(true);
    expect(fixture.nativeElement.querySelector('[role="dialog"]')).toBeNull();
    const request = http.expectOne('/api/queries/101/preview');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ parameters: {} });
    request.flush({ columns: ['balance'], rows: [[42]], truncated: false });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(app.selected()).toBeNull();
    expect(app.busy()).toBe(false);
    expect(fixture.nativeElement.querySelector('.parameter-panel[role="dialog"]')).toBeNull();
    expect(app.result()?.rows).toEqual([[42]]);
    expect(app.resultTitle()).toBe(balances.title);
  });

  it.each([
    { kind: 'parameterized', card: query },
    { kind: 'scheduled', card: balances },
    { kind: 'parameterless', card: { ...balances, scheduled: false, cronSchedule: null } }
  ])('announces the preview overlay beside the active $kind query button', async ({ card }) => {
    showCatalog();
    expect(fixture.nativeElement.querySelector('.preview-location')).toBeNull();
    app.choose(card, 'preview');
    if (card.parameters.length > 0) {
      app.parameterForm.controls['amount'].setValue('12.5');
      void app.run();
    }
    fixture.detectChanges();

    const activeCard = Array.from(fixture.nativeElement.querySelectorAll('.query-card') as NodeListOf<HTMLElement>)
      .find(element => element.querySelector('h3')?.textContent?.trim() === card.title)!;
    const previewButton = activeCard.querySelector('.preview-action button');
    const progress: HTMLElement = activeCard.querySelector('.preview-location')!;
    expect(progress.textContent)
      .toContain('Running preview… Results will open in a preview overlay.');
    expect(progress.getAttribute('role')).toBe('status');
    expect(progress.previousElementSibling).toBe(previewButton);
    expect(progress.querySelector('a')).toBeNull();
    expect(fixture.nativeElement.querySelectorAll('.preview-location')).toHaveLength(1);
    expect(fixture.nativeElement.querySelector('main > p[role="status"]')).toBeNull();
    expect(app.runningQuery()).toEqual({ id: card.id, action: 'preview' });
    http.expectOne(`/api/queries/${card.id}/preview`).flush({ columns: ['amount'], rows: [[12.5]], truncated: false });
    await fixture.whenStable();
    fixture.detectChanges();

    const notice: HTMLElement = fixture.nativeElement.querySelector('.preview-location');
    expect(notice.getAttribute('role')).toBe('status');
    expect(notice.textContent).toContain('Preview ready in the overlay.');
    expect(notice.querySelector('a')).toBeNull();
    const previewDialog: HTMLElement = fixture.nativeElement.querySelector('#query-preview.results[role="dialog"]');
    expect(previewDialog.getAttribute('aria-modal')).toBe('true');
    expect(previewDialog.getAttribute('aria-labelledby')).toBe('preview-label preview-title');
    expect(app.resultQueryId()).toBe(card.id);
    expect(activeCard.querySelector('.preview-location')).toBe(notice);
    expect(notice.previousElementSibling).toBe(previewButton);
    expect(fixture.nativeElement.querySelectorAll('.preview-location')).toHaveLength(1);
    expect(fixture.nativeElement.querySelector('main > .preview-location')).toBeNull();
    expect(fixture.nativeElement.querySelector('.query-running')).toBeNull();
    expect(app.runningQuery()).toBeNull();

    app.choose(query, 'csv');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.preview-location')).toBeNull();
  });

  it('moves the preview notice to the latest query even when titles match', async () => {
    showCatalog();
    const duplicateTitle = { ...clients, title: balances.title };
    app.groups.set([{ id: 1, title: 'Accounting', queries: [balances, duplicateTitle] }]);
    fixture.detectChanges();
    const cards: NodeListOf<HTMLElement> = fixture.nativeElement.querySelectorAll('.query-card');

    for (const [index, card] of [balances, duplicateTitle].entries()) {
      cards[index].querySelector<HTMLButtonElement>('.preview-action button')!.click();
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelectorAll('.preview-location')).toHaveLength(1);
      expect(cards[index].querySelector('.preview-location')?.textContent).toContain('Running preview');
      expect(cards[1 - index].querySelector('.preview-location')).toBeNull();

      http.expectOne(`/api/queries/${card.id}/preview`).flush({ columns: ['amount'], rows: [[12.5]], truncated: false });
      await fixture.whenStable();
      fixture.detectChanges();
      expect(app.resultQueryId()).toBe(card.id);
      expect(cards[index].querySelector('.preview-location')?.textContent).toContain('Preview ready in the overlay.');
      expect(cards[1 - index].querySelector('.preview-location')).toBeNull();
    }
  });

  describe('minimum running message duration', () => {
    beforeEach(() => {
      vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
      vi.stubGlobal('URL', class extends URL {
        static override createObjectURL = vi.fn(() => 'blob:test-download');
        static override revokeObjectURL = vi.fn();
      });
      vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
    });

    afterEach(() => {
      vi.clearAllTimers();
      vi.useRealTimers();
      vi.restoreAllMocks();
      vi.unstubAllGlobals();
    });

    for (const outcome of ['success', 'failure'] as const) {
      it.each(['preview', 'csv', 'xlsx', 'email'] as const)(`keeps fast %s ${outcome} progress visible for its minimum duration`, async action => {
        showCatalog();
        app.selected.set({ query: balances, action });
        const running = app.run();
        fixture.detectChanges();
        const request = http.expectOne(`/api/queries/${balances.id}/${action}`);
        expect(fixture.nativeElement.querySelector('.query-running')).not.toBeNull();

        await vi.advanceTimersByTimeAsync(250);
        if (outcome === 'failure') {
          request.error(new ProgressEvent('error'));
        } else if (action === 'preview') {
          request.flush({ columns: ['amount'], rows: [[42]], truncated: false });
        } else if (action === 'email') {
          request.flush({ message: 'Email queued', truncated: false });
        } else {
          request.flush(new Blob(['amount\n42']));
        }

        const minimumDuration = action === 'preview' ? 500 : 1000;
        await vi.advanceTimersByTimeAsync(minimumDuration - 251);
        fixture.detectChanges();
        expect(app.runningQuery()).toEqual({ id: balances.id, action });
        expect(app.busy()).toBe(true);
        expect(app.selected()?.action).toBe(action);
        expect(app.result()).toBeNull();
        expect(app.message()).toBe('');
        expect(app.error()).toBe('');
        expect(fixture.nativeElement.querySelector('.query-running')).not.toBeNull();
        const buttons = Array.from(fixture.nativeElement.querySelectorAll('.actions button') as NodeListOf<HTMLButtonElement>);
        expect(buttons.every(button => button.disabled)).toBe(true);
        if (action === 'csv' || action === 'xlsx') expect(URL.createObjectURL).not.toHaveBeenCalled();

        await vi.advanceTimersByTimeAsync(1);
        await running;
        fixture.detectChanges();
        expect(app.runningQuery()).toBeNull();
        expect(app.busy()).toBe(false);
        expect(fixture.nativeElement.querySelector('.query-running')).toBeNull();
        expect(buttons.every(button => !button.disabled)).toBe(true);
        if (outcome === 'failure') {
          expect(app.error()).toContain('Unable to complete the request');
        } else if (action === 'preview') {
          expect(app.result()?.rows).toEqual([[42]]);
          expect(fixture.nativeElement.querySelector('.preview-location')?.textContent).toContain('Preview ready in the overlay.');
        } else if (action === 'email') {
          expect(app.message()).toBe('Email queued');
        } else {
          expect(URL.createObjectURL).toHaveBeenCalledOnce();
          expect(app.message()).toBe('Download ready.');
        }
      });
    }

    it.each(['success', 'failure'] as const)('adds no delay after a slow preview %s', async outcome => {
      showCatalog();
      app.selected.set({ query: balances, action: 'preview' });
      const running = app.run();
      const request = http.expectOne(`/api/queries/${balances.id}/preview`);

      await vi.advanceTimersByTimeAsync(1500);
      fixture.detectChanges();
      expect(app.busy()).toBe(true);
      expect(fixture.nativeElement.querySelector('.query-running')).not.toBeNull();

      if (outcome === 'success') {
        request.flush({ columns: ['amount'], rows: [[42]], truncated: false });
      } else {
        request.error(new ProgressEvent('error'));
      }
      // No further clock advancement should be needed after the response.
      await running;
      fixture.detectChanges();
      expect(app.runningQuery()).toBeNull();
      expect(app.busy()).toBe(false);
      expect(fixture.nativeElement.querySelector('.query-running')).toBeNull();
    });
  });

  it.each([
    { action: 'preview', text: 'Running preview' },
    { action: 'csv', text: 'Running query… Preparing CSV download.' },
    { action: 'xlsx', text: 'Running query… Preparing XLSX download.' },
    { action: 'email', text: 'Running query… Preparing email.' }
  ] as const)('shows progress only beside the executing $action button and clears it on failure', async ({ action, text }) => {
    showCatalog();
    const run = vi.spyOn(app, 'run');
    const activeCard: HTMLElement = fixture.nativeElement.querySelectorAll('.query-card')[1];
    const button = activeCard.querySelector(`.action-icon--${action}`)!.closest('button')!;
    button.click();
    fixture.detectChanges();

    const progress: HTMLElement = activeCard.querySelector('.query-running')!;
    expect(progress.getAttribute('role')).toBe('status');
    expect(progress.textContent).toContain(text);
    expect(progress.previousElementSibling).toBe(button);
    expect(fixture.nativeElement.querySelectorAll('.query-running')).toHaveLength(1);
    expect(fixture.nativeElement.querySelector('main > p[role="status"]')).toBeNull();
    expect(app.runningQuery()).toEqual({ id: balances.id, action });
    const controls = Array.from(fixture.nativeElement.querySelectorAll('.actions button') as NodeListOf<HTMLButtonElement>);
    for (const control of controls) {
      expect(control.disabled).toBe(true);
    }

    http.expectOne(`/api/queries/${balances.id}/${action}`).error(new ProgressEvent('error'));
    await run.mock.results[0].value;
    run.mockRestore();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(app.runningQuery()).toBeNull();
    expect(fixture.nativeElement.querySelector('.query-running')).toBeNull();
    expect(button.disabled).toBe(false);

    const refreshing = app.refresh();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.query-running')).toBeNull();
    expect(fixture.nativeElement.querySelector('main > p[role="status"]').textContent).toBe('Working…');
    http.expectOne('/api/queries').flush(app.groups());
    await refreshing;
  });

  it.each(['preview', 'csv', 'xlsx'] as const)('shows %s progress inside the parameter dialog only during execution', async action => {
    showCatalog();
    app.choose(query, action);
    fixture.detectChanges();
    expect(app.runningQuery()).toBeNull();
    expect(fixture.nativeElement.querySelector('.query-running')).toBeNull();
    expect(fixture.nativeElement.querySelector('.parameter-running')).toBeNull();

    await app.run();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.parameter-running')).toBeNull();
    http.expectNone(`/api/queries/${query.id}/${action}`);

    app.parameterForm.controls['amount'].setValue('12.5');
    const running = app.run();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="dialog"] .parameter-running[role="status"]').textContent)
      .toBe('Running query… Please wait.');
    expect(fixture.nativeElement.querySelectorAll('.query-running')).toHaveLength(1);
    expect(fixture.nativeElement.querySelector('[role="dialog"] button[type="submit"]').disabled).toBe(true);

    http.expectOne(`/api/queries/${query.id}/${action}`).error(new ProgressEvent('error'));
    await running;
    fixture.detectChanges();
    expect(app.runningQuery()).toBeNull();
    expect(fixture.nativeElement.querySelector('.parameter-running')).toBeNull();
    expect(fixture.nativeElement.querySelector('.query-running')).toBeNull();
    expect(fixture.nativeElement.querySelector('[role="dialog"]')).not.toBeNull();
  });

  it.each(['preview', 'csv', 'xlsx'] as const)('keeps the dialog hidden when parameterless %s fails', async action => {
    showCatalog();
    const run = vi.spyOn(app, 'run');
    app.choose({ ...balances, scheduled: false, cronSchedule: null }, action);
    fixture.detectChanges();

    expect(app.busy()).toBe(true);
    expect(fixture.nativeElement.querySelector('[role="dialog"]')).toBeNull();
    const request = http.expectOne(`/api/queries/101/${action}`);
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ parameters: {} });
    request.error(new ProgressEvent('error'));
    await run.mock.results[0].value;
    run.mockRestore();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(app.busy()).toBe(false);
    expect(fixture.nativeElement.querySelector('[role="dialog"]')).toBeNull();
    expect(fixture.nativeElement.querySelector('main [role="alert"]').textContent).toContain('Unable to complete the request');
    expect(fixture.nativeElement.querySelector('.preview-location')).toBeNull();
  });

  it('still prompts when a query has only optional parameters', () => {
    showCatalog();
    app.choose({ ...query, parameters: [{ ...query.parameters[0], required: false }] }, 'preview');
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[role="dialog"]')).not.toBeNull();
    expect(app.parameterForm.valid).toBe(true);
    expect(app.busy()).toBe(false);
    http.expectNone('/api/queries/102/preview');
  });

  it('cancels a parameterized interactive query without executing it', () => {
    showCatalog();
    app.choose(query, 'preview');
    fixture.detectChanges();

    const cancel: HTMLButtonElement = fixture.nativeElement.querySelector('[role="dialog"] .dialog-actions button');
    cancel.click();
    fixture.detectChanges();

    expect(app.selected()).toBeNull();
    expect(fixture.nativeElement.querySelector('[role="dialog"]')).toBeNull();
    http.expectNone('/api/queries/102/preview');
  });

  it('submits all new parameter types through the existing execution request', async () => {
    const values = [
      ['DATE_RANGE', '2026-01-01/2026-12-31'], ['DATE_TIME_RANGE', '2026-01-01T08:30/2026-01-02T09:00'],
      ['YEAR', '2026'], ['YEAR_MONTH', '2026-12'], ['YEAR_RANGE', '2025/2026'],
      ['YEAR_MONTH_RANGE', '2026-01/2026-12'], ['SET_OF_WEEKDAYS', '1,3,7'], ['TIME', '08:30'], ['TIME_RANGE', '08:30/17:00'],
      ['STRING_SELECT_MANY', 'Open,Pending'], ['NUMERIC_SELECT_MANY', '2.5,10']
    ] as const;
    showCatalog();
    app.choose({ ...query, parameters: values.map(([type], index) => ({ ...query.parameters[0],
      id: index + 1, name: `filter${index}`, type,
      maxLength: ['DATE_RANGE', 'DATE_TIME_RANGE', 'TIME', 'TIME_RANGE'].includes(type) ? 1 : null,
      minimum: null, maximum: null,
      optionValues: type === 'STRING_SELECT_MANY' ? 'Open,Pending' : type === 'NUMERIC_SELECT_MANY' ? '1,2.5,10' : null })) }, 'preview');
    const formValues = Object.fromEntries(values.map(([, value], index) => [`filter${index}`, value]));
    app.parameterForm.setValue(formValues);
    const parameters = {
      filter0: values[0][1], filter1: values[1][1], filter2: values[2][1],
      filter3_year: '2026', filter3_month: '12', filter4: values[4][1],
      filter5_from_year: '2026', filter5_from_month: '01', filter5_to_year: '2026', filter5_to_month: '12',
      filter6: values[6][1], filter7: values[7][1], filter8: values[8][1], filter9: values[9][1], filter10: values[10][1]
    };
    const run = app.run();
    const request = http.expectOne('/api/queries/102/preview');
    expect(request.request.body).toEqual({ parameters });
    request.flush({ columns: ['value'], rows: [[1]], truncated: false });
    await run;
    expect(app.result()?.rows).toEqual([[1]]);
    expect(app.selected()?.query.id).toBe(query.id);
  });

  it('closes the parameter dialog with its close button or an outside click only', () => {
    showCatalog();
    app.choose(query, 'preview');
    fixture.detectChanges();

    const backdrop: HTMLElement = fixture.nativeElement.querySelector('.modal-backdrop');
    const panel: HTMLElement = fixture.nativeElement.querySelector('.query-parameter-panel');
    const close: HTMLButtonElement = panel.querySelector('[aria-label="Close parameters"]')!;
    expect(close.querySelector('svg')?.getAttribute('aria-hidden')).toBe('true');

    panel.click();
    fixture.detectChanges();
    expect(app.selected()).not.toBeNull();

    close.click();
    fixture.detectChanges();
    expect(app.selected()).toBeNull();

    app.choose(query, 'preview');
    fixture.detectChanges();
    (fixture.nativeElement.querySelector('.modal-backdrop') as HTMLElement).click();
    fixture.detectChanges();
    expect(app.selected()).toBeNull();
  });

  it('submits parameters as data and displays the returned preview', async () => {
    app.choose(query, 'preview');
    app.parameterForm.controls['amount'].setValue('12.5');
    const run = app.run();
    const request = http.expectOne('/api/queries/102/preview');
    expect(request.request.body).toEqual({ parameters: { amount: '12.5' } });
    request.flush({ columns: ['amount'], rows: [[12.5]], truncated: false });
    await run;
    expect(app.result()?.rows).toEqual([[12.5]]);
    expect(app.selected()?.query.id).toBe(query.id);
  });

  it('returns from a parameterized preview to the parameter modal with values preserved', async () => {
    showCatalog();
    app.choose(query, 'preview');
    app.parameterForm.controls['amount'].setValue('12.5');
    const run = app.run();
    http.expectOne('/api/queries/102/preview').flush({ columns: ['amount'], rows: [[12.5]], truncated: false });
    await run;
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('.parameter-panel[role="dialog"]')).toBeNull();
    const back: HTMLButtonElement = fixture.nativeElement.querySelector('#query-preview .preview-back-button');
    expect(back.getAttribute('aria-label')).toBe('Back to parameters');
    expect(back.querySelector('svg')?.getAttribute('aria-hidden')).toBe('true');
    back.click();
    fixture.detectChanges();

    expect(app.result()).toBeNull();
    expect(app.selected()?.query.id).toBe(query.id);
    expect(fixture.nativeElement.querySelector('.parameter-panel[role="dialog"]')).not.toBeNull();
    expect(app.parameterForm.controls['amount'].value).toBe('12.5');
    expect(document.activeElement).toBe(fixture.nativeElement.querySelector('.parameter-panel'));
  });

  it('restores date-time hour and minute selections when returning from preview results', async () => {
    showCatalog();
    const dateTimeQuery: QueryCard = { ...query, parameters: [
      { ...query.parameters[0], id: 1, name: 'at', label: 'At', type: 'DATETIME', maxLength: null },
      { ...query.parameters[0], id: 2, name: 'window', label: 'Window', type: 'DATE_TIME_RANGE', maxLength: null }
    ] };
    app.choose(dateTimeQuery, 'preview');
    app.parameterForm.setValue({ at: '2026-03-14T23:45', window: '2026-03-14T08:30/2026-03-15T17:05' });
    const running = app.run();
    http.expectOne('/api/queries/102/preview').flush({ columns: ['value'], rows: [[1]], truncated: false });
    await running;
    fixture.detectChanges();

    (fixture.nativeElement.querySelector('.preview-back-button') as HTMLButtonElement).click();
    fixture.detectChanges();

    expect((fixture.nativeElement.querySelector('#param-at-hour') as HTMLSelectElement).value).toBe('23');
    expect((fixture.nativeElement.querySelector('#param-at-minute') as HTMLSelectElement).value).toBe('45');
    expect((fixture.nativeElement.querySelector('#param-window-from-hour') as HTMLSelectElement).value).toBe('08');
    expect((fixture.nativeElement.querySelector('#param-window-from-minute') as HTMLSelectElement).value).toBe('30');
    expect((fixture.nativeElement.querySelector('#param-window-to-hour') as HTMLSelectElement).value).toBe('17');
    expect((fixture.nativeElement.querySelector('#param-window-to-minute') as HTMLSelectElement).value).toBe('05');
  });

  it('renders a separately labeled preview overlay and closes it without changing the catalog', () => {
    showCatalog();
    app.resultTitle.set(query.title);
    app.resultQueryId.set(query.id);
    app.result.set({ columns: ['amount'], rows: [[12.5], [null]], truncated: false });
    fixture.detectChanges();

    const panel: HTMLElement = fixture.nativeElement.querySelector('section.results');
    expect(panel.getAttribute('role')).toBe('dialog');
    expect(panel.getAttribute('aria-modal')).toBe('true');
    expect(panel.getAttribute('aria-labelledby')).toBe('preview-label preview-title');
    expect(panel.querySelector('.results-heading #preview-label')?.textContent).toBe('Query preview');
    expect(panel.querySelector('.results-heading h2')?.textContent).toBe(query.title);
    expect(panel.querySelector('.results-heading .count')?.textContent?.trim()).toBe('2 rows');
    expect(panel.querySelector('.results-body th')?.textContent?.trim()).toBe('amount');
    const cells = Array.from(panel.querySelectorAll('.results-body td'));
    expect(cells.map(cell => cell.textContent?.trim())).toEqual(['12.5', '—']);

    const close = panel.querySelector<HTMLButtonElement>('.results-heading button:last-child');
    expect(close?.getAttribute('aria-label')).toBe('Close preview');
    expect(close?.querySelector('svg')?.getAttribute('aria-hidden')).toBe('true');
    expect(fixture.nativeElement.querySelector('.preview-location')).not.toBeNull();
    close?.click();
    fixture.detectChanges();
    expect(app.result()).toBeNull();
    expect(fixture.nativeElement.querySelector('.results')).toBeNull();
    expect(fixture.nativeElement.querySelector('.preview-location')).toBeNull();
    expect(fixture.nativeElement.querySelectorAll('.query-card')).toHaveLength(3);
  });

  it('copies preview headers and rows as quoted tab-separated text with accessible feedback', async () => {
    showCatalog();
    app.resultTitle.set(query.title);
    app.resultQueryId.set(query.id);
    app.result.set({ columns: ['amount', 'note\tlabel'], rows: [[12.5, 'first\tline'], [null, 'said "yes"\nnext']], truncated: false });
    fixture.detectChanges();
    const previousClipboard = Object.getOwnPropertyDescriptor(navigator, 'clipboard');
    const previousClipboardItem = Object.getOwnPropertyDescriptor(globalThis, 'ClipboardItem');
    class TestClipboardItem {
      constructor(readonly representations: Record<string, Blob>) {}
    }
    const write = vi.fn().mockResolvedValue(undefined);
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(globalThis, 'ClipboardItem', { configurable: true, value: TestClipboardItem });
    Object.defineProperty(navigator, 'clipboard', { configurable: true, value: { write, writeText } });

    try {
      const copyButton: HTMLButtonElement = fixture.nativeElement.querySelector('.copy-preview-button');
      expect(copyButton.getAttribute('aria-label')).toBe('Copy preview data');
      expect(copyButton.querySelector('svg[aria-hidden="true"]')).not.toBeNull();
      expect(copyButton.textContent?.trim()).toBe('');
      await app.copyPreview();
      fixture.detectChanges();
      const tsv = 'amount\t"note\tlabel"\r\n12.5\t"first\tline"\r\n—\t"said ""yes""\nnext"';
      expect(writeText).not.toHaveBeenCalled();
      expect(write).toHaveBeenCalledOnce();
      const item = write.mock.calls[0][0][0] as TestClipboardItem;
      expect(Object.keys(item.representations)).toEqual(['text/plain', 'text/html']);
      const readBlob = (blob: Blob): Promise<string> => new Promise((resolve, reject) => {
        const reader = new FileReader();
        reader.onload = () => resolve(String(reader.result));
        reader.onerror = () => reject(reader.error);
        reader.readAsText(blob);
      });
      expect(await readBlob(item.representations['text/plain'])).toBe(tsv);
      expect(await readBlob(item.representations['text/html'])).toBe('<table><thead><tr><th scope="col">amount</th><th scope="col">note\tlabel</th></tr></thead><tbody><tr><td>12.5</td><td>first\tline</td></tr><tr><td>—</td><td>said &quot;yes&quot;\nnext</td></tr></tbody></table>');
      expect(fixture.nativeElement.querySelector('.results-body [role="status"]')?.textContent)
        .toContain('Preview data copied to the clipboard in tabular and HTML formats.');

      write.mockRejectedValueOnce(new Error('Rich clipboard unavailable'));
      await app.copyPreview();
      fixture.detectChanges();
      expect(writeText).toHaveBeenCalledWith(tsv);
      expect(fixture.nativeElement.querySelector('.results-body [role="status"]')?.textContent)
        .toContain('copied as tab-separated text');

      write.mockRejectedValueOnce(new Error('Permission denied'));
      writeText.mockRejectedValueOnce(new Error('Permission denied'));
      await app.copyPreview();
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('.results-body [role="status"]')?.textContent)
        .toContain('Unable to copy preview data');
    } finally {
      if (previousClipboard) Object.defineProperty(navigator, 'clipboard', previousClipboard);
      else Reflect.deleteProperty(navigator, 'clipboard');
      if (previousClipboardItem) Object.defineProperty(globalThis, 'ClipboardItem', previousClipboardItem);
      else Reflect.deleteProperty(globalThis, 'ClipboardItem');
    }
  });

  it('closes the preview overlay with Escape and by clicking its backdrop', () => {
    showCatalog();
    app.result.set({ columns: ['amount'], rows: [[12.5]], truncated: false });
    fixture.detectChanges();

    let panel: HTMLElement = fixture.nativeElement.querySelector('.results');
    panel.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.results')).toBeNull();

    app.result.set({ columns: ['amount'], rows: [[12.5]], truncated: false });
    fixture.detectChanges();
    fixture.nativeElement.querySelector('.preview-backdrop').click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.results')).toBeNull();
  });

  it('preserves preview warnings, empty results, and singular row counts', () => {
    showCatalog();
    app.resultTitle.set(query.title);
    app.resultQueryId.set(query.id);
    app.result.set({ columns: ['amount'], rows: [], truncated: true });
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('.results-heading .count').textContent.trim()).toBe('0 rows');
    expect(fixture.nativeElement.querySelector('.results-body .warning').textContent).toContain('Preview limit reached');
    expect(fixture.nativeElement.querySelector('.results-body .empty').textContent).toContain('The query returned no rows');
    expect(fixture.nativeElement.querySelector('.preview-location').textContent).toContain('Preview ready in the overlay.');

    app.result.set({ columns: ['amount'], rows: [[12.5]], truncated: false });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.results-heading .count').textContent.trim()).toBe('1 row');
    expect(fixture.nativeElement.querySelector('.results-body .warning')).toBeNull();
    expect(fixture.nativeElement.querySelector('.results-body .empty')).toBeNull();
  });

  it('keeps the parameter form open on authoritative server validation failures', async () => {
    app.choose(query, 'preview');
    app.parameterForm.controls['amount'].setValue('10');
    const run = app.run();
    http.expectOne('/api/queries/102/preview').flush({ message: 'Invalid parameters', errors: { amount: 'Rule failed' } },
      { status: 400, statusText: 'Bad Request' });
    await run;
    expect(app.parameterError('amount')).toBe('Rule failed');
    expect(app.selected()).not.toBeNull();
    expect(app.busy()).toBe(false);
  });

  it.each(['preview', 'csv', 'xlsx'] as const)('allows %s regardless of legacy action flags', action => {
    app.choose({ ...query, actions: { preview: false, csv: false, xlsx: false, email: false } }, action);
    expect(app.selected()?.action).toBe(action);
    expect(app.selected()?.query.id).toBe(query.id);
    http.expectNone(request => request.method === 'POST');
  });

  it('immediately queues scheduled email even when the legacy email flag is false', async () => {
    showCatalog();
    app.choose(balances, 'email');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.query-running').textContent).toContain('Preparing email.');
    const request = http.expectOne('/api/queries/101/email');
    expect(request.request.body).toEqual({ parameters: {} });
    request.flush({ message: 'Email queued', truncated: false });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(app.message()).toBe('Email queued');
    expect(app.selected()).toBeNull();
    expect(app.runningQuery()).toBeNull();
    expect(fixture.nativeElement.querySelector('.query-running')).toBeNull();
  });

  it('does not render or dispatch email for a non-scheduled query even with a legacy email flag', () => {
    const interactive = { ...query, actions: { preview: true, csv: true, xlsx: true, email: true } };
    app.user.set({ username: 'alice' });
    app.groups.set([{ id: 1, title: 'Accounting', queries: [interactive] }]);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.actions').textContent).not.toContain('Send email');
    app.choose(interactive, 'email');
    expect(app.selected()).toBeNull();
    http.expectNone('/api/queries/102/email');
  });
});