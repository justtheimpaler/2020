import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ScheduleEditor, cronDescription, scheduleDescription, scheduleFields, scheduleForm, scheduleSummary } from './schedule';

describe('Schedule options', () => {
  it('defaults to daily at 08:00 and describes all five restrictions', () => {
    const form = scheduleForm();
    expect(form.valid).toBe(true);
    expect(scheduleSummary(form.getRawValue())).toBe(
      'Day of the month: every · Hour: 08 · Minute: 00 · Weekday: every · Month: every');
  });

  it('uses named months and Monday-first weekdays when summarizing legacy ranges', () => {
    const form = scheduleForm();
    form.controls.weekday.patchValue({ mode: 'RANGE', from: 1, to: 5 });
    form.controls.month.patchValue({ mode: 'VALUES', values: [1, 12] });
    form.controls.hour.patchValue({ mode: 'EVERY', every: 3 });
    const summary = scheduleSummary(form.getRawValue());
    expect(summary).toContain('Weekday: Monday–Friday');
    expect(summary).toContain('Month: January, December');
    expect(summary).toContain('Hour: every 3 (from 0)');
    expect(scheduleFields.find(field => field.key === 'weekday')?.options.map(option => option.value)).toEqual([1, 2, 3, 4, 5, 6, 7]);
  });

  it('allows every whole periodic interval and rejects fractions and out-of-bounds intervals', () => {
    const form = scheduleForm();
    for (const [key, max] of [['hour', 24], ['minute', 60]] as const) {
      for (let every = 1; every <= max; every++) {
        form.controls[key].patchValue({ mode: 'EVERY', every });
        expect(form.controls[key].valid).toBe(true);
      }
      for (const every of [null, 0, -1, max + 1, 1.5]) {
        form.controls[key].patchValue({ mode: 'EVERY', every });
        expect(form.controls[key].invalid).toBe(true);
      }
    }
    form.controls.weekday.patchValue({ mode: 'EVERY', every: 2 });
    expect(form.controls.weekday.invalid).toBe(true);
  });

  it('validates selections and rejects retired range mode for every field', () => {
    const form = scheduleForm();
    for (const field of scheduleFields) {
      const group = form.controls[field.key];
      group.patchValue({ mode: 'VALUES', values: [] });
      expect(group.invalid).toBe(true);
      group.patchValue({ values: [field.min, field.options[field.options.length - 1].value] });
      expect(group.valid).toBe(true);
      group.patchValue({ values: [field.max + 1] });
      expect(group.invalid).toBe(true);
      group.patchValue({ mode: 'RANGE', from: field.min, to: field.min });
      expect(group.invalid).toBe(true);
      group.controls.mode.setValue('ALL');
      expect(group.valid).toBe(true);
    }
  });

  it('allows the last-day rule only for day of the month', () => {
    const form = scheduleForm();
    for (const field of scheduleFields) {
      const group = form.controls[field.key];
      group.controls.mode.setValue('LAST_DAY');
      expect(group.valid).toBe(field.key === 'dayOfMonth');
    }
  });

  it('accepts last day alone or with numbered days, only for the day-of-month field', () => {
    const form = scheduleForm();
    for (const field of scheduleFields) {
      const group = form.controls[field.key];
      group.patchValue({ mode: 'VALUES', values: [], lastDay: true });
      expect(group.valid).toBe(field.key === 'dayOfMonth');
      group.controls.values.setValue([field.min]);
      expect(group.valid).toBe(field.key === 'dayOfMonth');
    }
    form.controls.dayOfMonth.controls.values.setValue([32]);
    expect(form.controls.dayOfMonth.invalid).toBe(true);
  });

  it('only accepts multiples of five for selected minutes and still describes legacy minute values', () => {
    const form = scheduleForm();
    const minute = form.controls.minute;
    minute.patchValue({ mode: 'VALUES', values: [0, 5, 10, 15, 20, 25, 30, 35, 40, 45, 50, 55] });
    expect(minute.valid).toBe(true);
    for (const value of [-5, 1, 7, 59, 60, 2.5]) {
      minute.controls.values.setValue([0, value]);
      expect(minute.invalid).toBe(true);
    }
    minute.controls.values.setValue([7, 59]);
    expect(scheduleSummary(form.getRawValue())).toContain('Minute: 07, 59');
    minute.patchValue({ mode: 'RANGE', from: 1, to: 59 });
    expect(scheduleSummary(form.getRawValue())).toContain('Minute: 01–59');
  });
});

describe('English schedule summaries', () => {
  it('describes the default daily schedule in 24-hour time', () => {
    expect(scheduleDescription(scheduleForm().getRawValue())).toBe('At 08:00');
  });

  it.each([
    ['dayOfMonth', 1, 3], ['hour', 8, 10], ['minute', 15, 15], ['weekday', 1, 5], ['month', 1, 3]
  ] as const)('uses the same summary for a stored %s range and its editor checkbox selections', (key, from, to) => {
    const stored = scheduleForm().getRawValue();
    stored[key] = { ...stored[key], mode: 'RANGE', values: [], from, to };
    const edited = { ...stored, [key]: { ...stored[key], mode: 'VALUES' as const,
      values: Array.from({ length: to - from + 1 }, (_, index) => from + index) } };
    expect(scheduleDescription(stored)).toBe(scheduleDescription(edited));
  });

  it('describes the last day of the month while retaining month and weekday restrictions', () => {
    const form = scheduleForm();
    form.controls.dayOfMonth.controls.mode.setValue('LAST_DAY');
    form.controls.month.patchValue({ mode: 'VALUES', values: [2] });
    form.controls.weekday.patchValue({ mode: 'VALUES', values: [1, 5] });
    const description = scheduleDescription(form.getRawValue());
    expect(description).toContain('At 08:00');
    expect(description).toContain('last day of the month');
    expect(description).toContain('February');
    expect(description).toContain('only on Monday and Friday');
    expect(scheduleSummary(form.getRawValue())).toContain('Day of the month: last day of the month');
  });

  it('describes last day as a selectable value, alone and combined with numbered days', () => {
    const form = scheduleForm();
    form.controls.dayOfMonth.patchValue({ mode: 'VALUES', values: [], lastDay: true });
    expect(scheduleDescription(form.getRawValue())).toContain('last day of the month');
    form.controls.dayOfMonth.controls.values.setValue([1, 15]);
    const description = scheduleDescription(form.getRawValue());
    expect(description).toContain('1');
    expect(description).toContain('15');
    expect(description).toContain('last day of the month');
    expect(scheduleSummary(form.getRawValue())).toContain('Day of the month: 1, 15, last day of the month');
  });

  it('includes selected dates, intervals, months, and intersecting ISO weekdays', () => {
    const form = scheduleForm();
    form.controls.dayOfMonth.patchValue({ mode: 'VALUES', values: [1, 15] });
    form.controls.hour.patchValue({ mode: 'EVERY', every: 3 });
    form.controls.minute.patchValue({ mode: 'VALUES', values: [0, 30] });
    form.controls.month.patchValue({ mode: 'VALUES', values: [1, 6] });
    form.controls.weekday.patchValue({ mode: 'VALUES', values: [1, 5] });
    const description = scheduleDescription(form.getRawValue());
    expect(description).toContain('0 and 30 minutes');
    expect(description).toContain('every 3 hours');
    expect(description).toContain('day 1 and 15');
    expect(description).toContain('January and June');
    expect(description).toContain(', only on Monday and Friday');
    expect(description).not.toContain(' or ');
  });

  it('handles every minute and full-field intervals without implying elapsed timers', () => {
    const form = scheduleForm();
    form.controls.hour.patchValue({ mode: 'ALL' });
    form.controls.minute.patchValue({ mode: 'EVERY', every: 5 });
    expect(scheduleDescription(form.getRawValue())).toBe('Every 5 minutes');
    form.controls.hour.patchValue({ mode: 'EVERY', every: 24 });
    form.controls.minute.patchValue({ mode: 'EVERY', every: 60 });
    expect(scheduleDescription(form.getRawValue())).toBe('At 00:00');
    form.controls.hour.patchValue({ mode: 'ALL' });
    form.controls.minute.patchValue({ mode: 'ALL' });
    expect(scheduleDescription(form.getRawValue())).toBe('Every minute');
  });

  it('describes legacy Quartz syntax, Sunday-based weekdays, and optional years', () => {
    expect(cronDescription('0 0 8 L * ?')).toContain('last day of the month');
    expect(cronDescription('0 0 8 ? * 1')).toContain('Sunday');
    expect(cronDescription('0 0 8 ? * 2')).toContain('Monday');
    expect(cronDescription('0 0 8 1 1 ? 2027')).toContain('2027');
    expect(cronDescription(' 0 0 8 * * ? ')).toBe('At 08:00');
    expect(cronDescription('not a cron')).toBe('Invalid or unsupported cron schedule');
    expect(cronDescription('0 8 * * *')).toBe('Invalid or unsupported cron schedule');
  });
});

describe('Schedule checkbox editor', () => {
  let fixture: ComponentFixture<ScheduleEditor>;
  let form: ReturnType<typeof scheduleForm>;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [ScheduleEditor] });
    fixture = TestBed.createComponent(ScheduleEditor);
    form = scheduleForm();
    for (const field of scheduleFields) form.controls[field.key].controls.mode.setValue('VALUES');
    fixture.componentRef.setInput('form', form);
    fixture.detectChanges();
  });

  it('shows only the available checkbox options with the specified column layouts', () => {
    for (const [key, count, columns] of [
      ['dayOfMonth', 31, 3], ['hour', 24, 4], ['minute', 12, 4], ['weekday', 7, 1], ['month', 12, 1]
    ] as const) {
      const list: HTMLElement = fixture.nativeElement.querySelector(`#schedule-${key}-values`);
      expect(list.getAttribute('role')).toBe('group');
      expect(list.getAttribute('aria-label')).toContain('values');
      const grid = list.querySelector<HTMLElement>('.schedule-values')!;
      expect(grid.style.gridTemplateColumns).toBe(`repeat(${columns}, minmax(0, 1fr))`);
      const columnFirst = ['dayOfMonth', 'month', 'hour', 'minute'].includes(key);
      expect(grid.style.gridAutoFlow).toBe(columnFirst ? 'column' : 'row');
      expect(grid.style.gridTemplateRows).toBe(columnFirst ? `repeat(${Math.ceil(count / columns)}, auto)` : '');
      const checkboxes = Array.from(grid.querySelectorAll<HTMLInputElement>('input[type="checkbox"]'));
      expect(checkboxes).toHaveLength(count);
      const min = key === 'hour' || key === 'minute' ? 0 : 1;
      expect(checkboxes.map(checkbox => Number(checkbox.value))).toEqual(
        Array.from({ length: count }, (_, index) => min + index * (key === 'minute' ? 5 : 1)));
      expect(list.querySelectorAll('label')).toHaveLength(count + (key === 'dayOfMonth' ? 1 : 0));
    }
    expect(Array.from(fixture.nativeElement.querySelectorAll('#schedule-minute-values span') as NodeListOf<HTMLElement>)
      .map(label => label.textContent)).toEqual(['00', '05', '10', '15', '20', '25', '30', '35', '40', '45', '50', '55']);
    expect(fixture.nativeElement.querySelector('#schedule-minute-value-59')).toBeNull();
    expect(fixture.nativeElement.querySelector('select[multiple]')).toBeNull();
  });

  it('places a live English summary immediately after the definition and updates it with edits', () => {
    form.reset();
    fixture.detectChanges();
    const summary: HTMLElement = fixture.nativeElement.querySelector('#schedule-summary');
    expect(summary.classList.contains('schedule-summary')).toBe(true);
    expect(summary.classList.contains('field-hint')).toBe(false);
    expect(summary.previousElementSibling?.classList.contains('admin-fields')).toBe(true);
    expect(summary.getAttribute('aria-live')).toBe('polite');
    expect(summary.textContent).toContain('At 08:00');
    expect(summary.textContent).toContain("server's configured scheduling time zone");
    form.controls.minute.controls.values.setValue([15]);
    fixture.detectChanges();
    expect(summary.textContent).toContain('At 08:15');
    form.controls.weekday.patchValue({ mode: 'VALUES', values: [1, 5] });
    fixture.detectChanges();
    expect(summary.textContent).toContain('only on Monday and Friday');
    form.controls.minute.controls.values.setValue([]);
    fixture.detectChanges();
    expect(summary.textContent).toContain('Complete the schedule to see its summary');
    expect(summary.textContent).not.toContain('At 08:15');
  });

  it('distinguishes an unconfigured saved query from an edited proposal and a saved schedule', () => {
    form.reset();
    fixture.componentRef.setInput('missingSavedSchedule', true);
    fixture.detectChanges();
    const summary: HTMLElement = fixture.nativeElement.querySelector('#schedule-summary');
    expect(summary.textContent).toContain('No schedule configured');
    expect(summary.textContent).not.toContain('At 08:00');
    expect(fixture.nativeElement.querySelector('#missing-schedule-hint').textContent).toContain('unsaved proposal');

    fixture.nativeElement.querySelector('#schedule-minute-value-0').click();
    fixture.nativeElement.querySelector('#schedule-minute-value-15').click();
    fixture.detectChanges();
    expect(form.dirty).toBe(true);
    expect(summary.textContent).toContain('At 08:15');
    expect(fixture.nativeElement.querySelector('#missing-schedule-hint')).not.toBeNull();

    fixture.componentRef.setInput('missingSavedSchedule', false);
    form.markAsPristine();
    fixture.detectChanges();
    expect(summary.textContent).toContain('At 08:15');
    expect(fixture.nativeElement.querySelector('#missing-schedule-hint')).toBeNull();
  });

  it('offers last day in the day checkbox list, not as a separate rule', () => {
    for (const field of scheduleFields) {
      const select: HTMLSelectElement = fixture.nativeElement.querySelector(`#schedule-${field.key}-mode`);
      expect(Array.from(select.options, option => option.value)).toEqual(
        field.periodic ? ['ALL', 'VALUES', 'EVERY'] : ['ALL', 'VALUES']);
    }
    const lastDay: HTMLInputElement = fixture.nativeElement.querySelector('#schedule-dayOfMonth-values input[formControlName="lastDay"]');
    expect(lastDay.type).toBe('checkbox');
    expect(lastDay.closest('label')?.textContent?.trim()).toBe('Last day of the month');
    expect(fixture.nativeElement.querySelectorAll('input[formControlName="lastDay"]')).toHaveLength(1);
    expect(fixture.nativeElement.querySelector('[formControlName="from"], [formControlName="to"]')).toBeNull();
    expect(fixture.nativeElement.textContent).not.toContain('Ranges include both ends');
  });

  it('checks last day alongside numeric choices and validates the remaining selection', () => {
    form.reset();
    const day = form.controls.dayOfMonth;
    day.patchValue({ mode: 'VALUES', values: [15] });
    fixture.detectChanges();
    const lastDay: HTMLInputElement = fixture.nativeElement.querySelector('#schedule-dayOfMonth-last-day');
    lastDay.click();
    fixture.detectChanges();
    expect(day.getRawValue()).toMatchObject({ mode: 'VALUES', values: [15], lastDay: true });
    expect(form.valid).toBe(true);
    expect(day.dirty).toBe(true);
    expect(fixture.nativeElement.querySelector('#schedule-summary').textContent).toContain('last day of the month');
    fixture.nativeElement.querySelector('#schedule-dayOfMonth-value-15').click();
    fixture.detectChanges();
    expect(day.controls.values.value).toEqual([]);
    expect(form.valid).toBe(true);
    lastDay.click();
    fixture.detectChanges();
    expect(day.invalid).toBe(true);
    expect(fixture.nativeElement.querySelector('#schedule-summary').textContent).toContain('Complete the schedule');
  });

  it('restores last-day selections, preserves them across rule changes, and resets them', () => {
    const day = form.controls.dayOfMonth;
    day.patchValue({ values: [15], lastDay: true });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#schedule-dayOfMonth-last-day').checked).toBe(true);
    day.controls.mode.setValue('ALL');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#schedule-dayOfMonth-last-day')).toBeNull();
    day.controls.mode.setValue('VALUES');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#schedule-dayOfMonth-last-day').checked).toBe(true);
    expect(fixture.nativeElement.querySelector('#schedule-dayOfMonth-value-15').checked).toBe(true);
    day.reset();
    day.controls.mode.setValue('VALUES');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#schedule-dayOfMonth-last-day').checked).toBe(false);
  });

  it('disables the last-day checkbox with its form group', () => {
    form.controls.dayOfMonth.disable();
    fixture.detectChanges();
    const checkbox: HTMLInputElement = fixture.nativeElement.querySelector('#schedule-dayOfMonth-last-day');
    expect(checkbox.disabled).toBe(true);
    checkbox.click();
    expect(form.controls.dayOfMonth.controls.lastDay.value).toBe(false);
  });

  it('checks and unchecks numeric values and validates an empty selection for every field', () => {
    for (const field of scheduleFields) {
      const group = form.controls[field.key];
      const lastValue = field.options[field.options.length - 1].value;
      group.controls.values.setValue([field.min]);
      fixture.detectChanges();
      const first: HTMLInputElement = fixture.nativeElement.querySelector(`#schedule-${field.key}-value-${field.min}`);
      const last: HTMLInputElement = fixture.nativeElement.querySelector(`#schedule-${field.key}-value-${lastValue}`);
      expect(first.checked).toBe(true);
      expect(last.checked).toBe(false);
      last.click();
      fixture.detectChanges();
      expect(group.controls.values.value).toEqual([field.min, lastValue]);
      expect(group.valid).toBe(true);
      expect(group.dirty).toBe(true);
      expect(group.touched).toBe(true);
      first.click();
      fixture.detectChanges();
      expect(group.controls.values.value).toEqual([lastValue]);
      last.click();
      fixture.detectChanges();
      expect(group.controls.values.value).toEqual([]);
      expect(group.invalid).toBe(true);
      expect(last.closest('fieldset')?.querySelector('[role="alert"]')).not.toBeNull();
    }
  });

  it('restores checked values from the form and keeps selections when switching modes', () => {
    form.controls.hour.controls.values.setValue([0, 12, 23]);
    fixture.detectChanges();
    const checkedHours = () => Array.from(fixture.nativeElement.querySelectorAll('#schedule-hour-values input:checked') as NodeListOf<HTMLInputElement>)
      .map(checkbox => Number(checkbox.value));
    expect(checkedHours()).toEqual([0, 12, 23]);
    form.controls.hour.controls.mode.setValue('ALL');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#schedule-hour-values')).toBeNull();
    form.controls.hour.controls.mode.setValue('VALUES');
    fixture.detectChanges();
    expect(checkedHours()).toEqual([0, 12, 23]);
  });

  it('disables the checkbox list when its values control is disabled', () => {
    form.controls.hour.controls.values.disable();
    fixture.detectChanges();
    const checkbox: HTMLInputElement = fixture.nativeElement.querySelector('#schedule-hour-value-23');
    expect(checkbox.disabled).toBe(true);
    checkbox.click();
    expect(form.controls.hour.controls.values.value).toEqual([8]);
  });
});