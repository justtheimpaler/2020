import { Component, ElementRef, OnInit, PendingTasks, afterRenderEffect, computed, inject, signal, viewChild } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { firstValueFrom } from 'rxjs';
import { Admin } from './admin';
import { Users } from './users';
import { Databases } from './databases';
import { JdbcDrivers } from './jdbc-drivers';
import { Teams } from './teams';
import { TeamSummary } from './team-summary';
import { RoleGrants } from './role-grants';
import { MaintainedTeam, TeamContext } from './team-context';
import { QuerySchedule, cronDescription, scheduleDescription } from './schedule';
import { ParameterInput } from './parameter-input';
import { ParameterType, parameterInputType, parameterValueValidator, supportsMaxLength } from './parameters';

export type Action = 'preview' | 'csv' | 'xlsx' | 'email';
export interface Parameter {
  id: number;
  name: string;
  label: string;
  type: ParameterType;
  required: boolean;
  pattern: string | null;
  maxLength: number | null;
  minimum: number | null;
  maximum: number | null;
  optionValues?: string | null;
}
export interface QueryCard {
  id: number;
  title: string;
  queryColor?: string;
  description: string;
  actions: Record<Action, boolean>;
  scheduled: boolean;
  cronSchedule: string | null;
  schedule?: QuerySchedule | null;
  parameters: Parameter[];
}
export interface DatabaseGroup {
  id: number;
  title: string;
  queries: QueryCard[];
  foregroundColor?: string | null;
  backgroundColor?: string | null;
  accentColor?: string | null;
}
export interface QueryResult { columns: string[]; rows: unknown[][]; truncated: boolean }
interface User { username: string; admin?: boolean; maintainer?: boolean }

@Component({
  selector: 'app-root',
  imports: [ReactiveFormsModule, Admin, Users, Databases, JdbcDrivers, Teams, TeamSummary, RoleGrants, ParameterInput],
  templateUrl: './app.html'
})
export class App implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly pendingTasks = inject(PendingTasks);
  private readonly teamContext = inject(TeamContext);
  readonly version = signal('');
  readonly scheduleDescription = scheduleDescription;
  readonly cronDescription = cronDescription;
  readonly appBadge = signal('');
  readonly user = signal<User | null>(null);
  readonly canManage = computed(() => !!(this.user()?.admin || this.user()?.maintainer));
  readonly maintainedTeams = signal<MaintainedTeam[]>([]);
  readonly activeTeam = this.teamContext.activeTeam;
  readonly scopedMaintainer = computed(() => !!this.user()?.maintainer && !this.user()?.admin);
  readonly needsTeamSelection = computed(() => this.scopedMaintainer() && !this.activeTeam());
  readonly screen = signal<'library' | 'access' | 'create' | 'users' | 'databases' | 'jdbc-drivers' | 'teams' | 'team-summary'>('library');
  private readonly usernameInput = viewChild<ElementRef<HTMLInputElement>>('usernameInput');
  private readonly parameterPanel = viewChild<ElementRef<HTMLElement>>('parameterPanel');
  private readonly previewPanel = viewChild<ElementRef<HTMLElement>>('previewPanel');
  private readonly userManualPanel = viewChild<ElementRef<HTMLElement>>('userManualPanel');
  private readonly userManualButton = viewChild<ElementRef<HTMLButtonElement>>('userManualButton');
  private previewTrigger: HTMLElement | null = null;
  readonly groups = signal<DatabaseGroup[]>([]);
  readonly searchTerm = signal('');
  readonly filteredGroups = computed(() => {
    const term = this.searchTerm().trim().toLowerCase();
    if (!term) return this.groups();
    return this.groups()
      .map(group => ({
        ...group,
        queries: group.queries.filter(query =>
          query.title.toLowerCase().includes(term) || query.description.toLowerCase().includes(term))
      }))
      .filter(group => group.queries.length > 0);
  });
  readonly busy = signal(false);
  readonly initializing = signal(true);
  readonly userManualOpen = signal(false);
  readonly userManualLoading = signal(false);
  readonly userManualError = signal('');
  readonly userManualHtml = signal('');
  private readonly userManualLoaded = signal(false);
  private userManualLoad: Promise<void> | null = null;
  readonly error = signal('');
  readonly message = signal('');
  readonly fieldErrors = signal<Record<string, string>>({});
  readonly selected = signal<{ query: QueryCard; action: Action } | null>(null);
  readonly runningQuery = signal<{ id: number; action: Action } | null>(null);
  readonly result = signal<QueryResult | null>(null);
  readonly resultTitle = signal('');
  readonly resultQueryId = signal<number | null>(null);
  readonly previewSearchTerm = signal('');
  readonly previewSort = signal<{ column: number; direction: 'asc' | 'desc' } | null>(null);
  readonly previewRows = computed(() => {
    const preview = this.result();
    if (!preview) return [];
    const term = this.previewSearchTerm().trim().toLocaleLowerCase();
    const rows = preview.rows.filter(row => !term || row.some(value => this.cellText(value).toLocaleLowerCase().includes(term)));
    const sort = this.previewSort();
    if (!sort) return rows;
    const collator = new Intl.Collator(undefined, { numeric: true, sensitivity: 'base' });
    return [...rows].sort((left, right) => {
      const a = left[sort.column];
      const b = right[sort.column];
      if (a === null || a === undefined) return b === null || b === undefined ? 0 : 1;
      if (b === null || b === undefined) return -1;
      const order = typeof a === 'number' && typeof b === 'number' ? a - b
        : collator.compare(this.cellText(a), this.cellText(b));
      return sort.direction === 'asc' ? order : -order;
    });
  });
  readonly copyStatus = signal('');
  readonly loginForm = new FormGroup({
    username: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    password: new FormControl('', { nonNullable: true, validators: [Validators.required] })
  });
  parameterForm = new FormGroup<Record<string, FormControl<string | boolean>>>({});

  constructor() {
    afterRenderEffect(() => this.usernameInput()?.nativeElement.focus());
    afterRenderEffect(() => {
      const selection = this.selected();
      if (this.result()) this.previewPanel()?.nativeElement.focus();
      else if (selection && !selection.query.scheduled && selection.query.parameters.length)
        this.parameterPanel()?.nativeElement.focus();
    });
    afterRenderEffect(() => {
      if (this.userManualOpen()) this.userManualPanel()?.nativeElement.focus();
    });
  }

  async ngOnInit(): Promise<void> {
    try {
      try {
        const config = await firstValueFrom(this.http.get<{ badge: string }>('/api/config/badge'));
        this.appBadge.set(config.badge?.trim() ?? '');
      } catch {
        // The badge is optional; do not prevent sign-in if its configuration is unavailable.
      }
      try {
        const config = await firstValueFrom(this.http.get<{ version: string }>('/api/config/version'));
        this.version.set(config.version?.trim() ?? '');
      } catch {
        // Keep the footer usable if version metadata is unavailable.
      }
      await this.csrf();
      this.user.set(await firstValueFrom(this.http.get<User>('/api/auth/me')));
      await this.prepareTeamContext();
    } catch (error) {
      if (!(error instanceof HttpErrorResponse && error.status === 401)) await this.showError(error);
    } finally {
      this.initializing.set(false);
    }
  }

  private csrf(): Promise<unknown> {
    return firstValueFrom(this.http.get('/api/auth/csrf'));
  }

  async login(): Promise<void> {
    if (this.loginForm.invalid || this.busy()) { this.loginForm.markAllAsTouched(); return; }
    this.clearMessages();
    this.busy.set(true);
    try {
      await this.csrf();
      this.user.set(await firstValueFrom(this.http.post<User>('/api/auth/login', this.loginForm.getRawValue())));
      this.loginForm.controls.password.reset();
      await this.csrf(); // Authentication rotates the CSRF token.
      await this.prepareTeamContext();
    } catch (error) {
      await this.showError(error);
    } finally {
      this.busy.set(false);
    }
  }

  async logout(): Promise<void> {
    this.busy.set(true);
    this.clearMessages();
    try {
      await firstValueFrom(this.http.post('/api/auth/logout', null));
      this.resetSession();
      await this.csrf();
    } catch (error) {
      await this.showError(error);
    } finally {
      this.busy.set(false);
    }
  }

  openUserManual(): Promise<void> {
    this.userManualOpen.set(true);
    if (this.userManualLoaded()) return Promise.resolve();
    this.userManualLoad ??= this.loadUserManual();
    return this.userManualLoad;
  }

  retryUserManual(): Promise<void> {
    this.userManualLoaded.set(false);
    return this.openUserManual();
  }

  closeUserManual(): void {
    this.userManualOpen.set(false);
    this.userManualButton()?.nativeElement.focus();
  }

  userManualKeydown(event: KeyboardEvent): void {
    if (event.key === 'Escape') {
      event.preventDefault();
      this.closeUserManual();
      return;
    }
    if (event.key !== 'Tab') return;
    const panel = this.userManualPanel()?.nativeElement;
    const focusable = panel?.querySelectorAll<HTMLElement>(
      'button:not(:disabled), a[href], input:not(:disabled), select:not(:disabled), textarea:not(:disabled), [tabindex]:not([tabindex="-1"])');
    if (!focusable?.length) { event.preventDefault(); panel?.focus(); return; }
    const first = focusable[0];
    const last = focusable[focusable.length - 1];
    if (event.shiftKey && (document.activeElement === first || document.activeElement === panel)) {
      event.preventDefault(); last.focus();
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault(); first.focus();
    }
  }

  private async loadUserManual(): Promise<void> {
    this.userManualLoading.set(true);
    this.userManualError.set('');
    try {
      const [{ marked }, markdown] = await Promise.all([
        import('marked'), firstValueFrom(this.http.get('/assets/USER_MANUAL.md', { responseType: 'text' }))
      ]);
      const html = await marked.parse(markdown);
      this.userManualHtml.set(html.replaceAll('href="INSTALLATION_MANUAL.md"', 'href="/assets/INSTALLATION_MANUAL.md"'));
      this.userManualLoaded.set(true);
    } catch {
      this.userManualError.set('Unable to load the User Manual. Check your connection and try again.');
    } finally {
      this.userManualLoading.set(false);
      this.userManualLoad = null;
    }
  }

  async loadCatalog(): Promise<void> {
    this.groups.set(await firstValueFrom(this.http.get<DatabaseGroup[]>('/api/queries')));
  }

  private async prepareTeamContext(): Promise<void> {
    this.teamContext.setActiveTeam(null);
    this.maintainedTeams.set([]);
    if (!this.scopedMaintainer()) { await this.loadCatalog(); return; }
    this.maintainedTeams.set(await firstValueFrom(this.http.get<MaintainedTeam[]>('/api/maintainer/summary/teams')));
    if (this.maintainedTeams().length === 1) await this.activateTeam(this.maintainedTeams()[0]);
    else if (!this.maintainedTeams().length) this.error.set('No enabled teams are assigned to your maintainer role. Contact an administrator.');
  }

  async chooseTeam(teamId: number): Promise<void> {
    if (this.busy() || !this.scopedMaintainer()) return;
    const team = this.maintainedTeams().find(item => item.id === teamId);
    if (team) await this.activateTeam(team);
  }

  private async activateTeam(team: MaintainedTeam): Promise<void> {
    this.busy.set(true);
    this.clearMessages();
    this.selected.set(null); this.result.set(null); this.groups.set([]);
    this.searchTerm.set(''); this.screen.set('library');
    this.teamContext.setActiveTeam(team);
    try { await this.loadCatalog(); }
    catch (error) { await this.showError(error); this.groups.set([]); }
    finally { this.busy.set(false); }
  }

  async refresh(): Promise<void> {
    this.busy.set(true);
    this.clearMessages();
    try { await this.loadCatalog(); }
    catch (error) { await this.showError(error); }
    finally { this.busy.set(false); }
  }

  async navigate(screen: 'library' | 'access' | 'create' | 'users' | 'databases' | 'jdbc-drivers' | 'teams' | 'team-summary'): Promise<void> {
    if (this.busy() || (screen !== 'library' && !this.canManage())
        || ((screen === 'jdbc-drivers' || screen === 'teams') && !this.user()?.admin)) return;
    this.selected.set(null);
    this.result.set(null);
    this.clearMessages();
    this.screen.set(screen);
    if (screen === 'library') await this.refresh();
  }

  adminSessionExpired(): void {
    this.resetSession();
    this.error.set('Your session expired. Please sign in again.');
  }

  choose(query: QueryCard, action: Action): void {
    if (this.busy() || (action === 'email' && !query.scheduled)) return;
    this.previewTrigger = action === 'preview' && document.activeElement instanceof HTMLElement
      ? document.activeElement : null;
    this.clearMessages();
    this.copyStatus.set('');
    this.result.set(null);
    const controls: Record<string, FormControl<string | boolean>> = {};
    for (const parameter of query.parameters) {
      const validators = [parameterValueValidator(parameter.type, parameter.optionValues,
        parameter.minimum, parameter.maximum)];
      if (parameter.required && parameter.type !== 'BOOLEAN') validators.push(Validators.required);
      if (supportsMaxLength(parameter.type)) validators.push(Validators.maxLength(parameter.maxLength ?? 4096));
      if (parameter.type === 'NUMERIC' || parameter.type === 'YEAR') {
        if (parameter.minimum !== null) validators.push(Validators.min(parameter.minimum));
        if (parameter.maximum !== null) validators.push(Validators.max(parameter.maximum));
      }
      // Java regex rules are checked on the server, not reinterpreted as JavaScript regex.
      controls[parameter.name] = new FormControl<string | boolean>(parameter.type === 'BOOLEAN' ? false : '', { nonNullable: true, validators });
    }
    this.parameterForm = new FormGroup(controls);
    this.selected.set({ query, action });
    if (query.scheduled || query.parameters.length === 0) void this.run();
  }

  cancel(): void { if (!this.busy()) { this.selected.set(null); this.clearMessages(); } }

  closePreview(): void {
    this.result.set(null);
    this.selected.set(null);
    this.copyStatus.set('');
    this.previewSearchTerm.set('');
    this.previewSort.set(null);
    this.previewTrigger?.focus();
    this.previewTrigger = null;
  }

  backToParameters(): void {
    const selection = this.selected();
    if (this.busy() || !selection || selection.action !== 'preview'
        || selection.query.scheduled || !selection.query.parameters.length) return;
    this.result.set(null);
    this.copyStatus.set('');
  }

  async copyPreview(): Promise<void> {
    const preview = this.result();
    if (!preview) return;
    this.copyStatus.set('');
    const visibleRows = this.previewRows();
    const rows = [preview.columns, ...visibleRows];
    const text = rows.map(row => row.map(value => this.tsvCell(value)).join('\t')).join('\r\n');
    try {
      const clipboard = navigator.clipboard;
      if (clipboard?.write && typeof ClipboardItem !== 'undefined') {
        try {
          const item = new ClipboardItem({
            'text/plain': new Blob([text], { type: 'text/plain' }),
            'text/html': new Blob([this.previewHtml(preview.columns, visibleRows)], { type: 'text/html' })
          });
          await clipboard.write([item]);
          this.copyStatus.set('Preview data copied to the clipboard in tabular and HTML formats.');
          return;
        } catch {
          if (!clipboard.writeText) throw new Error('Rich clipboard access is unavailable');
          await clipboard.writeText(text);
          this.copyStatus.set('Preview data copied as tab-separated text; rich HTML clipboard data is unavailable.');
          return;
        }
      }
      if (!clipboard?.writeText) throw new Error('Clipboard access is unavailable');
      await clipboard.writeText(text);
      this.copyStatus.set('Preview data copied as tab-separated text; rich HTML clipboard data is unavailable.');
    } catch {
      this.copyStatus.set('Unable to copy preview data. Check clipboard permissions and try again.');
    }
  }

  private previewHtml(columns: string[], visibleRows: unknown[][]): string {
    const header = columns.map(column => `<th scope="col">${this.htmlCell(column)}</th>`).join('');
    const rows = visibleRows.map(row => `<tr>${row.map(value => `<td>${this.htmlCell(value)}</td>`).join('')}</tr>`).join('');
    return `<table><thead><tr>${header}</tr></thead><tbody>${rows}</tbody></table>`;
  }

  sortPreview(column: number): void {
    const current = this.previewSort();
    this.previewSort.set({ column, direction: current?.column === column && current.direction === 'asc' ? 'desc' : 'asc' });
  }

  resetPreviewSearch(input?: HTMLInputElement): void {
    this.previewSearchTerm.set('');
    input?.focus();
  }

  private htmlCell(value: unknown): string {
    return this.cellText(value).replaceAll('&', '&amp;').replaceAll('<', '&lt;')
      .replaceAll('>', '&gt;').replaceAll('"', '&quot;').replaceAll("'", '&#39;');
  }

  private tsvCell(value: unknown): string {
    const text = this.cellText(value);
    return /[\t\r\n"]/.test(text) ? `"${text.replaceAll('"', '""')}"` : text;
  }

  private cellText(value: unknown): string { return value === null || value === undefined ? '—' : String(value); }

  previewKeydown(event: KeyboardEvent): void {
    if (event.key === 'Escape') {
      event.preventDefault();
      this.closePreview();
      return;
    }
    if (event.key !== 'Tab') return;
    const panel = this.previewPanel()?.nativeElement;
    const focusable = panel?.querySelectorAll<HTMLElement>('button:not(:disabled), a[href], input:not(:disabled), select:not(:disabled), textarea:not(:disabled), [tabindex]:not([tabindex="-1"])');
    if (!focusable?.length) { event.preventDefault(); panel?.focus(); return; }
    const first = focusable[0];
    const last = focusable[focusable.length - 1];
    if (event.shiftKey && (document.activeElement === first || document.activeElement === panel)) {
      event.preventDefault(); last.focus();
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault(); first.focus();
    }
  }

  inputType(parameter: Parameter): string {
    return parameterInputType(parameter.type);
  }

  parameterError(name: string): string {
    const serverError = this.fieldErrors()[name];
    if (serverError) return serverError;
    const control = this.parameterForm.controls[name];
    if (!control?.touched || !control.errors) return '';
    if (control.hasError('required')) return 'This parameter is required';
    if (control.hasError('min')) return `Minimum value is ${control.getError('min').min}`;
    if (control.hasError('max')) return `Maximum value is ${control.getError('max').max}`;
    if (control.hasError('parameterValue')) return control.getError('parameterValue');
    return 'Value is too long';
  }

  async run(): Promise<void> {
    const selection = this.selected();
    if (!selection || this.busy()) return;
    this.parameterForm.markAllAsTouched();
    this.clearMessages();
    if (this.parameterForm.invalid) { this.error.set('Please correct the query parameters.'); return; }
    this.busy.set(true);
    this.runningQuery.set({ id: selection.query.id, action: selection.action });
    const finishRunning = this.pendingTasks.add();
    // Run this timer alongside the request, rather than delaying query execution.
    const minimumDuration = selection.action === 'preview' ? 500 : 1000;
    const minimumRunningTime = new Promise<void>(resolve => setTimeout(resolve, minimumDuration));
    const formValues = this.parameterForm.getRawValue();
    const parameters = Object.fromEntries(selection.query.parameters.flatMap(parameter => {
      const value = String(formValues[parameter.name]);
      if (parameter.type === 'YEAR_MONTH') {
        const [year = '', month = ''] = value.split('-');
        return [[`${parameter.name}_year`, year], [`${parameter.name}_month`, month]];
      }
      if (parameter.type === 'YEAR_MONTH_RANGE') {
        const [from = '', to = ''] = value.split('/');
        const [fromYear = '', fromMonth = ''] = from.split('-');
        const [toYear = '', toMonth = ''] = to.split('-');
        return [[`${parameter.name}_from_year`, fromYear], [`${parameter.name}_from_month`, fromMonth],
          [`${parameter.name}_to_year`, toYear], [`${parameter.name}_to_month`, toMonth]];
      }
      const serializedValue = typeof formValues[parameter.name] === 'boolean'
        ? String(formValues[parameter.name]) : value;
      return [[parameter.name, serializedValue]];
    }));
    const body = { parameters };
    const url = `/api/queries/${selection.query.id}/${selection.action}`;
    try {
      if (selection.action === 'preview') {
        this.previewSearchTerm.set('');
        this.previewSort.set(null);
        this.result.set(await firstValueFrom(this.http.post<QueryResult>(url, body)).finally(() => minimumRunningTime));
        this.resultTitle.set(selection.query.title);
        this.resultQueryId.set(selection.query.id);
      } else if (selection.action === 'email') {
        const response = await firstValueFrom(this.http.post<{ message: string; truncated: boolean }>(url, body))
          .finally(() => minimumRunningTime);
        this.message.set(response.message + (response.truncated ? ' Results reached the row limit and were truncated.' : ''));
      } else {
        const response = await firstValueFrom(this.http.post(url, body, { observe: 'response', responseType: 'blob' }))
          .finally(() => minimumRunningTime);
        if (!response.body) throw new Error('The server returned an empty download.');
        const objectUrl = URL.createObjectURL(response.body);
        const link = document.createElement('a');
        link.href = objectUrl;
        link.download = `query-${selection.query.id}.${selection.action}`;
        document.body.append(link);
        link.click();
        link.remove();
        setTimeout(() => URL.revokeObjectURL(objectUrl), 1000);
        this.message.set(response.headers.get('X-Result-Truncated') === 'true'
          ? 'Downloaded. Results reached the row limit and were truncated.' : 'Download ready.');
      }
      if (selection.action !== 'preview' || selection.query.scheduled || !selection.query.parameters.length)
        this.selected.set(null);
    } catch (error) {
      await this.showError(error);
    } finally {
      this.runningQuery.set(null);
      this.busy.set(false);
      finishRunning();
    }
  }

  private clearMessages(): void {
    this.error.set(''); this.message.set(''); this.fieldErrors.set({});
  }

  private resetSession(): void {
    if (this.user() !== null) this.loginForm.controls.username.reset();
    this.user.set(null); this.groups.set([]); this.selected.set(null); this.result.set(null);
    this.maintainedTeams.set([]); this.teamContext.setActiveTeam(null);
    this.runningQuery.set(null);
    this.searchTerm.set('');
    this.screen.set('library');
  }

  private async showError(error: unknown): Promise<void> {
    if (error instanceof HttpErrorResponse) {
      let body = error.error;
      if (body instanceof Blob) {
        try { body = JSON.parse(await body.text()); } catch { body = {}; }
      }
      if (error.status === 401) {
        const loggedIn = this.user() !== null;
        this.resetSession();
        this.error.set(loggedIn ? 'Your session expired. Please sign in again.' : 'Invalid username or password.');
      } else {
        this.fieldErrors.set(body?.errors ?? {});
        this.error.set(body?.message ?? body?.detail ?? (error.status === 403
          ? 'This action is not permitted. Refresh the page and try again.' : 'Unable to complete the request. Check the backend connection.'));
      }
    } else {
      this.error.set(error instanceof Error ? error.message : 'An unexpected error occurred.');
    }
  }
}