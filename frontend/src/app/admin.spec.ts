import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { Admin, AdminCatalog, QueryDetails } from './admin';
import { parameterTypes } from './parameters';
import type { Parameter } from './app';
import { vi } from 'vitest';

describe('Administration', () => {
  let fixture: ComponentFixture<Admin>;
  let admin: Admin;
  let http: HttpTestingController;
  const palette = Array.from({ length: 40 }, (_, index) => ({
    id: 101 + index * 3, rbg: '#' + (0x100000 + index).toString(16).toUpperCase(), vividColor: index < 3
  }));
  const parameterTypeOptions = [...parameterTypes].reverse().map(type => ({ type, caption: `Caption ${type}` }));
  const catalog: AdminCatalog = {
    users: [{ id: 7, username: 'alice', enabled: true, admin: false }],
    roles: [
      { id: 9, name: 'Sales Viewer', role: 'QUERY USER', teamId: 2, teamName: 'Sales', enabled: true },
      { id: 10, name: 'Sales Manager', role: 'QUERY USER', teamId: 2, teamName: 'Sales', enabled: true },
      { id: 11, name: 'Support Viewer', role: 'QUERY USER', teamId: 3, teamName: 'Support', enabled: true }
    ],
    databases: [{ id: 2, title: 'Sales', enabled: true, teamId: 2 }],
    queries: [{ id: 204, databaseId: 2, databaseTitle: 'Sales', title: 'Sales totals', enabled: true, colorId: palette[0].id }],
    queryColors: palette,
    parameterTypes: parameterTypeOptions
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({ imports: [Admin], providers: [provideHttpClient(), provideHttpClientTesting()] });
    fixture = TestBed.createComponent(Admin);
    admin = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('mode', 'access');
    fixture.detectChanges();
    http.expectOne('/api/admin/catalog').flush(catalog);
    await fixture.whenStable();
    fixture.detectChanges();
  });

  afterEach(() => { vi.restoreAllMocks(); http.verify(); });

  it('defaults the query preview row limit to 10000', () => {
    expect(admin.form.controls.previewLimit.value).toBe(10000);
  });

  function openColorDropdown(): HTMLButtonElement {
    fixture.componentRef.setInput('mode', 'create');
    fixture.detectChanges();
    const trigger: HTMLButtonElement = fixture.nativeElement.querySelector('#query-color');
    trigger.click();
    fixture.detectChanges();
    return trigger;
  }

  function pressColorKey(key: string): KeyboardEvent {
    const event = new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true });
    fixture.nativeElement.querySelector('#query-color').dispatchEvent(event);
    fixture.detectChanges();
    return event;
  }

  it('shows every color swatch without RGB details and suggests a random vivid color', () => {
    vi.spyOn(Math, 'random').mockReturnValue(0.99);
    fixture.componentRef.setInput('mode', 'create');
    admin.catalog.update(value => ({ ...value, queryColors: palette, queries: [
      { ...catalog.queries[0], colorId: palette[0].id },
      { ...catalog.queries[0], id: 205, enabled: false, colorId: palette[1].id }
    ] }));
    admin.form.controls.databaseId.setValue(2);
    fixture.detectChanges();
    expect(admin.form.controls.colorId.value).toBe(palette[2].id);
    const trigger = openColorDropdown();
    expect(trigger.labels?.[0].textContent).toContain('Query icon color');
    expect(trigger.getAttribute('role')).toBe('combobox');
    expect(trigger.textContent).not.toContain(palette[2].rbg);
    expect(trigger.getAttribute('aria-valuetext')).toBe(palette[2].rbg);
    const options = Array.from(fixture.nativeElement.querySelectorAll('[role="option"]') as NodeListOf<HTMLElement>);
    expect(options).toHaveLength(palette.length);
    options.forEach((option, index) => {
      expect(option.textContent).not.toContain(palette[index].rbg);
      expect(option.getAttribute('aria-label')).toBe(palette[index].rbg);
      expect(option.querySelector<HTMLElement>('.query-color-swatch')?.style.getPropertyValue('--query-color')).toBe(palette[index].rbg);
    });
    expect(options[2].getAttribute('aria-selected')).toBe('true');
    expect(fixture.nativeElement.querySelector('input[type="radio"][formControlName="colorId"]')).toBeNull();
    options[0].click();
    admin.form.controls.title.setValue('A manually colored query');
    expect(admin.form.controls.colorId.value).toBe(palette[0].id);
    expect(admin.form.controls.colorId.dirty).toBe(true);
    fixture.detectChanges();
    expect(trigger.getAttribute('aria-expanded')).toBe('false');
    expect(document.activeElement).toBe(trigger);
    expect(fixture.nativeElement.querySelector('.query-color-swatch').style.getPropertyValue('--query-color')).toBe(palette[0].rbg);
    expect(fixture.nativeElement.querySelector('#query-color-hint').textContent).not.toContain(palette[0].rbg);
    expect(fixture.nativeElement.querySelector('#query-color-hint').textContent).toContain('preselected with a random vivid color');
    admin.form.controls.databaseId.setValue(3);
    expect(admin.form.controls.colorId.value).toBe(palette[0].id);
  });

  it('describes maintainer query authoring without the incorrect database assignment claim', () => {
    fixture.componentRef.setInput('mode', 'create');
    fixture.detectChanges();
    const description = fixture.nativeElement.querySelector('#create-title').nextElementSibling.textContent;
    expect(description).toContain('team maintainers can author SQL');
    expect(description).not.toContain('Maintainers can manage queries only in databases assigned by an administrator.');
  });

  it('preselects a random vivid color when opening a new query form', async () => {
    vi.spyOn(Math, 'random').mockReturnValue(0.5);
    fixture.componentRef.setInput('mode', 'create');
    const loading = admin.load();
    http.expectOne('/api/admin/catalog').flush(catalog);
    await loading;
    fixture.detectChanges();

    expect(admin.form.controls.colorId.value).toBe(palette[1].id);
    expect(palette.filter(color => color.vividColor).map(color => color.id)).toContain(admin.form.controls.colorId.value);
  });

  it('offers a random vivid color even when it is already used in the database', () => {
    vi.spyOn(Math, 'random').mockReturnValue(0.99);
    admin.catalog.update(value => ({ ...value, queryColors: palette, queries: [
      ...palette.map((color, index) => ({ ...catalog.queries[0], id: index + 1, colorId: color.id })),
      { ...catalog.queries[0], id: 100, colorId: palette[0].id }
    ] }));
    admin.form.controls.databaseId.setValue(2);
    expect(admin.form.controls.colorId.value).toBe(palette[2].id);
  });

  it('saves dropdown selections as numeric IDs and includes them in subsequent color suggestions', async () => {
    fixture.componentRef.setInput('mode', 'create');
    admin.catalog.update(value => ({ ...value, queryColors: palette }));
    admin.form.patchValue({ databaseId: 2, title: 'Color test', sql: 'select 1' });
    fixture.detectChanges();
    openColorDropdown();
    fixture.nativeElement.querySelectorAll('[role="option"]')[1].click();
    const saving = admin.createQuery();
    const request = http.expectOne('/api/admin/queries');
    expect(request.request.body.colorId).toBe(palette[1].id);
    expect(request.request.body.queryColor).toBeUndefined();
    request.flush({ id: 305 });
    await saving;
    expect(admin.catalog().queries.find(query => query.id === 305)?.colorId).toBe(palette[1].id);
    admin.form.controls.databaseId.setValue(2);
    expect(palette.slice(0, 3).map(color => color.id)).toContain(admin.form.controls.colorId.value);
  });

  it('loads and preserves a saved color while editing or changing its database', async () => {
    fixture.componentRef.setInput('mode', 'create');
    const loading = admin.selectQuery(204);
    http.expectOne('/api/admin/queries/204').flush({ id: 204, enabled: true, assignedRoles: 0,
      definition: { databaseId: 2, title: 'Saved color', sql: 'select 1', scheduled: false,
        colorId: palette[1].id, parameters: [] } });
    await loading;
    expect(admin.form.controls.colorId.value).toBe(palette[1].id);
    fixture.detectChanges();
    const trigger: HTMLButtonElement = fixture.nativeElement.querySelector('#query-color');
    expect(trigger.textContent).not.toContain(palette[1].rbg);
    expect(trigger.getAttribute('aria-valuetext')).toBe(palette[1].rbg);
    expect(trigger.querySelector<HTMLElement>('.query-color-swatch')?.style.getPropertyValue('--query-color')).toBe(palette[1].rbg);
    admin.form.controls.databaseId.setValue(3);
    expect(admin.form.controls.colorId.value).toBe(palette[1].id);
    const saving = admin.createQuery();
    const request = http.expectOne('/api/admin/queries/204');
    expect(request.request.body.colorId).toBe(palette[1].id);
    request.flush(null);
    await saving;
  });

  it('does not invent a color when the palette is empty', async () => {
    fixture.componentRef.setInput('mode', 'create');
    admin.catalog.update(value => ({ ...value, queryColors: [] }));
    admin.form.patchValue({ databaseId: 2, title: 'No colors', sql: 'select 1' });
    expect(admin.form.controls.colorId.value).toBeNull();
    await admin.createQuery();
    http.expectNone('/api/admin/queries');
    fixture.detectChanges();
    const trigger: HTMLButtonElement = fixture.nativeElement.querySelector('#query-color');
    expect(trigger.disabled).toBe(true);
    trigger.click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="listbox"]')).toBeNull();
    expect(fixture.nativeElement.querySelector('#query-color-error').textContent).toContain('No query colors');
    expect(fixture.nativeElement.querySelector('.query-color-swatch')).toBeNull();
  });

  it('supports keyboard navigation and selection without submitting the form', () => {
    fixture.componentRef.setInput('mode', 'create');
    fixture.detectChanges();
    const trigger: HTMLButtonElement = fixture.nativeElement.querySelector('#query-color');
    trigger.focus();
    expect(pressColorKey('ArrowDown').defaultPrevented).toBe(true);
    expect(trigger.getAttribute('aria-expanded')).toBe('true');
    pressColorKey('Home');
    pressColorKey('ArrowDown');
    expect(trigger.getAttribute('aria-activedescendant')).toBe(`query-color-option-${palette[10].id}`);
    pressColorKey('End');
    pressColorKey('ArrowUp');
    expect(trigger.getAttribute('aria-activedescendant')).toBe(`query-color-option-${palette[29].id}`);
    expect(pressColorKey('Enter').defaultPrevented).toBe(true);
    expect(admin.form.controls.colorId.value).toBe(palette[29].id);
    expect(admin.form.controls.colorId.dirty).toBe(true);
    expect(admin.form.controls.colorId.touched).toBe(true);
    expect(trigger.getAttribute('aria-expanded')).toBe('false');
    expect(document.activeElement).toBe(trigger);
    http.expectNone('/api/admin/queries');
  });

  it('cancels color navigation with Escape and lets Tab leave the dropdown', () => {
    const original = admin.form.controls.colorId.value;
    const trigger = openColorDropdown();
    pressColorKey('End');
    pressColorKey('Escape');
    expect(trigger.getAttribute('aria-expanded')).toBe('false');
    expect(admin.form.controls.colorId.value).toBe(original);
    expect(admin.form.controls.colorId.dirty).toBe(false);
    pressColorKey(' ');
    expect(trigger.getAttribute('aria-expanded')).toBe('true');
    expect(pressColorKey('Tab').defaultPrevented).toBe(false);
    expect(trigger.getAttribute('aria-expanded')).toBe('false');
  });

  it('supports finding a color by typing its hexadecimal RGB value', () => {
    openColorDropdown();
    for (const key of palette[38].rbg) pressColorKey(key);
    pressColorKey(' ');
    expect(admin.form.controls.colorId.value).toBe(palette[38].id);
  });

  it('closes the color options on outside clicks or when focus leaves', () => {
    const trigger = openColorDropdown();
    document.body.click();
    fixture.detectChanges();
    expect(trigger.getAttribute('aria-expanded')).toBe('false');
    expect(admin.form.controls.colorId.touched).toBe(true);
    trigger.click();
    fixture.detectChanges();
    trigger.dispatchEvent(new FocusEvent('focusout', { bubbles: true,
      relatedTarget: fixture.nativeElement.querySelector('#new-query-title') }));
    fixture.detectChanges();
    expect(trigger.getAttribute('aria-expanded')).toBe('false');
  });

  it('disables and closes the dropdown while busy and honors disabled form controls', () => {
    const original = admin.form.controls.colorId.value;
    const trigger = openColorDropdown();
    admin.busy.set(true);
    fixture.detectChanges();
    expect(trigger.disabled).toBe(true);
    expect(fixture.nativeElement.querySelector('[role="listbox"]')).toBeNull();
    trigger.click();
    pressColorKey('End');
    pressColorKey('Enter');
    expect(admin.form.controls.colorId.value).toBe(original);
    admin.busy.set(false);
    fixture.detectChanges();
    expect(trigger.getAttribute('aria-expanded')).toBe('false');
    admin.form.controls.colorId.disable();
    fixture.detectChanges();
    expect(trigger.disabled).toBe(true);
  });

  it('clears the displayed swatch when the color form control is reset', () => {
    const trigger = openColorDropdown();
    fixture.nativeElement.querySelectorAll('[role="option"]')[3].click();
    admin.form.controls.colorId.reset();
    fixture.detectChanges();
    expect(trigger.textContent).toContain('Select a color');
    expect(trigger.querySelector('.query-color-swatch')).toBeNull();
  });

  async function selectRole(ids: number[] = []): Promise<HTMLInputElement> {
    const loading = admin.selectRole(9);
    http.expectOne('/api/admin/roles/9/queries').flush(ids.map(queryId => ({ queryId, addedBy: 'alice', addedAt: '2026-12-01T10:00:00' })));
    await loading;
    fixture.detectChanges();
    return fixture.nativeElement.querySelector('.access-table input[type="checkbox"]');
  }

  function prepareQuery(): void {
    fixture.componentRef.setInput('mode', 'create');
    admin.form.patchValue({ databaseId: 2, title: 'VIP clients', sql: 'select id from clients where vip = :vip' });
    admin.addParameter();
    admin.parameters.at(0).patchValue({ name: 'vip', label: 'VIP only', type: 'BOOLEAN' });
    fixture.detectChanges();
  }

  async function editQuery(enabled = true, assignedRoles = 0): Promise<void> {
    fixture.componentRef.setInput('mode', 'create');
    const loading = admin.selectQuery(204);
    const details: QueryDetails = {
      id: 204, enabled, assignedRoles,
      definition: { databaseId: 2, title: 'VIP clients', description: 'Filter clients', sql: 'select :vip',
        actions: { preview: true, csv: false, xlsx: false, email: false }, scheduled: false, cronSchedule: null,
        previewLimit: 100, emailTo: null, emailSubject: null, roleIds: [],
        parameters: [{ name: 'vip', label: 'VIP only', type: 'BOOLEAN', required: true,
          pattern: null, maxLength: null, minimum: null, maximum: null }] }
    };
    http.expectOne('/api/admin/queries/204').flush(details);
    await loading;
    fixture.detectChanges();
  }

  const booleanParameter: Parameter = { id: 1, name: 'vip', label: 'VIP only', type: 'BOOLEAN', required: true,
    pattern: null, maxLength: null, minimum: null, maximum: null };

  async function preparePreview(parameter = booleanParameter): Promise<void> {
    const checking = admin.preview();
    const request = http.expectOne('/api/admin/queries/preview/validate');
    expect(request.request.method).toBe('POST');
    request.flush([parameter]);
    await checking;
    fixture.detectChanges();
  }

  it.each([false, true])('previews current saved or unsaved edits without saving or changing assignments (editing: %s)', async editing => {
    if (editing) await editQuery(false, 2); else prepareQuery();
    admin.form.patchValue({ title: 'Unsaved title', sql: 'select :vip as current_value', previewLimit: 25 });
    admin.form.markAsDirty();
    let changes = 0;
    admin.catalogChanged.subscribe(() => changes++);
    fixture.detectChanges();
    const button: HTMLButtonElement = fixture.nativeElement.querySelector('#preview-query');
    expect(button.type).toBe('button');
    expect(button.textContent?.trim()).toBe('Preview');
    await preparePreview();
    expect(fixture.nativeElement.querySelector('app-parameter-input input').type).toBe('checkbox');
    const running = admin.runPreview();
    const request = http.expectOne('/api/admin/queries/preview');
    expect(request.request.body.definition).toMatchObject({ title: 'Unsaved title', sql: 'select :vip as current_value', previewLimit: 25 });
    expect(request.request.body.parameters).toEqual({ vip: 'false' });
    await admin.runPreview();
    fixture.detectChanges();
    expect(button.disabled).toBe(true);
    request.flush({ columns: ['current_value'], rows: [[false], [null]], truncated: true });
    await running;
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#editor-preview-title').textContent).toBe('Unsaved title');
    expect(fixture.nativeElement.querySelectorAll('.results tbody tr')).toHaveLength(2);
    expect(fixture.nativeElement.querySelector('.results tbody').textContent).toContain('—');
    expect(fixture.nativeElement.querySelector('.results .warning').textContent).toContain('row limit');
    expect(admin.form.controls.title.value).toBe('Unsaved title');
    expect(admin.form.dirty).toBe(true);
    expect(admin.editingQuery()?.id ?? null).toBe(editing ? 204 : null);
    expect(changes).toBe(0);
    http.expectNone('/api/admin/queries');
    http.expectNone('/api/admin/queries/204');
  });

  it.each([
    ['STRING_SELECT_ONE_RADIO', 'Open,Closed', 'Closed'],
    ['NUMERIC_SELECT_ONE_RADIO', '1,2.5', '2.5'],
    ['STRING_SELECT_ONE_DROPDOWN', 'Open,Closed', 'Closed'],
    ['NUMERIC_SELECT_ONE_DROPDOWN', '1,2.5', '2.5'],
    ['STRING_SELECT_MANY', 'Open,Closed,Pending', 'Open,Pending'],
    ['NUMERIC_SELECT_MANY', '1,2.5,10', '2.5,10']
  ] as const)('does not impose a maximum length on %s preview values', async (type, optionValues, selected) => {
    prepareQuery();
    await preparePreview({ id: 1, name: 'vip', label: 'VIP only', type, required: true,
      pattern: null, maxLength: 1, minimum: null, maximum: null, optionValues });
    admin.previewForm.controls['vip'].setValue(selected);
    expect(admin.previewForm.valid).toBe(true);
    const running = admin.runPreview();
    const request = http.expectOne('/api/admin/queries/preview');
    expect(request.request.body.parameters).toEqual({ vip: selected });
    request.flush({ columns: ['value'], rows: [[selected]], truncated: false });
    await running;
  });

  it('previews parameterless scheduled drafts without requiring save-only fields or sending email', async () => {
    fixture.componentRef.setInput('mode', 'create');
    admin.form.patchValue({ databaseId: 2, sql: 'select 1', scheduled: true });
    expect(admin.form.invalid).toBe(true);
    const running = admin.preview();
    http.expectOne('/api/admin/queries/preview/validate').flush([]);
    await Promise.resolve();
    const request = http.expectOne('/api/admin/queries/preview');
    expect(request.request.body.parameters).toEqual({});
    expect(request.request.body.definition.scheduled).toBe(true);
    request.flush({ columns: ['value'], rows: [], truncated: false });
    await running;
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.results .empty').textContent).toContain('returned no rows');
    expect(fixture.nativeElement.querySelector('#editor-preview-title').textContent).toBe('Untitled query');
    expect(fixture.nativeElement.querySelector('app-parameter-input')).toBeNull();
    expect(admin.editingQuery()).toBeNull();
  });

  it('blocks incomplete preview fields and malformed parameter definitions before requesting validation', async () => {
    prepareQuery();
    for (const invalid of [{ databaseId: null }, { sql: '' }, { previewLimit: 0 }]) {
      admin.form.patchValue(invalid);
      await admin.preview();
      http.expectNone('/api/admin/queries/preview/validate');
      expect(admin.error()).toContain('parameter definitions');
      admin.form.patchValue({ databaseId: 2, sql: 'select :vip', previewLimit: 100 });
    }
    admin.parameters.at(0).controls.name.setValue('bad-name');
    await admin.preview();
    http.expectNone('/api/admin/queries/preview/validate');
    expect(admin.parameters.at(0).controls.name.touched).toBe(true);
  });

  it('shows server definition errors before asking for values or executing SQL', async () => {
    prepareQuery();
    const checking = admin.preview();
    http.expectOne('/api/admin/queries/preview/validate').flush({ message: 'Please correct the query parameters',
      errors: { parameters: 'Parameter definitions must match the named SQL placeholders exactly' } },
      { status: 400, statusText: 'Bad Request' });
    await checking;
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="alert"]').textContent).toContain('must match');
    expect(admin.previewParameters()).toEqual([]);
    expect(fixture.nativeElement.querySelector('.results')).toBeNull();
    expect(fixture.nativeElement.querySelector('.preview-execution-error')).toBeNull();
    http.expectNone('/api/admin/queries/preview');
  });

  it('validates required and numeric values locally and displays server value-validation errors inline', async () => {
    prepareQuery();
    admin.parameters.at(0).patchValue({ type: 'NUMERIC', minimum: 1, maximum: 10 });
    await preparePreview({ ...booleanParameter, type: 'NUMERIC', minimum: 1, maximum: 10 });
    await admin.runPreview();
    expect(admin.previewParameterError('vip')).toContain('required');
    admin.previewForm.controls['vip'].setValue('-1');
    await admin.runPreview();
    expect(admin.previewParameterError('vip')).toContain('Minimum value');
    http.expectNone('/api/admin/queries/preview');
    admin.previewForm.controls['vip'].setValue('5');
    const running = admin.runPreview();
    http.expectOne('/api/admin/queries/preview').flush({ message: 'Please correct the query parameters',
      errors: { vip: 'Value does not match the required format' } }, { status: 400, statusText: 'Bad Request' });
    await running;
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('app-parameter-input .field-error').textContent).toContain('required format');
    expect(admin.previewError()).toBe('');
    expect(admin.previewResult()).toBeNull();
  });

  it('replaces previous results with a yellow execution warning and clears it after a successful retry', async () => {
    prepareQuery();
    await preparePreview();
    let running = admin.runPreview();
    http.expectOne('/api/admin/queries/preview').flush({ columns: ['vip'], rows: [[false]], truncated: false });
    await running;
    running = admin.runPreview();
    expect(admin.previewResult()).toBeNull();
    const diagnostic = 'ERROR: column missing does not exist\nPosition: 8 <script>unsafe</script>';
    http.expectOne('/api/admin/queries/preview').flush({ executionError: true, message: diagnostic },
      { status: 422, statusText: 'Unprocessable Entity' });
    await running;
    fixture.detectChanges();
    const warning: HTMLElement = fixture.nativeElement.querySelector('.preview-execution-error');
    expect(warning.classList.contains('warning')).toBe(true);
    expect(warning.getAttribute('role')).toBe('alert');
    expect(warning.textContent).toContain(diagnostic);
    expect(warning.querySelector('script')).toBeNull();
    expect(fixture.nativeElement.querySelector('.results')).toBeNull();
    expect(admin.error()).toBe('');
    running = admin.runPreview();
    http.expectOne('/api/admin/queries/preview').flush({ columns: ['vip'], rows: [[true]], truncated: false });
    await running;
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.preview-execution-error')).toBeNull();
    expect(fixture.nativeElement.querySelector('.results')).not.toBeNull();
  });

  it('invalidates preview parameters, errors and results when query definitions change or another query is selected', async () => {
    prepareQuery();
    await preparePreview();
    admin.previewResult.set({ columns: ['vip'], rows: [[false]], truncated: false });
    admin.previewError.set('Previous failure');
    admin.parameters.at(0).controls.label.setValue('Changed definition');
    expect(admin.previewParameters()).toEqual([]);
    expect(admin.previewResult()).toBeNull();
    expect(admin.previewError()).toBe('');
    await admin.runPreview();
    http.expectNone('/api/admin/queries/preview');
    await preparePreview();
    await admin.selectQuery(0);
    expect(admin.previewParameters()).toEqual([]);
  });

  it('emits session expiry instead of an execution warning when preview access expires', async () => {
    prepareQuery();
    await preparePreview();
    let expired = false;
    admin.sessionExpired.subscribe(() => expired = true);
    const running = admin.runPreview();
    http.expectOne('/api/admin/queries/preview').flush({}, { status: 401, statusText: 'Unauthorized' });
    await running;
    expect(expired).toBe(true);
    expect(admin.previewError()).toBe('');
    expect(admin.busy()).toBe(false);
  });

  it('loads existing SQL and parameter definitions into the editing form and resets for new queries', async () => {
    await editQuery();
    expect(fixture.nativeElement.querySelector('#create-title').textContent).toBe('Manage Queries');
    expect(admin.form.controls.sql.value).toBe('select :vip');
    expect(admin.parameters.at(0).controls.type.value).toBe('BOOLEAN');
    expect(fixture.nativeElement.querySelector('[formGroupName="actions"]')).toBeNull();
    expect(fixture.nativeElement.querySelector('button[type="submit"]').textContent).toContain('Save changes');
    await admin.selectQuery(0);
    expect(admin.editingQuery()).toBeNull();
    expect(admin.form.controls.sql.value).toBe('');
    expect(admin.parameters.length).toBe(0);
  });

  it('clones a saved query into a new draft and creates it separately', async () => {
    await editQuery();
    expect((fixture.nativeElement.querySelector('#edit-query') as HTMLSelectElement).options[0].textContent?.trim())
      .toBe('--- New query ---');
    admin.form.patchValue({ description: 'Cloned description', scheduled: true, emailTo: 'reports@example.com',
      emailCc: 'audit@example.com', emailBody: 'Source delivery settings' });
    fixture.detectChanges();

    const clone: HTMLButtonElement = fixture.nativeElement.querySelector('#clone-query');
    expect(clone.textContent).toContain('Clone as new query');
    clone.click();
    fixture.detectChanges();

    expect(admin.editingQuery()).toBeNull();
    expect(fixture.nativeElement.querySelector('#edit-query').value).toBe('');
    expect(admin.form.getRawValue()).toMatchObject({ databaseId: 2, title: 'VIP clients (copy)',
      description: 'Cloned description', sql: 'select :vip', scheduled: false, emailTo: '', emailCc: '',
      emailSubject: '', emailBody: '' });
    expect(admin.parameters.getRawValue()[0]).toMatchObject({ name: 'vip', label: 'VIP only', type: 'BOOLEAN' });

    const saving = admin.createQuery();
    const request = http.expectOne('/api/admin/queries');
    expect(request.request.method).toBe('POST');
    expect(request.request.body.title).toBe('VIP clients (copy)');
    expect(request.request.body.sql).toBe('select :vip');
    expect(request.request.body.parameters[0]).toMatchObject({ name: 'vip', type: 'BOOLEAN' });
    http.expectNone('/api/admin/queries/204');
    request.flush({ id: 305 });
    await saving;

    expect(admin.catalog().queries.map(query => query.id).sort()).toEqual([204, 305]);
    expect(admin.catalog().queries.find(query => query.id === 204)?.title).toBe('Sales totals');
    expect(admin.message()).toContain('Query #305 created');
  });

  it('loads, saves and resets CC and the plain-text email body', async () => {
    fixture.componentRef.setInput('mode', 'create');
    const loading = admin.selectQuery(204);
    http.expectOne('/api/admin/queries/204').flush({ id: 204, enabled: true, assignedRoles: 0,
      definition: { databaseId: 2, title: 'Clients', sql: 'select 1', scheduled: true,
        cronSchedule: '0 0 8 * * ?', emailTo: 'one@example.com,two@example.com',
        emailCc: 'audit@example.com,owner@example.com', emailBody: 'Please review.\nThank you.', parameters: [] } });
    await loading;
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#query-email-cc').value).toBe('audit@example.com,owner@example.com');
    expect(fixture.nativeElement.querySelector('#query-email-body').value).toBe('Please review.\nThank you.');
    const saving = admin.createQuery();
    const request = http.expectOne('/api/admin/queries/204');
    expect(request.request.body.emailCc).toBe('audit@example.com,owner@example.com');
    expect(request.request.body.emailBody).toBe('Please review.\nThank you.');
    request.flush(null);
    await saving;
    await admin.selectQuery(0);
    expect(admin.form.controls.emailCc.value).toBe('');
    expect(admin.form.controls.emailBody.value).toBe('');
  });

  it('creates a query for multiple roles in its database team only', async () => {
    fixture.componentRef.setInput('mode', 'create');
    admin.form.patchValue({ databaseId: 2, title: 'Shared report', sql: 'select 1' });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#query-role-9')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('#query-role-10')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('#query-role-11')).toBeNull();
    const salesViewer: HTMLInputElement = fixture.nativeElement.querySelector('#query-role-9');
    expect(salesViewer.closest('label')?.textContent?.trim()).toBe('Sales Viewer');
    expect(salesViewer.getAttribute('aria-label')).toBe('Grant access to Sales Viewer');
    (fixture.nativeElement.querySelector('#query-role-9') as HTMLInputElement).click();
    (fixture.nativeElement.querySelector('#query-role-10') as HTMLInputElement).click();

    const saving = admin.createQuery();
    const request = http.expectOne('/api/admin/queries');
    expect(request.request.body.roleIds).toEqual([9, 10]);
    request.flush({ id: 305 });
    await saving;
    expect(admin.selectedRoleIds()).toEqual([]);
    expect(admin.message()).toContain('2 selected role(s)');
  });

  it('automatically uses the sole database for a maintainer creating or editing a query', async () => {
    fixture.componentRef.setInput('mode', 'create');
    fixture.componentRef.setInput('maintainerMode', true);
    const loading = admin.load();
    http.expectOne('/api/admin/catalog').flush(catalog);
    await loading;
    fixture.detectChanges();
    expect(admin.form.controls.databaseId.value).toBe(2);
    expect(fixture.nativeElement.querySelector('#query-database')).toBeNull();
    expect(fixture.nativeElement.textContent).not.toContain('Database: Sales');
    expect((fixture.nativeElement.querySelector('#edit-query') as HTMLSelectElement).options[1].textContent).not.toContain('Sales /');

    admin.form.patchValue({ title: 'Sole database report', sql: 'select 1' });
    const saving = admin.createQuery();
    const createRequest = http.expectOne('/api/admin/queries');
    expect(createRequest.request.body.databaseId).toBe(2);
    createRequest.flush({ id: 305 });
    await saving;
    expect(admin.form.controls.databaseId.value).toBe(2);

    const editing = admin.selectQuery(204);
    http.expectOne('/api/admin/queries/204').flush({ id: 204, enabled: true, assignedRoles: 0,
      definition: { databaseId: 2, title: 'Existing report', sql: 'select 1', scheduled: false, roleIds: [], parameters: [] } });
    await editing;
    fixture.detectChanges();
    expect(admin.form.controls.databaseId.value).toBe(2);
    expect(fixture.nativeElement.querySelector('#query-database')).toBeNull();
    expect((fixture.nativeElement.querySelector('#edit-query') as HTMLSelectElement).options[1].textContent).not.toContain('Sales /');
  });

  it('keeps database selection available to maintainers with multiple team databases', async () => {
    fixture.componentRef.setInput('mode', 'create');
    fixture.componentRef.setInput('maintainerMode', true);
    const multipleDatabases = { ...catalog, databases: [...catalog.databases,
      { id: 3, title: 'Sales Archive', enabled: true, teamId: 2 }] };
    const loading = admin.load();
    http.expectOne('/api/admin/catalog').flush(multipleDatabases);
    await loading;
    fixture.detectChanges();
    expect(admin.form.controls.databaseId.value).toBeNull();
    expect(fixture.nativeElement.querySelector('#query-database')).not.toBeNull();
    expect((fixture.nativeElement.querySelector('#edit-query') as HTMLSelectElement).options[1].textContent).toContain('Sales /');
  });

  it('preselects current roles and saves the edited selection', async () => {
    fixture.componentRef.setInput('mode', 'create');
    const loading = admin.selectQuery(204);
    http.expectOne('/api/admin/queries/204').flush({ id: 204, enabled: true, assignedRoles: 2,
      definition: { databaseId: 2, title: 'Shared report', sql: 'select 1', scheduled: false, roleIds: [9, 10], parameters: [] } });
    await loading;
    fixture.detectChanges();
    expect((fixture.nativeElement.querySelector('#query-role-9') as HTMLInputElement).checked).toBe(true);
    expect((fixture.nativeElement.querySelector('#query-role-10') as HTMLInputElement).checked).toBe(true);
    (fixture.nativeElement.querySelector('#query-role-10') as HTMLInputElement).click();

    const saving = admin.createQuery();
    const request = http.expectOne('/api/admin/queries/204');
    expect(request.request.body.roleIds).toEqual([9]);
    request.flush(null);
    await saving;
    expect(admin.editingQuery()?.assignedRoles).toBe(1);
  });

  it('prevents a maintainer from enabling scheduling while editing a parameterized query', async () => {
    fixture.componentRef.setInput('maintainerMode', true);
    await editQuery();
    const scheduled: HTMLInputElement = fixture.nativeElement.querySelector('[formControlName="scheduled"]');
    expect(scheduled.disabled).toBe(true);
    expect(fixture.nativeElement.querySelector('#schedule-parameter-hint').textContent).toContain('Remove all parameters');
    scheduled.click();
    expect(admin.form.controls.scheduled.value).toBe(false);

    admin.removeParameter(0);
    fixture.detectChanges();
    expect(scheduled.disabled).toBe(false);
    expect(fixture.nativeElement.querySelector('#schedule-parameter-hint')).toBeNull();
    scheduled.click();
    expect(admin.form.controls.scheduled.value).toBe(true);
  });

  it.each([false, true])('shows email attributes only while scheduled and retains them across toggles (editing: %s)', async editing => {
    fixture.componentRef.setInput('mode', 'create');
    if (editing) { await editQuery(); admin.removeParameter(0); }
    admin.form.patchValue({ databaseId: 2, title: 'Clients', sql: 'select 1' });
    fixture.detectChanges();
    const selectors = ['#query-email-to', '#query-email-cc', '#query-email-subject', '#query-email-body',
      '#query-attachment-type', '#email-list-hint', '#email-body-hint'];
    const scheduled: HTMLInputElement = fixture.nativeElement.querySelector('[formControlName="scheduled"]');
    for (const selector of selectors) expect(fixture.nativeElement.querySelector(selector)).toBeNull();
    expect(admin.form.valid).toBe(true);
    scheduled.click();
    fixture.detectChanges();
    for (const selector of selectors) expect(fixture.nativeElement.querySelector(selector)).not.toBeNull();
    expect(admin.form.invalid).toBe(true);
    scheduled.click();
    fixture.detectChanges();
    expect(admin.form.valid).toBe(true);
    scheduled.click();
    fixture.detectChanges();
    const email = { emailTo: 'reports@example.com', emailCc: 'audit@example.com', emailSubject: 'Daily report',
      emailBody: 'Please review.', attachmentType: 'CSV' as const };
    admin.form.patchValue(email);
    scheduled.click();
    fixture.detectChanges();
    for (const selector of selectors) expect(fixture.nativeElement.querySelector(selector)).toBeNull();
    expect(admin.form.getRawValue()).toMatchObject(email);
    scheduled.click();
    fixture.detectChanges();
    for (const [field, value] of Object.entries(email))
      expect(fixture.nativeElement.querySelector(`[formControlName="${field}"]`).value).toBe(value);
    scheduled.click();
    fixture.detectChanges();
    const saving = admin.createQuery();
    const request = http.expectOne(editing ? '/api/admin/queries/204' : '/api/admin/queries');
    expect(request.request.method).toBe(editing ? 'PUT' : 'POST');
    expect(request.request.body).toMatchObject({ scheduled: false, schedule: null, cronSchedule: null, ...email });
    request.flush(editing ? null : { id: 305 });
    await saving;
  });

  it.each([false, true])('uses the loaded scheduled flag for email field visibility (scheduled: %s)', async scheduled => {
    fixture.componentRef.setInput('mode', 'create');
    const loading = admin.selectQuery(204);
    http.expectOne('/api/admin/queries/204').flush({ id: 204, enabled: true, assignedRoles: 0,
      definition: { databaseId: 2, title: 'Clients', sql: 'select 1', scheduled,
        cronSchedule: scheduled ? '0 0 8 * * ?' : null, emailTo: 'reports@example.com',
        emailCc: 'audit@example.com', emailSubject: 'Daily report', emailBody: 'Saved message', parameters: [] } });
    await loading;
    fixture.detectChanges();
    for (const selector of ['#query-email-to', '#query-email-cc', '#query-email-subject', '#query-email-body', '#query-attachment-type'])
      expect(fixture.nativeElement.querySelector(selector) !== null).toBe(scheduled);
    expect(admin.form.controls.emailBody.value).toBe('Saved message');
  });

  it('validates comma-separated To and CC lists and limits the optional body before saving', async () => {
    fixture.componentRef.setInput('mode', 'create');
    admin.form.patchValue({ databaseId: 2, title: 'Clients', sql: 'select 1', scheduled: true, emailTo: 'one@example.com' });
    for (const field of ['emailTo', 'emailCc'] as const) {
      for (const invalid of ['bad-address', 'one@example.com,', 'one@example.com,,two@example.com',
        'one@example.com;two@example.com', 'Name <one@example.com>', '\r\n', 'x'.repeat(201)]) {
        admin.form.controls[field].setValue(invalid);
        await admin.createQuery();
        http.expectNone(request => request.method === 'POST' || request.method === 'PUT');
        expect(admin.form.controls[field].invalid).toBe(true);
        fixture.detectChanges();
        expect(fixture.nativeElement.querySelector(field === 'emailTo' ? '#email-to-error' : '#email-cc-error')).not.toBeNull();
      }
      admin.form.controls[field].setValue(field === 'emailTo' ? ' one@example.com , two@example.com ' : '');
    }
    admin.form.controls.emailBody.setValue('x'.repeat(1001));
    await admin.createQuery();
    http.expectNone(request => request.method === 'POST');
    admin.form.controls.emailBody.setValue('Short message');
    const saving = admin.createQuery();
    const request = http.expectOne('/api/admin/queries');
    expect(request.request.body.emailCc).toBe('');
    expect(request.request.body.emailBody).toBe('Short message');
    request.flush({ id: 305 });
    await saving;
  });

  it('saves edited parameters with PUT and preserves disabled state and the query ID', async () => {
    await editQuery(false, 2);
    admin.form.controls.title.setValue('Updated clients');
    admin.parameters.at(0).patchValue({ type: 'STRING', label: 'Client code', required: false, maxLength: 20 });
    const saving = admin.createQuery();
    const request = http.expectOne('/api/admin/queries/204');
    expect(request.request.method).toBe('PUT');
    expect(request.request.body.title).toBe('Updated clients');
    expect(request.request.body.actions).toBeUndefined();
    expect(request.request.body.parameters[0]).toMatchObject({ name: 'vip', type: 'STRING', required: false, maxLength: 20 });
    request.flush(null);
    await saving;
    expect(admin.editingQuery()?.id).toBe(204);
    expect(admin.editingQuery()?.enabled).toBe(false);
    expect(admin.catalog().queries.filter(query => query.id === 204)).toHaveLength(1);
    expect(admin.catalog().queries[0].enabled).toBe(false);
    expect(admin.parameters.length).toBe(1);
    expect(admin.message()).toContain('updated');
  });

  it('keeps the query selector and existing form aligned when a query fails to load', async () => {
    fixture.componentRef.setInput('mode', 'create');
    admin.form.controls.title.setValue('Unsaved new query');
    fixture.detectChanges();
    const select: HTMLSelectElement = fixture.nativeElement.querySelector('#edit-query');
    select.value = '204';
    select.dispatchEvent(new Event('change'));
    http.expectOne('/api/admin/queries/204').flush({}, { status: 503, statusText: 'Unavailable' });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(select.value).toBe('');
    expect(admin.editingQuery()).toBeNull();
    expect(admin.form.controls.title.value).toBe('Unsaved new query');
  });

  it('supports removing all parameters and changing a query to scheduled mode', async () => {
    await editQuery();
    admin.removeParameter(0);
    admin.form.patchValue({ scheduled: true, sql: 'select 1', emailTo: 'reports@example.com' });
    const saving = admin.createQuery();
    const request = http.expectOne('/api/admin/queries/204');
    expect(request.request.body.parameters).toEqual([]);
    expect(request.request.body.scheduled).toBe(true);
    expect(request.request.body.schedule).not.toBeNull();
    request.flush(null);
    await saving;
  });

  it('offers Monday-first schedule choices and submits selections and intervals without a cron input', async () => {
    fixture.componentRef.setInput('mode', 'create');
    admin.form.patchValue({ databaseId: 2, title: 'Scheduled clients', sql: 'select 1', scheduled: true,
      emailTo: 'reports@example.com' });
    admin.scheduleForm.controls.dayOfMonth.patchValue({ mode: 'VALUES', values: [1, 15] });
    admin.scheduleForm.controls.hour.patchValue({ mode: 'EVERY', every: 3 });
    admin.scheduleForm.controls.minute.patchValue({ mode: 'VALUES', values: [0, 30] });
    admin.scheduleForm.controls.weekday.patchValue({ mode: 'VALUES', values: [1, 5] });
    admin.scheduleForm.controls.month.patchValue({ mode: 'VALUES', values: [1, 6] });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#query-cron')).toBeNull();
    const weekdays = Array.from(fixture.nativeElement.querySelectorAll('#schedule-weekday-values label') as NodeListOf<HTMLLabelElement>);
    expect(weekdays.map(option => option.textContent?.trim())).toEqual([
      'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'
    ]);
    const lastMinute: HTMLInputElement = fixture.nativeElement.querySelector('#schedule-minute-value-55');
    lastMinute.click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#schedule-hour-every')).not.toBeNull();
    const saving = admin.createQuery();
    const request = http.expectOne('/api/admin/queries');
    expect(request.request.body.cronSchedule).toBeNull();
    expect(request.request.body.schedule).toMatchObject({ dayOfMonth: { mode: 'VALUES', values: [1, 15] },
      hour: { mode: 'EVERY', every: 3 }, minute: { mode: 'VALUES', values: [0, 30, 55] },
      weekday: { mode: 'VALUES', values: [1, 5] }, month: { mode: 'VALUES', values: [1, 6] } });
    expect(request.request.body.automation).toBeUndefined();
    request.flush({ id: 305 });
    await saving;
    expect(admin.form.controls.scheduled.value).toBe(false);
    expect(admin.scheduleForm.controls.hour.controls.mode.value).toBe('VALUES');
  });

  it.each([false, true])('automatically shows and submits the default schedule when scheduled is checked (editing: %s)', async editing => {
    if (editing) { await editQuery(); admin.removeParameter(0); }
    fixture.componentRef.setInput('mode', 'create');
    admin.form.patchValue({ databaseId: 2, title: 'Clients', sql: 'select 1', emailTo: 'reports@example.com' });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('app-schedule-editor')).toBeNull();
    const scheduled: HTMLInputElement = fixture.nativeElement.querySelector('[formControlName="scheduled"]');
    scheduled.click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('app-schedule-editor')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('#query-automation, [formControlName="automation"]')).toBeNull();
    expect(fixture.nativeElement.textContent).not.toContain('Email automation');
    expect(admin.form.get('automation')).toBeNull();
    const schedule = admin.scheduleForm.getRawValue();
    expect(schedule.hour).toMatchObject({ mode: 'VALUES', values: [8] });
    expect(schedule.minute).toMatchObject({ mode: 'VALUES', values: [0] });
    const saving = admin.createQuery();
    const request = http.expectOne(editing ? '/api/admin/queries/204' : '/api/admin/queries');
    expect(request.request.method).toBe(editing ? 'PUT' : 'POST');
    expect(request.request.body.scheduled).toBe(true);
    expect(request.request.body.schedule).toEqual(schedule);
    expect(request.request.body.cronSchedule).toBeNull();
    expect(request.request.body.automation).toBeUndefined();
    request.flush(editing ? null : { id: 305 });
    await saving;
  });

  it('retains schedule choices when scheduled mode is temporarily unchecked', () => {
    fixture.componentRef.setInput('mode', 'create');
    admin.form.controls.scheduled.setValue(true);
    admin.scheduleForm.controls.minute.controls.values.setValue([10, 40]);
    fixture.detectChanges();
    const scheduled: HTMLInputElement = fixture.nativeElement.querySelector('[formControlName="scheduled"]');
    scheduled.click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('app-schedule-editor')).toBeNull();
    scheduled.click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('app-schedule-editor')).not.toBeNull();
    expect(admin.scheduleForm.controls.minute.controls.values.value).toEqual([10, 40]);
    expect(fixture.nativeElement.querySelector('#schedule-minute-value-10').checked).toBe(true);
    expect(fixture.nativeElement.querySelector('#schedule-minute-value-40').checked).toBe(true);
  });

  it('validates active schedule rules but ignores invalid hidden rules for non-scheduled queries', async () => {
    fixture.componentRef.setInput('mode', 'create');
    admin.form.patchValue({ databaseId: 2, title: 'Clients', sql: 'select 1', scheduled: true, emailTo: 'reports@example.com' });
    for (const invalid of [{ mode: 'VALUES' as const, values: [] }, { mode: 'VALUES' as const, values: [24] },
      { mode: 'EVERY' as const, every: 0 }, { mode: 'EVERY' as const, every: 1.5 }]) {
      admin.scheduleForm.controls.hour.patchValue(invalid);
      await admin.createQuery();
      http.expectNone('/api/admin/queries');
      expect(admin.error()).toContain('correct invalid');
    }
    admin.form.controls.scheduled.setValue(false);
    const saving = admin.createQuery();
    const request = http.expectOne('/api/admin/queries');
    expect(request.request.body.schedule).toBeNull();
    expect(request.request.body.cronSchedule).toBeNull();
    request.flush({ id: 305 });
    await saving;
  });

  it('loads structured schedules and preserves them when editing', async () => {
    fixture.componentRef.setInput('mode', 'create');
    const schedule = admin.scheduleForm.getRawValue();
    schedule.weekday = { ...schedule.weekday, mode: 'VALUES', from: null, to: null, values: [1, 2, 3, 4, 5], every: 1 };
    const loading = admin.selectQuery(204);
    http.expectOne('/api/admin/queries/204').flush({ id: 204, enabled: true, assignedRoles: 0,
      definition: { databaseId: 2, title: 'Clients', sql: 'select 1', actions: { preview: true, email: true },
        scheduled: true, cronSchedule: '0 0 8 * * ?', schedule, attachmentType: 'CSV', emailTo: 'reports@example.com', parameters: [] } });
    await loading;
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('app-schedule-editor')).not.toBeNull();
    expect(admin.legacyCron()).toBe('');
    expect(admin.form.controls.attachmentType.value).toBe('CSV');
    expect(admin.scheduleForm.controls.weekday.getRawValue()).toEqual(schedule.weekday);
    const saving = admin.createQuery();
    const request = http.expectOne('/api/admin/queries/204');
    expect(request.request.body.schedule).toEqual(schedule);
    expect(request.request.body.attachmentType).toBe('CSV');
    request.flush(null);
    await saving;
  });

  it.each([
    { editing: false, values: [] }, { editing: true, values: [] },
    { editing: false, values: [1, 15] }, { editing: true, values: [1, 15] }
  ])('saves and restores last-day checkbox selections (editing: $editing, days: $values)', async ({ editing, values }) => {
    fixture.componentRef.setInput('mode', 'create');
    const schedule = admin.scheduleForm.getRawValue();
    schedule.dayOfMonth = { ...schedule.dayOfMonth, mode: 'VALUES', values, lastDay: true };
    const definition = { databaseId: 2, title: 'Month end', sql: 'select 1', scheduled: true,
      emailTo: 'reports@example.com', parameters: [], schedule };
    if (editing) {
      const loading = admin.selectQuery(204);
      http.expectOne('/api/admin/queries/204').flush({ id: 204, enabled: true, assignedRoles: 0, definition });
      await loading;
    } else {
      admin.form.patchValue(definition);
      admin.scheduleForm.patchValue(schedule);
    }
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#schedule-dayOfMonth-mode').value).toBe('VALUES');
    expect(fixture.nativeElement.querySelector('#schedule-dayOfMonth-last-day').checked).toBe(true);
    for (const day of values) expect(fixture.nativeElement.querySelector(`#schedule-dayOfMonth-value-${day}`).checked).toBe(true);
    expect(fixture.nativeElement.querySelector('#schedule-summary').textContent).toContain('last day of the month');
    const saving = admin.createQuery();
    const request = http.expectOne(editing ? '/api/admin/queries/204' : '/api/admin/queries');
    expect(request.request.body.schedule.dayOfMonth).toMatchObject({ mode: 'VALUES', values, lastDay: true });
    expect(request.request.body.cronSchedule).toBeNull();
    request.flush(editing ? null : { id: 305 });
    await saving;
  });

  it('loads legacy last-day rules as an equivalent checkbox and saves without changing the schedule', async () => {
    fixture.componentRef.setInput('mode', 'create');
    const schedule = admin.scheduleForm.getRawValue();
    schedule.dayOfMonth = { ...schedule.dayOfMonth, mode: 'LAST_DAY', values: [15] };
    const loading = admin.selectQuery(204);
    http.expectOne('/api/admin/queries/204').flush({ id: 204, enabled: true, assignedRoles: 0,
      definition: { databaseId: 2, title: 'Month end', sql: 'select 1', scheduled: true,
        schedule, emailTo: 'reports@example.com', parameters: [] } });
    await loading;
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#schedule-dayOfMonth-mode').value).toBe('VALUES');
    expect(fixture.nativeElement.querySelector('#schedule-dayOfMonth-last-day').checked).toBe(true);
    expect(fixture.nativeElement.querySelector('#schedule-dayOfMonth-value-15').checked).toBe(false);
    expect(fixture.nativeElement.querySelector('#schedule-summary').textContent).toContain('last day of the month');
    const saving = admin.createQuery();
    const request = http.expectOne('/api/admin/queries/204');
    expect(request.request.body.schedule.dayOfMonth).toMatchObject({ mode: 'VALUES', values: [], lastDay: true });
    request.flush(null);
    await saving;
  });

  it.each([
    ['dayOfMonth', 5, 10], ['hour', 8, 12], ['minute', 15, 15], ['weekday', 1, 5], ['month', 3, 6], ['minute', 0, 0]
  ] as const)('loads an existing %s range from %i to %i as equivalent checkboxes', async (field, from, to) => {
    fixture.componentRef.setInput('mode', 'create');
    const schedule = admin.scheduleForm.getRawValue();
    schedule[field] = { ...schedule[field], mode: 'RANGE', from, to, values: [], every: 1 };
    const values = Array.from({ length: to - from + 1 }, (_, index) => from + index);
    const loading = admin.selectQuery(204);
    http.expectOne('/api/admin/queries/204').flush({ id: 204, enabled: true, assignedRoles: 0,
      definition: { databaseId: 2, title: 'Clients', sql: 'select 1', actions: { preview: true, email: true },
        scheduled: true, cronSchedule: '0 0 8 * * ?', schedule, emailTo: 'reports@example.com', parameters: [] } });
    await loading;
    fixture.detectChanges();
    expect(admin.scheduleForm.controls[field].getRawValue()).toMatchObject({ mode: 'VALUES', values });
    const checked = Array.from(fixture.nativeElement.querySelectorAll(`#schedule-${field}-values input:checked`) as NodeListOf<HTMLInputElement>);
    expect(checked.map(checkbox => Number(checkbox.value))).toEqual(values);
    const saving = admin.createQuery();
    const request = http.expectOne('/api/admin/queries/204');
    expect(request.request.body.schedule[field]).toMatchObject({ mode: 'VALUES', values });
    request.flush(null);
    await saving;
  });

  it.each([
    { mode: 'VALUES' as const, values: [7] }, { mode: 'VALUES' as const, values: [0, 59] },
    { mode: 'RANGE' as const, from: 15, to: 20 }
  ])('requires explicit replacement of legacy minutes outside five-minute increments: $mode', async rule => {
    fixture.componentRef.setInput('mode', 'create');
    const schedule = admin.scheduleForm.getRawValue();
    schedule.minute = { ...schedule.minute, ...rule };
    const loading = admin.selectQuery(204);
    http.expectOne('/api/admin/queries/204').flush({ id: 204, enabled: true, assignedRoles: 0,
      definition: { databaseId: 2, title: 'Clients', sql: 'select 1', scheduled: true, schedule,
        emailTo: 'reports@example.com', parameters: [] } });
    await loading;
    expect(admin.error()).toContain('Select replacement minutes');
    expect(admin.scheduleForm.controls.minute.getRawValue()).toMatchObject({ mode: 'VALUES', values: [] });
    expect(admin.editingQuery()?.definition.schedule?.minute).toEqual(schedule.minute);
    await admin.createQuery();
    http.expectNone(request => request.method === 'PUT');
    expect(admin.error()).toContain('correct invalid');
    admin.scheduleForm.controls.minute.controls.values.setValue([5, 55]);
    const saving = admin.createQuery();
    const request = http.expectOne('/api/admin/queries/204');
    expect(request.request.body.schedule.minute).toMatchObject({ mode: 'VALUES', values: [5, 55] });
    request.flush(null);
    await saving;
  });

  it.each([[20, 2], [-1, 4], [0, 24], [1.5, 4], [null, 4]] as const)(
    'requires correction for an invalid legacy hour range from %s to %s', async (from, to) => {
      fixture.componentRef.setInput('mode', 'create');
      const schedule = admin.scheduleForm.getRawValue();
      schedule.hour = { ...schedule.hour, mode: 'RANGE', from, to, values: [], every: 1 };
      const loading = admin.selectQuery(204);
      http.expectOne('/api/admin/queries/204').flush({ id: 204, enabled: true, assignedRoles: 0,
        definition: { databaseId: 2, title: 'Clients', sql: 'select 1', actions: { preview: true, email: true },
          scheduled: true, schedule, emailTo: 'reports@example.com', parameters: [] } });
      await loading;
      expect(admin.scheduleForm.controls.hour.getRawValue()).toMatchObject({ mode: 'VALUES', values: [] });
      await admin.createQuery();
      http.expectNone(request => request.method === 'PUT');
      expect(admin.error()).toContain('correct invalid');
    });

  it.each([null, '', '   '])('distinguishes a missing saved schedule from the default proposal (%s)', async cronSchedule => {
    fixture.componentRef.setInput('mode', 'create');
    const loading = admin.selectQuery(204);
    http.expectOne('/api/admin/queries/204').flush({ id: 204, enabled: true, assignedRoles: 0,
      definition: { databaseId: 2, title: 'Clients', sql: 'select 1', scheduled: true, cronSchedule,
        emailTo: 'reports@example.com', parameters: [] } });
    await loading;
    fixture.detectChanges();
    expect(admin.legacyCron()).toBe('');
    expect(fixture.nativeElement.querySelector('app-schedule-editor')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('#schedule-summary').textContent).toContain('No schedule configured');
    expect(fixture.nativeElement.querySelector('#schedule-summary').textContent).not.toContain('At 08:00');
    expect(fixture.nativeElement.querySelector('#missing-schedule-hint').textContent).toContain('unsaved proposal');
    http.expectNone(request => request.method === 'PUT' || request.method === 'POST');
    const saving = admin.createQuery();
    const request = http.expectOne('/api/admin/queries/204');
    expect(request.request.body.schedule.hour).toMatchObject({ mode: 'VALUES', values: [8] });
    expect(request.request.body.schedule.minute).toMatchObject({ mode: 'VALUES', values: [0] });
    expect(request.request.body.cronSchedule).toBeNull();
    request.flush(null);
    await saving;
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#schedule-summary').textContent).toContain('At 08:00');
    expect(fixture.nativeElement.querySelector('#missing-schedule-hint')).toBeNull();
  });

  it('does not present a default proposal as saved when the query update fails', async () => {
    fixture.componentRef.setInput('mode', 'create');
    const loading = admin.selectQuery(204);
    http.expectOne('/api/admin/queries/204').flush({ id: 204, enabled: true, assignedRoles: 0,
      definition: { databaseId: 2, title: 'Clients', sql: 'select 1', scheduled: true, cronSchedule: null,
        emailTo: 'reports@example.com', parameters: [] } });
    await loading;
    const saving = admin.createQuery();
    http.expectOne('/api/admin/queries/204').flush({}, { status: 503, statusText: 'Unavailable' });
    await saving;
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#schedule-summary').textContent).toContain('No schedule configured');
    expect(fixture.nativeElement.querySelector('#missing-schedule-hint')).not.toBeNull();
    expect(admin.editingQuery()?.definition.schedule).toBeUndefined();
  });

  it('automatically preserves legacy schedules until explicitly replaced or scheduled mode is turned off', async () => {
    fixture.componentRef.setInput('mode', 'create');
    const loading = admin.selectQuery(204);
    http.expectOne('/api/admin/queries/204').flush({ id: 204, enabled: true, assignedRoles: 0,
      definition: { databaseId: 2, title: 'Clients', sql: 'select 1', actions: { preview: true, email: true },
        scheduled: true, cronSchedule: '0 0 8 L * ?', emailTo: 'reports@example.com', parameters: [] } });
    await loading;
    fixture.detectChanges();
    expect(admin.legacyCron()).toBe('0 0 8 L * ?');
    expect(fixture.nativeElement.querySelector('#query-automation')).toBeNull();
    expect(fixture.nativeElement.querySelector('app-schedule-editor')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('preserved unchanged');
    const summary: HTMLElement = fixture.nativeElement.querySelector('#schedule-summary');
    expect(summary.classList.contains('schedule-summary')).toBe(true);
    expect(summary.previousElementSibling?.querySelector('code')?.textContent).toBe('0 0 8 L * ?');
    expect(summary.textContent).toContain('At 08:00');
    expect(summary.textContent).toContain('last day of the month');
    admin.scheduleForm.controls.hour.controls.values.setValue([]);
    const preserving = admin.createQuery();
    const preserved = http.expectOne('/api/admin/queries/204');
    expect(preserved.request.body.cronSchedule).toBe('0 0 8 L * ?');
    expect(preserved.request.body.schedule).toBeNull();
    preserved.flush(null);
    await preserving;
    fixture.detectChanges();
    const replace: HTMLButtonElement = Array.from(fixture.nativeElement.querySelectorAll('button') as NodeListOf<HTMLButtonElement>)
      .find(button => button.textContent?.trim() === 'Replace schedule')!;
    replace.click();
    fixture.detectChanges();
    expect(admin.legacyCron()).toBe('');
    expect(fixture.nativeElement.querySelector('app-schedule-editor')).not.toBeNull();
    expect(admin.scheduleForm.dirty).toBe(true);
    expect(fixture.nativeElement.querySelectorAll('#schedule-summary')).toHaveLength(1);
    expect(fixture.nativeElement.querySelector('#schedule-summary').textContent).toContain('Complete the schedule');
    await admin.createQuery();
    http.expectNone(request => request.method === 'PUT');
    expect(admin.error()).toContain('correct invalid');
    admin.scheduleForm.controls.hour.controls.values.setValue([9]);
    const replacing = admin.createQuery();
    const replacingRequest = http.expectOne('/api/admin/queries/204');
    expect(replacingRequest.request.body.cronSchedule).toBeNull();
    expect(replacingRequest.request.body.schedule.hour).toMatchObject({ mode: 'VALUES', values: [9] });
    replacingRequest.flush(null);
    await replacing;
    admin.form.controls.scheduled.setValue(false);
    const saving = admin.createQuery();
    const disableScheduleRequest = http.expectOne('/api/admin/queries/204');
    expect(disableScheduleRequest.request.body.schedule).toBeNull();
    expect(disableScheduleRequest.request.body.cronSchedule).toBeNull();
    disableScheduleRequest.flush(null);
    await saving;
    expect(admin.legacyCron()).toBe('');
  });

  it('uses the selected attachment type without configurable action permissions', async () => {
    fixture.componentRef.setInput('mode', 'create');
    admin.form.patchValue({ databaseId: 2, title: 'Email clients', sql: 'select 1', scheduled: true,
      emailTo: 'reports@example.com' });
    fixture.detectChanges();
    for (const action of ['preview', 'csv', 'xlsx', 'email'])
      expect(fixture.nativeElement.querySelector(`[formControlName="${action}"]`)).toBeNull();
    const select: HTMLSelectElement = fixture.nativeElement.querySelector('#query-attachment-type');
    expect(select.value).toBe('XLSX');
    expect(Array.from(select.options, option => option.value)).toEqual(['CSV', 'XLSX']);
    select.value = 'CSV';
    select.dispatchEvent(new Event('change'));
    const saving = admin.createQuery();
    const request = http.expectOne('/api/admin/queries');
    expect(request.request.body.attachmentType).toBe('CSV');
    expect(request.request.body.scheduled).toBe(true);
    expect(request.request.body.actions).toBeUndefined();
    request.flush({ id: 306 });
    await saving;
    expect(admin.form.controls.attachmentType.value).toBe('XLSX');
  });

  it('prevents disabling a query assigned to users', async () => {
    await editQuery(true, 2);
    const disable: HTMLButtonElement = Array.from(fixture.nativeElement.querySelectorAll('button') as NodeListOf<HTMLButtonElement>)
      .find(button => button.textContent?.trim() === 'Disable query')!;
    expect(disable.disabled).toBe(true);
    await admin.setQueryEnabled(false);
    http.expectNone('/api/admin/queries/204/enabled');
    expect(admin.editingQuery()?.enabled).toBe(true);
  });

  it('disables and reenables unused queries without saving unsaved form edits', async () => {
    await editQuery();
    admin.form.controls.title.setValue('Unsaved title');
    for (const enabled of [false, true]) {
      const saving = admin.setQueryEnabled(enabled);
      const request = http.expectOne('/api/admin/queries/204/enabled');
      expect(request.request.method).toBe('PUT');
      expect(request.request.body).toEqual({ enabled });
      request.flush(null);
      await saving;
      expect(admin.editingQuery()?.enabled).toBe(enabled);
      expect(admin.catalog().queries[0].enabled).toBe(enabled);
      expect(admin.form.controls.title.value).toBe('Unsaved title');
    }
  });

  it('preserves enabled state and displays server conflicts when assignment counts change', async () => {
    await editQuery();
    const saving = admin.setQueryEnabled(false);
    http.expectOne('/api/admin/queries/204/enabled').flush({ detail: 'Query is in use' }, { status: 409, statusText: 'Conflict' });
    await saving;
    expect(admin.editingQuery()?.enabled).toBe(true);
    expect(admin.error()).toContain('in use');
  });

  it('blocks new disabled-query access while allowing existing role access to be removed', async () => {
    admin.catalog.update(catalog => ({ ...catalog, queries: catalog.queries.map(query => ({ ...query, enabled: false })) }));
    let checkbox = await selectRole();
    expect(checkbox.disabled).toBe(true);
    checkbox.checked = true;
    await admin.toggleAssignment(204, checkbox);
    expect(checkbox.checked).toBe(false);
    http.expectNone('/api/admin/roles/9/queries/204');
    checkbox = await selectRole([204]);
    expect(checkbox.disabled).toBe(false);
    checkbox.checked = false;
    const saving = admin.toggleAssignment(204, checkbox);
    const request = http.expectOne('/api/admin/roles/9/queries/204');
    request.flush(null);
    await Promise.resolve();
    http.expectOne('/api/admin/roles/9/queries').flush([]);
    await saving;
    fixture.detectChanges();
    expect(admin.assigned()).toEqual([]);
    expect(checkbox.disabled).toBe(true);
  });

  it('lets a disabled role remove existing query access but prevents adding access', async () => {
    admin.catalog.update(value => ({ ...value, roles: value.roles.map(role => ({ ...role, enabled: false })) }));
    const roleOption = fixture.nativeElement.querySelector('#access-role option[value="9"]') as HTMLOptionElement;
    expect(roleOption.disabled).toBe(false);
    const checkbox = await selectRole([204]);
    expect(checkbox.disabled).toBe(false);
    checkbox.checked = false;
    const removing = admin.toggleAssignment(204, checkbox);
    const request = http.expectOne('/api/admin/roles/9/queries/204');
    expect(request.request.method).toBe('DELETE');
    request.flush(null);
    await Promise.resolve();
    http.expectOne('/api/admin/roles/9/queries').flush([]);
    await removing;
    expect(admin.assigned()).toEqual([]);

    checkbox.checked = true;
    await admin.toggleAssignment(204, checkbox);
    expect(checkbox.checked).toBe(false);
    http.expectNone('/api/admin/roles/9/queries/204');
  });

  it('loads all query choices and displays access for the selected role', async () => {
    const checkbox = await selectRole([204]);
    expect(checkbox.checked).toBe(true);
    expect(fixture.nativeElement.textContent).toContain('Sales totals');
    expect(fixture.nativeElement.querySelector('#access-role').value).toBe('9');
    expect((fixture.nativeElement.querySelector('#access-role') as HTMLSelectElement).options[0].textContent?.trim())
      .toBe('--- Select a role ---');
  });

  it('shows added-by metadata and opens the complete assignment history modal', async () => {
    await selectRole([204]);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('alice');
    expect(fixture.nativeElement.textContent).not.toContain('Status');
    const loading = admin.showAccessHistory(204);
    http.expectOne('/api/admin/roles/9/queries/204/history').flush([
      { id: 1, queryId: 204, addedBy: 'alice', addedAt: '2026-12-01T10:00:00', removedBy: 'root', removedAt: '2026-12-02T10:00:00' },
      { id: 2, queryId: 204, addedBy: 'root', addedAt: '2026-12-03T10:00:00', removedBy: null, removedAt: null }
    ]);
    await loading;
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="dialog"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('[role="dialog"]').textContent).toContain('2026-12-02');
    admin.closeAccessHistory();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="dialog"]')).toBeNull();
  });

  it('assigns and removes only the changed role query access and reports successful changes', async () => {
    const checkbox = await selectRole();
    let changes = 0;
    admin.catalogChanged.subscribe(() => changes++);
    checkbox.checked = true;
    const granting = admin.toggleAssignment(204, checkbox);
    expect(admin.busy()).toBe(true);
    const put = http.expectOne('/api/admin/roles/9/queries/204');
    expect(put.request.method).toBe('PUT');
    put.flush(null);
    await Promise.resolve();
    http.expectOne('/api/admin/roles/9/queries').flush([{ queryId: 204, addedBy: 'alice', addedAt: '2026-12-01T10:00:00' }]);
    await granting;
    expect(admin.assigned()).toEqual([204]);
    checkbox.checked = false;
    const removing = admin.toggleAssignment(204, checkbox);
    const request = http.expectOne('/api/admin/roles/9/queries/204');
    expect(request.request.method).toBe('DELETE');
    request.flush(null);
    await Promise.resolve();
    http.expectOne('/api/admin/roles/9/queries').flush([]);
    await removing;
    expect(admin.assigned()).toEqual([]);
    expect(changes).toBe(2);

    checkbox.checked = true;
    const regranting = admin.toggleAssignment(204, checkbox);
    const regrant = http.expectOne('/api/admin/roles/9/queries/204');
    expect(regrant.request.method).toBe('PUT');
    regrant.flush(null);
    await Promise.resolve();
    http.expectOne('/api/admin/roles/9/queries').flush([
      { queryId: 204, addedBy: 'alice', addedAt: '2026-12-03T10:00:00' }
    ]);
    await regranting;
    expect(admin.assigned()).toEqual([204]);
    expect(admin.activeAccess(204)?.addedAt).toBe('2026-12-03T10:00:00');
    expect(changes).toBe(3);
  });

  it('restores a checkbox when the server rejects a role-access change', async () => {
    const checkbox = await selectRole();
    checkbox.checked = true;
    const saving = admin.toggleAssignment(204, checkbox);
    http.expectOne('/api/admin/roles/9/queries/204').flush({}, { status: 503, statusText: 'Unavailable' });
    await saving;
    expect(checkbox.checked).toBe(false);
    expect(admin.assigned()).toEqual([]);
    expect(admin.error()).not.toBe('');
    expect(admin.busy()).toBe(false);
  });

  it('does not expose editable role access when its initial load fails', async () => {
    const loading = admin.selectRole(9);
    http.expectOne('/api/admin/roles/9/queries').flush({}, { status: 503, statusText: 'Unavailable' });
    await loading;
    fixture.detectChanges();
    expect(admin.assignmentsLoaded()).toBe(false);
    expect(fixture.nativeElement.querySelector('.access-table')).toBeNull();
  });

  it('creates a query with boolean parameters and makes it available for assignment', async () => {
    prepareQuery();
    expect(fixture.nativeElement.querySelector('#parameter-type-0').value).toBe('BOOLEAN');
    expect(fixture.nativeElement.querySelector('#parameter-pattern-0')).toBeNull();
    const saving = admin.createQuery();
    const request = http.expectOne('/api/admin/queries');
    expect(request.request.method).toBe('POST');
    expect(request.request.body.databaseId).toBe(2);
    expect(request.request.body.actions).toBeUndefined();
    expect(request.request.body.sql).toBe('select id from clients where vip = :vip');
    expect(request.request.body.parameters).toEqual([
      { name: 'vip', label: 'VIP only', type: 'BOOLEAN', required: true, pattern: '', maxLength: null, minimum: null, maximum: null, optionValues: '' }
    ]);
    request.flush({ id: 301 });
    await saving;
    expect(admin.catalog().queries.some(query => query.id === 301)).toBe(true);
    expect(admin.message()).toContain('301');
    expect(admin.parameters.length).toBe(0);
    expect(admin.form.controls.title.value).toBe('');
  });

  it('reports unused parameter bindings and SQL placeholders without definitions', () => {
    prepareQuery();
    expect(fixture.nativeElement.querySelector('.field-error[role="status"]')).toBeNull();

    admin.form.controls.sql.setValue("select ':quoted_out', :missing -- :commented_out");
    fixture.detectChanges();
    let warnings: NodeListOf<HTMLElement> = fixture.nativeElement.querySelectorAll('.field-error[role="status"]');
    expect(warnings).toHaveLength(2);
    expect(Array.from(warnings[0].querySelectorAll('li'), item => item.textContent?.trim())).toEqual([':vip']);
    expect(Array.from(warnings[1].querySelectorAll('li'), item => item.textContent?.trim())).toEqual([':missing']);
    expect(warnings[1].textContent).not.toContain(':quoted_out');
    expect(warnings[1].textContent).not.toContain(':commented_out');

    admin.form.controls.sql.setValue('select :vip');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.field-error[role="status"]')).toBeNull();

    admin.parameters.at(0).patchValue({ name: 'period', type: 'YEAR_MONTH_RANGE' });
    admin.form.controls.sql.setValue('select :period_from_year, :period_from_month, :period_to_year, :period_to_month');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.field-error[role="status"]')).toBeNull();
    admin.form.controls.sql.setValue('select :period_from_year, :undefined');
    fixture.detectChanges();
    warnings = fixture.nativeElement.querySelectorAll('.field-error[role="status"]');
    expect(warnings).toHaveLength(2);
    expect(Array.from(warnings[0].querySelectorAll('li'), item => item.textContent?.trim())).toEqual([
      ':period_from_month', ':period_to_year', ':period_to_month'
    ]);
    expect(Array.from(warnings[1].querySelectorAll('li'), item => item.textContent?.trim())).toEqual([':undefined']);
  });

  it('offers every parameter type and shows range and weekday SQL bindings', () => {
    prepareQuery();
    const options: NodeListOf<HTMLOptionElement> = fixture.nativeElement.querySelectorAll('#parameter-type-0 option');
    expect(Array.from(options, option => option.value)).toEqual(parameterTypeOptions.map(option => option.type));
    expect(Array.from(options, option => option.textContent?.trim())).toEqual(parameterTypeOptions.map(option => option.caption));
    admin.parameters.at(0).controls.type.setValue('DATE_TIME_RANGE');
    admin.parameters.at(0).controls.pattern.setValue('invalid regex [');
    admin.changeType(0);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain(':vip_from and :vip_to');
    expect(admin.parameters.at(0).controls.pattern.value).toBe('');
    expect(fixture.nativeElement.querySelector('#parameter-pattern-0')).toBeNull();
    admin.parameters.at(0).controls.type.setValue('SET_OF_WEEKDAYS');
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('IN (:vip)');
    admin.parameters.at(0).controls.type.setValue('WEEKDAY');
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('as an ISO weekday number');
    admin.parameters.at(0).controls.type.setValue('MONTH');
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('as a month number');
    admin.parameters.at(0).controls.type.setValue('YEAR_MONTH');
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain(':vip_year (year) and :vip_month (month number, 1–12), both as integers.');
    admin.parameters.at(0).controls.type.setValue('YEAR_MONTH_RANGE');
    fixture.detectChanges();
    const yearMonthRangeHint = fixture.nativeElement.querySelector('.parameter-editor .field-hint').parentElement.textContent;
    expect(yearMonthRangeHint).toContain(':vip_from_year');
    expect(yearMonthRangeHint).toContain(':vip_from_month');
    expect(yearMonthRangeHint).toContain(':vip_to_year');
    expect(yearMonthRangeHint).toContain(':vip_to_month');
    expect(yearMonthRangeHint).not.toContain(':vip_from and :vip_to');
    admin.parameters.at(0).controls.type.setValue('STRING_SELECT_MANY');
    admin.parameters.at(0).controls.pattern.setValue('invalid regex [');
    admin.parameters.at(0).controls.maxLength.setValue(3);
    admin.parameters.at(0).controls.optionValues.setValue('Open,Closed');
    admin.changeType(0);
    fixture.detectChanges();
    expect(admin.parameters.at(0).controls.pattern.value).toBe('');
    expect(admin.parameters.at(0).controls.maxLength.value).toBeNull();
    expect(fixture.nativeElement.querySelector('#parameter-pattern-0')).toBeNull();
    expect(fixture.nativeElement.querySelector('#parameter-length-0')).toBeNull();
  });

  it.each(parameterTypes.filter(type => !['STRING', 'NUMERIC', 'DATE', 'DATETIME', 'BOOLEAN'].includes(type)))
    ('loads and saves %s parameter definitions without changing their type', async type => {
    fixture.componentRef.setInput('mode', 'create');
    const loading = admin.selectQuery(204);
    const sql = type.endsWith('_RANGE') ? 'select :filter_from, :filter_to' : 'select :filter';
    const optionValues = type.includes('SELECT') ? (type.startsWith('NUMERIC_') ? '1,2.5,10' : 'Open,Closed,Pending') : null;
    http.expectOne('/api/admin/queries/204').flush({ id: 204, enabled: true, assignedRoles: 0,
      definition: { databaseId: 2, title: 'Report', description: '', sql, scheduled: false, cronSchedule: null,
        previewLimit: 100, emailTo: null, emailSubject: null,
        parameters: [{ name: 'filter', label: 'Filter', type, required: true,
          pattern: null, maxLength: null, minimum: null, maximum: null, optionValues }] } });
    await loading;
    fixture.detectChanges();
    expect(admin.parameters.at(0).controls.type.value).toBe(type);
    const saving = admin.createQuery();
    const request = http.expectOne('/api/admin/queries/204');
    expect(request.request.body.parameters[0].type).toBe(type);
    expect(request.request.body.parameters[0].optionValues).toBe(optionValues ?? '');
    expect(request.request.body.sql).toBe(sql);
    request.flush(null);
    await saving;
    expect(admin.message()).toContain('updated');
  });

  it('clears incompatible constraints when changing parameter type and supports removal', () => {
    prepareQuery();
    const parameter = admin.parameters.at(0);
    parameter.patchValue({ pattern: '^x$', maxLength: 3, minimum: 1, maximum: 10 });
    admin.changeType(0);
    expect(parameter.getRawValue()).toMatchObject({ pattern: '', maxLength: null, minimum: null, maximum: null });
    admin.removeParameter(0);
    expect(admin.parameters.length).toBe(0);
    admin.form.controls.scheduled.setValue(true);
    admin.addParameter();
    expect(admin.parameters.length).toBe(0);
  });

  it.each(['SET_OF_WEEKDAYS', 'YEAR_RANGE', 'YEAR_MONTH_RANGE'] as const)
    ('omits regex and maximum-length controls for %s parameters', type => {
      prepareQuery();
      const parameter = admin.parameters.at(0);
      parameter.patchValue({ type, pattern: '^never-matches$', maxLength: 1 });
      admin.changeType(0);
      fixture.detectChanges();

      expect(parameter.controls.pattern.value).toBe('');
      expect(parameter.controls.maxLength.value).toBeNull();
      expect(fixture.nativeElement.querySelector('#parameter-pattern-0')).toBeNull();
      expect(fixture.nativeElement.querySelector('#parameter-length-0')).toBeNull();
    });

  it('defaults YEAR definition bounds and renders integer number controls', () => {
    prepareQuery();
    const parameter = admin.parameters.at(0);
    parameter.controls.type.setValue('YEAR');
    admin.changeType(0);
    fixture.detectChanges();

    expect(parameter.controls.minimum.value).toBe(1900);
    expect(parameter.controls.maximum.value).toBe(2100);
    const minimum: HTMLInputElement = fixture.nativeElement.querySelector('#parameter-min-0');
    const maximum: HTMLInputElement = fixture.nativeElement.querySelector('#parameter-max-0');
    expect(minimum.type).toBe('number');
    expect(minimum.min).toBe('1');
    expect(minimum.max).toBe('9999');
    expect(minimum.step).toBe('1');
    expect(maximum.required).toBe(true);
    expect(fixture.nativeElement.textContent).toContain('Minimum year');
    expect(fixture.nativeElement.textContent).toContain('Maximum year');
    expect(fixture.nativeElement.querySelector('#parameter-pattern-0')).toBeNull();
    expect(fixture.nativeElement.querySelector('#parameter-length-0')).toBeNull();
    parameter.controls.type.setValue('YEAR_MONTH');
    admin.changeType(0);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#parameter-pattern-0')).toBeNull();
    expect(fixture.nativeElement.querySelector('#parameter-length-0')).toBeNull();
    parameter.controls.type.setValue('NUMERIC');
    admin.changeType(0);
    expect(parameter.controls.minimum.value).toBeNull();
    expect(parameter.controls.maximum.value).toBeNull();
  });

  it('preserves query definitions and shows field errors after server validation failure', async () => {
    prepareQuery();
    const saving = admin.createQuery();
    http.expectOne('/api/admin/queries').flush({ message: 'Please correct the definition', errors: { parameters: 'Names must match SQL' } },
      { status: 400, statusText: 'Bad Request' });
    await saving;
    fixture.detectChanges();
    expect(admin.parameters.length).toBe(1);
    expect(admin.form.controls.title.value).toBe('VIP clients');
    expect(fixture.nativeElement.querySelector('[role="alert"]').textContent).toContain('Names must match SQL');
  });

  it('blocks incomplete creation and emits a session-expiry notification for unauthorized requests', async () => {
    await admin.createQuery();
    http.expectNone('/api/admin/queries');
    let expired = false;
    admin.sessionExpired.subscribe(() => expired = true);
    const loading = admin.selectRole(9);
    http.expectOne('/api/admin/roles/9/queries').flush({}, { status: 401, statusText: 'Unauthorized' });
    await loading;
    expect(expired).toBe(true);
    expect(admin.assignmentsLoaded()).toBe(false);
  });
});
