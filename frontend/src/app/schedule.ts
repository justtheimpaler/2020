import { ChangeDetectorRef, Component, effect, inject, input } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import cronstrue from 'cronstrue';

export type ScheduleMode = 'ALL' | 'VALUES' | 'RANGE' | 'EVERY' | 'LAST_DAY';
export interface ScheduleField {
  mode: ScheduleMode;
  values: number[] | null;
  from: number | null;
  to: number | null;
  every: number | null;
  lastDay?: boolean | null;
}
export interface QuerySchedule {
  dayOfMonth: ScheduleField;
  hour: ScheduleField;
  minute: ScheduleField;
  weekday: ScheduleField;
  month: ScheduleField;
}

const weekdays = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'];
const months = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];
export const scheduleFields = [
  { key: 'dayOfMonth', label: 'Day of the month', min: 1, max: 31, periodic: false, columns: 3 },
  { key: 'hour', label: 'Hour', min: 0, max: 23, periodic: true, columns: 4 },
  { key: 'minute', label: 'Minute', min: 0, max: 59, periodic: true, columns: 4 },
  { key: 'weekday', label: 'Weekday', min: 1, max: 7, periodic: false, columns: 1 },
  { key: 'month', label: 'Month', min: 1, max: 12, periodic: false, columns: 1 }
].map(field => {
  const options = Array.from({ length: field.max - field.min + 1 }, (_, index) => {
    const value = index + field.min;
    return { value, label: field.key === 'weekday' ? weekdays[index] : field.key === 'month' ? months[index]
      : field.periodic ? String(value).padStart(2, '0') : String(value) };
  }).filter(option => field.key !== 'minute' || option.value % 5 === 0);
  return { ...field, key: field.key as keyof QuerySchedule, options,
    columnFirst: ['dayOfMonth', 'month', 'hour', 'minute'].includes(field.key), rows: Math.ceil(options.length / field.columns) };
});

function fieldForm(min: number, max: number, periodic: boolean, selected?: number, options: { step?: number; lastDay?: boolean } = {}) {
  const group = new FormGroup({
    mode: new FormControl<ScheduleMode>(selected === undefined ? 'ALL' : 'VALUES', { nonNullable: true }),
    values: new FormControl<number[]>(selected === undefined ? [] : [selected], { nonNullable: true }),
    from: new FormControl<number | null>(min),
    to: new FormControl<number | null>(max),
    every: new FormControl<number | null>(1),
    lastDay: new FormControl(false, { nonNullable: true })
  });
  group.setValidators(() => {
    const { mode, values, every, lastDay } = group.getRawValue();
    const inBounds = (value: number | null): value is number => value !== null && Number.isInteger(value) && value >= min && value <= max;
    if (lastDay && !options.lastDay) return { schedule: true };
    const valid = mode === 'ALL' || (mode === 'LAST_DAY' && options.lastDay)
      || (mode === 'VALUES' && (values.length > 0 || lastDay) && values.every(value => inBounds(value) && value % (options.step ?? 1) === 0))
      || (mode === 'EVERY' && periodic && every !== null && Number.isInteger(every) && every >= 1 && every <= max - min + 1);
    return valid ? null : { schedule: true };
  });
  return group;
}

export function scheduleForm() {
  return new FormGroup({
    dayOfMonth: fieldForm(1, 31, false, undefined, { lastDay: true }), hour: fieldForm(0, 23, true, 8),
    minute: fieldForm(0, 59, true, 0, { step: 5 }),
    weekday: fieldForm(1, 7, false), month: fieldForm(1, 12, false)
  });
}

export function scheduleValues(key: keyof QuerySchedule, field: ScheduleField): number[] {
  if (field.mode === 'LAST_DAY') return [];
  if (field.mode !== 'RANGE') return field.values ?? [];
  const bounds = scheduleFields.find(definition => definition.key === key)!;
  const { from, to } = field;
  return from != null && to != null && Number.isInteger(from) && Number.isInteger(to)
    && from >= bounds.min && to <= bounds.max && from <= to
    ? Array.from({ length: to - from + 1 }, (_, index) => from + index) : [];
}

export function scheduleSummary(schedule: QuerySchedule): string {
  return scheduleFields.map(field => {
    const value = schedule[field.key];
    const label = (n: number | null) => field.options.find(option => option.value === n)?.label
      ?? (field.key === 'minute' && n !== null && Number.isInteger(n) && n >= 0 && n <= 59 ? String(n).padStart(2, '0') : '?');
    const selection = value?.mode === 'ALL' ? 'every' : value?.mode === 'EVERY' ? `every ${value.every} (from 0)`
      : value?.mode === 'LAST_DAY' ? 'last day of the month'
      : value?.mode === 'RANGE' ? `${label(value.from)}–${label(value.to)}`
      : [...(value?.values?.map(label) ?? []), ...(value?.lastDay ? ['last day of the month'] : [])].join(', ') || '?';
    return `${field.label}: ${selection}`;
  }).join(' · ');
}

export function cronDescription(cron: string): string {
  try {
    if (![6, 7].includes(cron.trim().split(/\s+/).length)) return 'Invalid or unsupported cron schedule';
    return cronstrue.toString(cron.trim(), { locale: 'en', use24HourTimeFormat: true, dayOfWeekStartIndexZero: false });
  } catch { return 'Invalid or unsupported cron schedule'; }
}

export function scheduleDescription(schedule: QuerySchedule): string {
  const cronField = (key: keyof QuerySchedule, units: number): string => {
    const field = schedule[key];
    switch (field.mode) {
      case 'ALL': return '*';
      case 'VALUES': return [...[...(field.values ?? [])].sort((a, b) => a - b).map(String), ...(field.lastDay ? ['L'] : [])].join(',');
      // The editor expands legacy ranges into checkbox values. Describe the same values here.
      case 'RANGE': return scheduleValues(key, field).join(',');
      case 'EVERY': return field.every === units ? '0' : `0/${field.every}`;
      case 'LAST_DAY': return 'L';
    }
  };
  const cron = `0 ${cronField('minute', 60)} ${cronField('hour', 24)} ${cronField('dayOfMonth', 31)} ${cronField('month', 12)} ?`;
  const description = cronDescription(cron);
  if (schedule.weekday.mode === 'ALL') return description;
  const selectedDays = weekdays.filter((_, index) => schedule.weekday.mode === 'VALUES'
    ? schedule.weekday.values?.includes(index + 1)
    : schedule.weekday.from != null && schedule.weekday.to != null && index + 1 >= schedule.weekday.from && index + 1 <= schedule.weekday.to);
  // Weekdays are a separate Quartz calendar: they restrict, rather than replace, the day-of-month rule.
  return `${description}, only on ${new Intl.ListFormat('en', { type: 'conjunction' }).format(selectedDays)}`;
}

@Component({
  selector: 'app-schedule-editor',
  imports: [ReactiveFormsModule],
  template: `
    @if (missingSavedSchedule()) {
      <p class="notice warning" id="missing-schedule-hint">No schedule is saved for this query. The controls below are an unsaved proposal. Automatic emails will not run until you save a valid schedule. Choose the desired values and select Save changes to configure it.</p>
    }
    <p class="field-hint" id="schedule-fields-hint">All five restrictions apply together. Days absent from a month are skipped. Hours use 00–23. Every N starts at 0 and resets each day (hours) or hour (minutes), not N units after saving.</p>
    <div class="admin-fields" aria-describedby="schedule-fields-hint">
      @for (field of fields; track field.key) {
        @let group = form().controls[field.key];
        <fieldset [formGroup]="group">
          <legend>{{ field.label }}</legend>
          <label [for]="'schedule-' + field.key + '-mode'">{{ field.label }} rule</label>
          <select [id]="'schedule-' + field.key + '-mode'" formControlName="mode">
            <option value="ALL">Every {{ field.label.toLowerCase() }}</option>
            <option value="VALUES">Select values</option>
            @if (field.periodic) { <option value="EVERY">Every N {{ field.key }}s</option> }
          </select>
          @switch (group.controls.mode.value) {
            @case ('VALUES') {
              <div [id]="'schedule-' + field.key + '-values'" role="group"
                [attr.aria-label]="field.label + ' values'"
                [attr.aria-describedby]="'schedule-' + field.key + '-hint'">
                <div class="schedule-values"
                  [style.gridTemplateColumns]="'repeat(' + field.columns + ', minmax(0, 1fr))'"
                  [style.gridAutoFlow]="field.columnFirst ? 'column' : 'row'"
                  [style.gridTemplateRows]="field.columnFirst ? 'repeat(' + field.rows + ', auto)' : null">
                  @for (option of field.options; track option.value) {
                    <label class="checkbox-label">
                      <input #choice type="checkbox" [id]="'schedule-' + field.key + '-value-' + option.value" [value]="option.value"
                        [checked]="group.controls.values.value.includes(option.value)" [disabled]="group.controls.values.disabled"
                        (change)="toggleValue(field.key, option.value, choice.checked)" (blur)="group.controls.values.markAsTouched()">
                      <span>{{ option.label }}</span>
                    </label>
                  }
                </div>
                @if (field.key === 'dayOfMonth') {
                  <label class="checkbox-label schedule-last-day">
                    <input id="schedule-dayOfMonth-last-day" type="checkbox" formControlName="lastDay">
                    <span>Last day of the month</span>
                  </label>
                }
              </div>
              <p class="field-hint" [id]="'schedule-' + field.key + '-hint'">{{ field.key === 'minute' ? 'Check one or more minutes in 5-minute increments (00–55).' : field.key === 'dayOfMonth' ? 'Check numbered days, the last day of the month, or both.' : 'Check one or more values.' }}</p>
            }
            @case ('EVERY') {
              <label [for]="'schedule-' + field.key + '-every'">Every N {{ field.key }}s</label>
              <input [id]="'schedule-' + field.key + '-every'" formControlName="every" type="number" min="1" [max]="field.max - field.min + 1" step="1">
            }
          }
          @if (group.invalid && group.touched) {
            <p class="field-error" role="alert">{{ field.key === 'minute' && group.controls.mode.value === 'VALUES'
              ? 'Select at least one minute in 5-minute increments (00–55).'
              : 'Select at least one value or a whole interval from 1 to ' + (field.max - field.min + 1) + ' where available.' }}</p>
          }
        </fieldset>
      }
    </div>
    <p id="schedule-summary" class="schedule-summary" role="status" aria-live="polite" aria-atomic="true">
      <strong>Schedule summary:</strong> {{ summary() }}. Times use the server's configured scheduling time zone.
    </p>
  `,
  styles: `
    .admin-fields { align-items: start; }
    .schedule-values { display: grid; gap: .2rem .5rem; margin-top: .5rem; }
    .schedule-values label { margin: 0; min-width: 0; cursor: pointer; }
    .schedule-values span { overflow-wrap: anywhere; }
    .schedule-last-day { margin: .25rem 0 0; }
  `
})
export class ScheduleEditor {
  private readonly changeDetector = inject(ChangeDetectorRef);
  readonly form = input.required<ReturnType<typeof scheduleForm>>();
  readonly missingSavedSchedule = input(false);
  readonly fields = scheduleFields;

  constructor() {
    effect(onCleanup => {
      const subscription = this.form().events.subscribe(() => this.changeDetector.markForCheck());
      onCleanup(() => subscription.unsubscribe());
    });
  }

  summary(): string {
    if (this.missingSavedSchedule() && this.form().pristine) return 'No schedule configured';
    return this.form().valid ? scheduleDescription(this.form().getRawValue()) : 'Complete the schedule to see its summary';
  }

  toggleValue(field: keyof QuerySchedule, value: number, checked: boolean): void {
    const control = this.form().controls[field].controls.values;
    if (control.disabled) return;
    control.setValue(checked ? [...new Set([...control.value, value])].sort((a, b) => a - b)
      : control.value.filter(selected => selected !== value));
    control.markAsDirty();
    control.markAsTouched();
  }
}