import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { FormArray, FormBuilder, FormControl, FormGroup, ReactiveFormsModule, Validators, type ValidatorFn } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { firstValueFrom } from 'rxjs';
import type { Parameter, QueryCard, QueryResult } from './app';
import { ScheduleEditor, cronDescription, scheduleFields, scheduleForm, scheduleValues } from './schedule';
import { choiceValuesValidator, defaultYearMaximum, defaultYearMinimum, isChoice, isRange, parameterValueValidator, supportsMaxLength, supportsPattern } from './parameters';
import type { ParameterType } from './parameters';
import { ParameterInput } from './parameter-input';
import { ColorSelect } from './color-select';

export interface QueryColor { id: number; rbg: string; vividColor: boolean }
export interface ParameterTypeOption { type: ParameterType; caption: string }
export interface RoleQueryAccess { queryId: number; addedBy: string; addedAt: string }
export interface RoleQueryAccessHistory extends RoleQueryAccess {
  id: number; removedBy: string | null; removedAt: string | null;
}

export interface AdminCatalog {
  users: { id: number; username: string; enabled: boolean; admin: boolean; maintainer?: boolean }[];
  roles: { id: number; name: string; role: 'QUERY USER'; teamId: number; teamName: string; enabled: boolean }[];
  databases: { id: number; title: string; enabled: boolean; teamId: number }[];
  queries: { id: number; databaseId: number; databaseTitle: string; title: string; enabled: boolean; colorId?: number | null }[];
  queryColors?: QueryColor[];
  parameterTypes: ParameterTypeOption[];
}

export interface QueryDetails {
  id: number;
  enabled: boolean;
  assignedRoles: number;
  definition: Omit<QueryCard, 'id' | 'parameters' | 'actions' | 'queryColor'> & {
    actions?: QueryCard['actions'];
    databaseId: number; sql: string; previewLimit: number; emailTo: string | null; emailSubject: string | null;
    emailCc?: string | null; emailBody?: string | null;
    colorId?: number | null;
    attachmentType?: 'CSV' | 'XLSX';
    roleIds?: number[];
    parameters: Omit<Parameter, 'id'>[];
  };
}

const emailList: ValidatorFn = control => {
  const value: string = control.value ?? '';
  if (/[\u0000-\u001f\u007f]/.test(value)) return { emailList: true };
  if (!value.trim()) return null;
  return value.split(',').every(entry => {
    const address = entry.trim();
    return /^[^\s@,;<>\"]+@[^\s@,;<>\"]+\.[^\s@,;<>\"]+$/.test(address)
      && Validators.email(new FormControl(address)) === null;
  }) ? null : { emailList: true };
};

const scheduledRecipients: ValidatorFn = control => control.get('scheduled')?.value
  && !control.get('emailTo')?.value?.trim() ? { emailToRequired: true } : null;

function sqlParameterNames(sql: string): Set<string> {
  const names = new Set<string>();
  let index = 0;
  while (index < sql.length) {
    const current = sql[index];
    const next = sql[index + 1];
    if (current === '-' && next === '-') {
      index += 2;
      while (index < sql.length && sql[index] !== '\n' && sql[index] !== '\r') index++;
    } else if (current === '/' && next === '*') {
      index += 2;
      let depth = 1;
      while (index < sql.length && depth) {
        if (sql[index] === '/' && sql[index + 1] === '*') { depth++; index += 2; }
        else if (sql[index] === '*' && sql[index + 1] === '/') { depth--; index += 2; }
        else index++;
      }
    } else if (current === '#') {
      index++;
      while (index < sql.length && sql[index] !== '\n' && sql[index] !== '\r') index++;
    } else if (current === "'" || current === '"' || current === '`' || current === '[') {
      const closing = current === '[' ? ']' : current;
      index++;
      while (index < sql.length) {
        if (sql[index] === '\\' && closing !== ']') index += 2;
        else if (sql[index] === closing && sql[index + 1] === closing) index += 2;
        else if (sql[index++] === closing) break;
      }
    } else if (current === '$') {
      const delimiter = /^\$(?:[A-Za-z_][A-Za-z0-9_]*)?\$/.exec(sql.slice(index))?.[0];
      if (delimiter) {
        const end = sql.indexOf(delimiter, index + delimiter.length);
        index = end < 0 ? sql.length : end + delimiter.length;
      } else index++;
    } else if ((current === ':' || current === '&') && !(current === ':' && (next === ':' || sql[index - 1] === ':'))) {
      if (next === '{') {
        const end = sql.indexOf('}', index + 2);
        const name = end < 0 ? '' : sql.slice(index + 2, end);
        if (/^[A-Za-z][A-Za-z0-9_]*$/.test(name)) names.add(name);
        index = end < 0 ? sql.length : end + 1;
      } else if (/[A-Za-z]/.test(next ?? '')) {
        const start = ++index;
        while (index < sql.length && /[A-Za-z0-9_]/.test(sql[index])) index++;
        names.add(sql.slice(start, index));
      } else index++;
    } else index++;
  }
  return names;
}

function parameterBindingNames(name: string, type: ParameterType): string[] {
  if (type === 'YEAR_MONTH') return [`${name}_year`, `${name}_month`];
  if (type === 'YEAR_MONTH_RANGE') return [`${name}_from_year`, `${name}_from_month`, `${name}_to_year`, `${name}_to_month`];
  return isRange(type) ? [`${name}_from`, `${name}_to`] : [name];
}

const wholeYearBound: ValidatorFn = control => control.value == null || Number.isInteger(control.value)
  ? null : { wholeYear: true };

function parameterForm() {
  return new FormGroup({
    name: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.pattern(/^[A-Za-z][A-Za-z0-9_]{0,99}$/)] }),
    label: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(200)] }),
    type: new FormControl<Parameter['type']>('STRING', { nonNullable: true }),
    required: new FormControl(true, { nonNullable: true }),
    pattern: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(200)] }),
    maxLength: new FormControl<number | null>(null, [Validators.min(1), Validators.max(4096)]),
    minimum: new FormControl<number | null>(null),
    maximum: new FormControl<number | null>(null),
    optionValues: new FormControl('', { nonNullable: true })
  });
}

@Component({ selector: 'app-admin', imports: [ReactiveFormsModule, ScheduleEditor, ParameterInput, ColorSelect, DatePipe], templateUrl: './admin.html' })
export class Admin implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly fb = inject(FormBuilder).nonNullable;
  readonly mode = input.required<'access' | 'create'>();
  readonly maintainerMode = input(false);
  readonly catalogChanged = output<void>();
  readonly sessionExpired = output<void>();
  readonly catalog = signal<AdminCatalog>({ users: [], roles: [], databases: [], queries: [], parameterTypes: [] });
  readonly soleMaintainerDatabase = computed(() => this.maintainerMode() && this.catalog().databases.length === 1
    ? this.catalog().databases[0] : null);
  readonly queryColors = computed(() => this.catalog().queryColors ?? []);
  readonly rolesForSelectedDatabase = computed(() => {
    const database = this.catalog().databases.find(item => item.id === this.form.controls.databaseId.value);
    return database ? this.catalog().roles.filter(role => role.teamId === database.teamId) : [];
  });
  readonly busy = signal(false);
  readonly loaded = signal(false);
  readonly error = signal('');
  readonly message = signal('');
  readonly previewing = signal(false);
  readonly previewResult = signal<QueryResult | null>(null);
  readonly previewError = signal('');
  readonly previewTitle = signal('');
  readonly previewParameters = signal<Parameter[]>([]);
  readonly previewFieldErrors = signal<Record<string, string>>({});
  previewForm = new FormGroup<Record<string, FormControl<string | boolean>>>({});
  private previewDefinition: QueryDetails['definition'] | null = null;
  readonly validationErrors = signal<[string, string][]>([]);
  readonly selectedRole = signal<number | null>(null);
  readonly selectedRoleEnabled = computed(() => this.catalog().roles.find(role => role.id === this.selectedRole())?.enabled ?? false);
  readonly assigned = signal<number[]>([]);
  readonly selectedRoleIds = signal<number[]>([]);
  readonly accessRows = signal<RoleQueryAccess[]>([]);
  readonly accessHistory = signal<RoleQueryAccessHistory[] | null>(null);
  readonly accessHistoryTitle = signal('');
  readonly assignmentsLoaded = signal(false);
  readonly editingQuery = signal<QueryDetails | null>(null);
  readonly missingSavedSchedule = computed(() => {
    const definition = this.editingQuery()?.definition;
    return !!definition?.scheduled && !definition.schedule && !definition.cronSchedule?.trim();
  });
  readonly legacyCron = signal('');
  readonly cronDescription = cronDescription;
  readonly scheduleForm = scheduleForm();
  readonly types = computed(() => this.catalog().parameterTypes);
  readonly isChoice = isChoice;
  readonly isRange = isRange;
  readonly supportsPattern = supportsPattern;
  readonly supportsMaxLength = supportsMaxLength;
  readonly parameters = new FormArray<ReturnType<typeof parameterForm>>([]);
  private readonly previousParameterTypes = new WeakMap<ReturnType<typeof parameterForm>, Parameter['type']>();
  readonly form = this.fb.group({
    databaseId: new FormControl<number | null>(null, Validators.required),
    title: ['', [Validators.required, Validators.maxLength(200)]],
    colorId: new FormControl<number | null>(null, Validators.required),
    description: ['', Validators.maxLength(10000)],
    sql: ['', [Validators.required, Validators.maxLength(100000)]],
    scheduled: false,
    attachmentType: new FormControl<'CSV' | 'XLSX'>('XLSX', { nonNullable: true, validators: [Validators.required] }),
    previewLimit: [10000, [Validators.required, Validators.min(1), Validators.max(20000)]],
    emailTo: ['', [Validators.maxLength(200), emailList]],
    emailCc: ['', [Validators.maxLength(200), emailList]],
    emailBody: ['', Validators.maxLength(1000)],
    emailSubject: ['', Validators.maxLength(200)],
    parameters: this.parameters
  }, { validators: scheduledRecipients });

  parameterUsageIssues(): { missing: string[]; undefined: string[] } {
    const sqlNames = sqlParameterNames(this.form.controls.sql.value);
    const definitionNames = new Set(this.parameters.controls.flatMap(parameter => {
      const name = parameter.controls.name.value;
      return /^[A-Za-z][A-Za-z0-9_]{0,99}$/.test(name)
        ? parameterBindingNames(name, parameter.controls.type.value) : [];
    }));
    return {
      missing: [...definitionNames].filter(name => !sqlNames.has(name)).map(name => `:${name}`),
      undefined: [...sqlNames].filter(name => !definitionNames.has(name)).map(name => `:${name}`)
    };
  }

  constructor() {
    this.form.valueChanges.pipe(takeUntilDestroyed()).subscribe(() => this.closePreview());
    this.form.controls.databaseId.valueChanges.pipe(takeUntilDestroyed()).subscribe(() => {
      if (!this.editingQuery() && !this.form.controls.colorId.dirty) this.suggestQueryColor();
    });
  }

  suggestQueryColor(): void {
    const colors = this.queryColors().filter(color => color.vividColor);
    const suggested = colors.length ? colors[Math.floor(Math.random() * colors.length)] : null;
    this.form.controls.colorId.setValue(suggested?.id ?? null, { emitEvent: false });
  }

  ngOnInit(): void { void this.load(); }

  async load(): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true);
    this.clearMessages();
    try {
      this.catalog.set(await firstValueFrom(this.http.get<AdminCatalog>('/api/admin/catalog')));
      this.selectSoleMaintainerDatabaseIfEmpty();
      if (!this.editingQuery() && !this.form.controls.colorId.dirty) this.suggestQueryColor();
      this.loaded.set(true);
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  async selectRole(id: number): Promise<void> {
    if (this.busy()) return;
    this.selectedRole.set(id || null);
    this.assignmentsLoaded.set(false);
    this.assigned.set([]);
    this.accessRows.set([]);
    this.accessHistory.set(null);
    this.clearMessages();
    if (!id) return;
    this.busy.set(true);
    try {
      const rows = await firstValueFrom(this.http.get<RoleQueryAccess[]>(`/api/admin/roles/${id}/queries`));
      this.accessRows.set(rows);
      this.assigned.set(rows.map(row => row.queryId));
      this.assignmentsLoaded.set(true);
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  async toggleAssignment(queryId: number, checkbox: HTMLInputElement): Promise<void> {
    const roleId = this.selectedRole();
    const grant = checkbox.checked;
    const query = this.catalog().queries.find(query => query.id === queryId);
    if (!roleId || this.busy() || !this.assignmentsLoaded() || (grant && (!query?.enabled || !this.selectedRoleEnabled()))) {
      checkbox.checked = this.assigned().includes(queryId);
      return;
    }
    this.busy.set(true);
    this.clearMessages();
    try {
      const url = `/api/admin/roles/${roleId}/queries/${queryId}`;
      await firstValueFrom(grant ? this.http.put<void>(url, null) : this.http.delete<void>(url));
      const rows = await firstValueFrom(this.http.get<RoleQueryAccess[]>(`/api/admin/roles/${roleId}/queries`));
      this.accessRows.set(rows);
      this.assigned.set(rows.map(row => row.queryId));
      this.message.set(grant ? 'Query assigned.' : 'Query access removed.');
      this.catalogChanged.emit();
    } catch (error) { this.showError(error); }
    finally {
      checkbox.checked = this.assigned().includes(queryId);
      this.busy.set(false);
    }
  }

  async showAccessHistory(queryId: number): Promise<void> {
    const roleId = this.selectedRole();
    if (!roleId || this.busy()) return;
    const query = this.catalog().queries.find(item => item.id === queryId);
    this.accessHistoryTitle.set(`${query?.databaseTitle ?? 'Database'} / ${query?.title ?? 'Query'} history`);
    this.accessHistory.set(null);
    this.clearMessages();
    this.busy.set(true);
    try {
      this.accessHistory.set(await firstValueFrom(this.http.get<RoleQueryAccessHistory[]>(
        `/api/admin/roles/${roleId}/queries/${queryId}/history`)));
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  closeAccessHistory(): void { this.accessHistory.set(null); }

  activeAccess(queryId: number): RoleQueryAccess | undefined {
    return this.accessRows().find(row => row.queryId === queryId);
  }

  addParameter(): void {
    if (!this.busy() && !this.form.controls.scheduled.value && this.parameters.length < 100) {
      this.parameters.push(parameterForm());
      this.syncSchedulingControl();
    }
  }

  removeParameter(index: number): void {
    if (!this.busy()) {
      this.parameters.removeAt(index);
      this.syncSchedulingControl();
    }
  }

  private syncSchedulingControl(): void {
    const scheduled = this.form.controls.scheduled;
    const shouldDisable = this.maintainerMode() && !!this.editingQuery() && this.parameters.length > 0;
    if (shouldDisable && scheduled.enabled) scheduled.disable({ emitEvent: false });
    else if (!shouldDisable && scheduled.disabled) scheduled.enable({ emitEvent: false });
  }

  replaceLegacySchedule(): void {
    if (this.busy()) return;
    this.legacyCron.set('');
    this.scheduleForm.markAsDirty();
  }

  changeType(index: number): void {
    const form = this.parameters.at(index);
    const controls = form.controls;
    const type = controls.type.value;
    const previousType = this.previousParameterTypes.get(form);
    if (type === 'YEAR') {
      controls.minimum.setValidators([Validators.required, Validators.min(1), Validators.max(9999), wholeYearBound]);
      controls.maximum.setValidators([Validators.required, Validators.min(1), Validators.max(9999), wholeYearBound]);
      if (previousType && previousType !== 'YEAR') controls.minimum.setValue(defaultYearMinimum);
      else if (controls.minimum.value == null || !Number.isInteger(controls.minimum.value)
          || controls.minimum.value < 1 || controls.minimum.value > 9999)
        controls.minimum.setValue(defaultYearMinimum);
      if (previousType && previousType !== 'YEAR') controls.maximum.setValue(defaultYearMaximum);
      else if (controls.maximum.value == null || !Number.isInteger(controls.maximum.value)
          || controls.maximum.value < 1 || controls.maximum.value > 9999)
        controls.maximum.setValue(defaultYearMaximum);
    } else {
      controls.minimum.clearValidators();
      controls.maximum.clearValidators();
      if (type !== 'NUMERIC' || previousType === 'YEAR') { controls.minimum.reset(); controls.maximum.reset(); }
    }
    controls.minimum.updateValueAndValidity({ emitEvent: false });
    controls.maximum.updateValueAndValidity({ emitEvent: false });
    if (!supportsPattern(controls.type.value) || controls.type.value === 'BOOLEAN') controls.pattern.reset();
    if (!supportsMaxLength(controls.type.value)) controls.maxLength.reset();
    controls.optionValues.setValidators(isChoice(controls.type.value)
      ? [Validators.required, choiceValuesValidator(controls.type.value)] : []);
    if (!isChoice(controls.type.value)) controls.optionValues.reset();
    controls.optionValues.updateValueAndValidity({ emitEvent: false });
    this.previousParameterTypes.set(form, type);
  }

  async selectQuery(id: number): Promise<void> {
    if (this.busy()) return;
    this.clearMessages();
    if (!id) {
      this.editingQuery.set(null);
      this.selectedRoleIds.set([]);
      this.parameters.clear();
      this.form.reset();
      this.selectSoleMaintainerDatabaseIfEmpty();
      this.syncSchedulingControl();
      this.scheduleForm.reset();
      this.legacyCron.set('');
      return;
    }
    this.busy.set(true);
    try {
      const details = await firstValueFrom(this.http.get<QueryDetails>(`/api/admin/queries/${id}`));
      this.editingQuery.set(details);
      this.selectedRoleIds.set(details.definition.roleIds ?? []);
      this.parameters.clear();
      this.form.reset();
      this.scheduleForm.reset();
      this.legacyCron.set(details.definition.schedule ? '' : details.definition.cronSchedule?.trim() ?? '');
      this.form.patchValue({ ...details.definition, parameters: [],
        colorId: details.definition.colorId ?? this.queryColors()[0]?.id ?? null,
        attachmentType: details.definition.attachmentType ?? 'XLSX',
        emailTo: details.definition.emailTo ?? '', emailSubject: details.definition.emailSubject ?? '',
        emailCc: details.definition.emailCc ?? '', emailBody: details.definition.emailBody ?? '' });
      for (const field of scheduleFields) {
        const value = details.definition.schedule?.[field.key];
        if (!value) continue;
        let values = scheduleValues(field.key, value);
        if (field.key === 'minute' && (value.mode === 'VALUES' || value.mode === 'RANGE')
            && values.some(minute => !field.options.some(option => option.value === minute))) {
          values = [];
          this.error.set('This schedule uses minute values outside 5-minute increments. Select replacement minutes before saving.');
        }
        this.scheduleForm.controls[field.key].patchValue({ ...value,
          mode: value.mode === 'RANGE' || value.mode === 'LAST_DAY' ? 'VALUES' : value.mode,
          values,
          lastDay: value.mode === 'LAST_DAY' || value.lastDay === true });
      }
      for (const parameter of details.definition.parameters) {
        const control = parameterForm();
        control.patchValue({ ...parameter, pattern: parameter.pattern ?? '', optionValues: parameter.optionValues ?? '' });
        this.parameters.push(control);
        this.changeType(this.parameters.length - 1);
      }
      this.syncSchedulingControl();
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  cloneQuery(): void {
    const source = this.editingQuery();
    if (!source || this.busy()) return;
    const fields = this.form.getRawValue();
    const parameterValues = this.parameters.getRawValue();
    this.clearMessages();
    this.editingQuery.set(null);
    this.selectedRoleIds.set([]);
    this.form.reset({ parameters: parameterValues }, { emitEvent: false });
    this.scheduleForm.reset();
    this.legacyCron.set('');
    this.form.patchValue({
      databaseId: fields.databaseId,
      title: `${fields.title.slice(0, 193)} (copy)`,
      colorId: fields.colorId,
      description: fields.description,
      sql: fields.sql,
      scheduled: false,
      attachmentType: fields.attachmentType,
      previewLimit: fields.previewLimit,
      emailTo: '',
      emailCc: '',
      emailBody: '',
      emailSubject: ''
    }, { emitEvent: false });
    this.syncSchedulingControl();
    this.form.markAsDirty();
    this.parameters.markAsDirty();
    this.message.set(`Draft copied from query #${source.id}. Save it to create a new query.`);
  }

  private selectSoleMaintainerDatabaseIfEmpty(): void {
    const database = this.soleMaintainerDatabase();
    if (!database || this.form.controls.databaseId.value != null) return;
    this.form.controls.databaseId.setValue(database.id, { emitEvent: false });
    if (!this.editingQuery()) this.suggestQueryColor();
  }

  async setQueryEnabled(enabled: boolean): Promise<void> {
    const query = this.editingQuery();
    if (!query || this.busy() || (!enabled && query.assignedRoles > 0)) return;
    this.clearMessages();
    this.busy.set(true);
    try {
      await firstValueFrom(this.http.put<void>(`/api/admin/queries/${query.id}/enabled`, { enabled }));
      this.editingQuery.set({ ...query, enabled });
      const databaseEnabled = this.catalog().databases.find(database => database.id === query.definition.databaseId)?.enabled ?? false;
      this.catalog.update(catalog => ({ ...catalog, queries: catalog.queries.map(item => item.id === query.id
        ? { ...item, enabled: enabled && databaseEnabled } : item) }));
      this.message.set(enabled ? 'Query enabled.' : 'Query disabled.');
      this.catalogChanged.emit();
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  async createQuery(): Promise<void> {
    if (this.busy()) return;
    this.clearMessages();
    this.form.markAllAsTouched();
    const customSchedule = this.form.controls.scheduled.value && !this.legacyCron();
    if (customSchedule) this.scheduleForm.markAllAsTouched();
    if (this.form.invalid || (customSchedule && this.scheduleForm.invalid)) {
      this.error.set('Complete the required fields and correct invalid values.'); return;
    }
    this.busy.set(true);
    const fields = this.form.getRawValue();
    const definition = { ...fields, roleIds: this.selectedRoleIds(),
      cronSchedule: fields.scheduled && this.legacyCron() ? this.legacyCron() : null,
      schedule: customSchedule ? this.scheduleForm.getRawValue() : null };
    const editing = this.editingQuery();
    try {
      let id: number;
      if (editing) {
        await firstValueFrom(this.http.put<void>(`/api/admin/queries/${editing.id}`, definition));
        id = editing.id;
      } else {
        id = (await firstValueFrom(this.http.post<{ id: number }>('/api/admin/queries', definition))).id;
      }
      const database = this.catalog().databases.find(item => item.id === definition.databaseId);
      this.catalog.update(catalog => ({ ...catalog, queries: [...catalog.queries.filter(query => query.id !== id), {
        id, databaseId: definition.databaseId!, databaseTitle: database?.title ?? '', title: definition.title,
        enabled: editing?.enabled ?? true, colorId: definition.colorId
      }] }));
      if (editing) {
        this.editingQuery.set({ ...editing, assignedRoles: definition.roleIds.length,
          definition: { ...definition, databaseId: definition.databaseId! } });
        this.legacyCron.set(definition.schedule ? '' : definition.cronSchedule ?? '');
        this.form.markAsPristine();
        this.scheduleForm.markAsPristine();
        this.message.set(`Query #${id} updated. Role access selections were saved.`);
      } else {
        this.parameters.clear();
        this.selectedRoleIds.set([]);
        this.form.reset();
        this.selectSoleMaintainerDatabaseIfEmpty();
        this.syncSchedulingControl();
        this.scheduleForm.reset();
        this.legacyCron.set('');
        this.message.set(`Query #${id} created with access for ${definition.roleIds.length} selected role(s).`);
      }
      this.catalogChanged.emit();
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); }
  }

  toggleSelectedRole(roleId: number, checkbox: HTMLInputElement): void {
    const selected = this.selectedRoleIds();
    if (this.busy() || (!checkbox.checked && !selected.includes(roleId))) return;
    this.selectedRoleIds.set(checkbox.checked
      ? [...new Set([...selected, roleId])]
      : selected.filter(id => id !== roleId));
  }

  async preview(): Promise<void> {
    if (this.busy() || !this.loaded()) return;
    this.clearMessages();
    this.closePreview();
    const controls = [this.form.controls.databaseId, this.form.controls.sql, this.form.controls.previewLimit, this.parameters];
    controls.forEach(control => control.markAllAsTouched());
    if (controls.some(control => control.invalid)) {
      this.error.set('Select a database, enter SQL, and correct the preview limit and parameter definitions.');
      return;
    }
    const definition = { ...this.form.getRawValue(), databaseId: this.form.controls.databaseId.value!,
      cronSchedule: null, schedule: null };
    this.busy.set(true);
    this.previewing.set(true);
    try {
      const parameters = await firstValueFrom(this.http.post<Parameter[]>('/api/admin/queries/preview/validate', definition));
      const fields: Record<string, FormControl<string | boolean>> = {};
      for (const parameter of parameters) {
        const validators = [parameterValueValidator(parameter.type, parameter.optionValues,
          parameter.minimum, parameter.maximum)];
        if (parameter.required && parameter.type !== 'BOOLEAN') validators.push(Validators.required);
        if (supportsMaxLength(parameter.type)) validators.push(Validators.maxLength(parameter.maxLength ?? 4096));
        if (parameter.type === 'NUMERIC' || parameter.type === 'YEAR') {
          if (parameter.minimum !== null) validators.push(Validators.min(parameter.minimum));
          if (parameter.maximum !== null) validators.push(Validators.max(parameter.maximum));
        }
        // Java regex constraints are checked on the server, not interpreted as JavaScript.
        fields[parameter.name] = new FormControl<string | boolean>(parameter.type === 'BOOLEAN' ? false : '',
          { nonNullable: true, validators });
      }
      this.previewForm = new FormGroup(fields);
      this.previewDefinition = definition;
      this.previewTitle.set(definition.title.trim() || 'Untitled query');
      this.previewParameters.set(parameters);
    } catch (error) { this.showError(error); }
    finally { this.busy.set(false); this.previewing.set(false); }
    if (this.previewDefinition && !this.previewParameters().length) await this.runPreview();
  }

  async runPreview(): Promise<void> {
    if (!this.previewDefinition || this.busy()) return;
    this.clearMessages();
    this.previewResult.set(null);
    this.previewError.set('');
    this.previewFieldErrors.set({});
    this.previewForm.markAllAsTouched();
    if (this.previewForm.invalid) { this.error.set('Please correct the preview parameter values.'); return; }
    const parameters = Object.fromEntries(Object.entries(this.previewForm.getRawValue())
      .map(([name, value]) => [name, String(value)]));
    this.busy.set(true);
    this.previewing.set(true);
    try {
      this.previewResult.set(await firstValueFrom(this.http.post<QueryResult>('/api/admin/queries/preview',
        { definition: this.previewDefinition, parameters })));
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.error?.executionError === true) {
        this.previewError.set(error.error.message ?? 'The query could not execute.');
      } else {
        if (error instanceof HttpErrorResponse) this.previewFieldErrors.set(error.error?.errors ?? {});
        this.showError(error);
      }
    } finally { this.busy.set(false); this.previewing.set(false); }
  }

  previewParameterError(name: string): string {
    if (this.previewFieldErrors()[name]) return this.previewFieldErrors()[name];
    const control = this.previewForm.controls[name];
    if (!control?.touched || !control.errors) return '';
    if (control.hasError('required')) return 'This parameter is required';
    if (control.hasError('min')) return `Minimum value is ${control.getError('min').min}`;
    if (control.hasError('max')) return `Maximum value is ${control.getError('max').max}`;
    if (control.hasError('parameterValue')) return control.getError('parameterValue');
    return 'Value is too long';
  }

  closePreview(): void {
    this.previewDefinition = null;
    this.previewParameters.set([]);
    this.previewResult.set(null);
    this.previewError.set('');
    this.previewFieldErrors.set({});
  }

  private clearMessages(): void { this.error.set(''); this.message.set(''); this.validationErrors.set([]); }

  private showError(error: unknown): void {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 401) { this.sessionExpired.emit(); return; }
      this.validationErrors.set(Object.entries(error.error?.errors ?? {}));
      this.error.set(error.error?.message ?? error.error?.detail ?? (error.status === 403
        ? 'Administrator or assigned maintainer access is required. Sign in again if your permissions changed.' : 'Unable to save or load administration data. Please try again.'));
    } else { this.error.set('Unable to complete the request. Please try again.'); }
  }
}