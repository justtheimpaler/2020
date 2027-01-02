import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FormControl, Validators } from '@angular/forms';
import type { Parameter } from './app';
import { ParameterInput } from './parameter-input';
import { ParameterType, choiceValuesValidator, parameterTypes, parameterValueValidator, supportsMaxLength, supportsPattern } from './parameters';

describe('Query parameter inputs', () => {
  let fixture: ComponentFixture<ParameterInput>;
  let control: FormControl<string | boolean>;

  function render(type: ParameterType, required = true, optionValues: string | null = null,
                  minimum: number | null = null, maximum: number | null = null): void {
    const parameter: Parameter = { id: 1, name: 'value', label: 'Report filter', type, required,
      pattern: null, maxLength: null, minimum, maximum, optionValues };
    control = new FormControl<string | boolean>(type === 'BOOLEAN' ? false : '', { nonNullable: true,
      validators: [parameterValueValidator(type, optionValues, minimum, maximum), ...(required && type !== 'BOOLEAN' ? [Validators.required] : [])] });
    fixture.componentRef.setInput('parameter', parameter);
    fixture.componentRef.setInput('control', control);
    fixture.detectChanges();
  }

  function enter(selector: string, value: string): HTMLInputElement {
    const input: HTMLInputElement = fixture.nativeElement.querySelector(selector);
    input.value = value;
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    return input;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [ParameterInput] });
    fixture = TestBed.createComponent(ParameterInput);
  });

  it.each(['DATE', 'DATE_RANGE', 'DATETIME', 'DATE_TIME_RANGE'] as const)
    ('does not support maximum length for %s parameters', type => {
      expect(supportsMaxLength(type)).toBe(false);
    });

  it.each(['TIME', 'TIME_RANGE', 'WEEKDAY', 'MONTH', 'YEAR', 'YEAR_MONTH', 'SET_OF_WEEKDAYS', 'YEAR_RANGE', 'YEAR_MONTH_RANGE'] as const)
    ('does not support regex or maximum length for %s parameters', type => {
    expect(supportsPattern(type)).toBe(false);
    expect(supportsMaxLength(type)).toBe(false);
  });

  it.each([
    ['YEAR', 'number', '2026']
  ] as const)('renders and binds a %s picker', (type, inputType, value) => {
    render(type);
    const input = enter('#param-value', value);
    expect(input.type).toBe(inputType);
    if (type === 'YEAR') {
      expect(input.min).toBe('1900');
      expect(input.max).toBe('2100');
      expect(input.step).toBe('1');
    }
    expect(control.value).toBe(value);
    expect(control.valid).toBe(true);
    expect(fixture.nativeElement.querySelector('label').htmlFor).toBe(input.id);
  });

  it('builds a YEAR_MONTH value from separate year and month controls', () => {
    render('YEAR_MONTH');
    const year = enter('#param-value-year', '2026');
    const month: HTMLSelectElement = fixture.nativeElement.querySelector('#param-value-month');
    expect(year.type).toBe('number');
    expect(year.min).toBe('1');
    expect(year.max).toBe('9999');
    expect(month).not.toBeNull();
    expect(Array.from(month.options, option => option.value)).toEqual([
      '', ...Array.from({ length: 12 }, (_, index) => String(index + 1).padStart(2, '0'))
    ]);
    expect(control.value).toBe('2026-');
    expect(control.invalid).toBe(true);
    month.value = '02';
    month.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(control.value).toBe('2026-02');
    expect(control.valid).toBe(true);
    expect(fixture.nativeElement.querySelector('label[for="param-value-year"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('label[for="param-value-month"]')).not.toBeNull();
  });

  it('validates YEAR values against configured minimum and maximum bounds', () => {
    render('YEAR', true, null, 2020, 2030);
    control.setValue('2019');
    expect(control.getError('parameterValue')).toContain('Minimum year is 2020');
    control.setValue('2031');
    expect(control.getError('parameterValue')).toContain('Maximum year is 2030');
    control.setValue('2025');
    expect(control.valid).toBe(true);
  });

  it('builds a DATETIME value from a date and 24-hour time selects', () => {
    render('DATETIME');
    enter('#param-value-date', '2026-03-14');
    const hours: HTMLSelectElement = fixture.nativeElement.querySelector('#param-value-hour');
    const minutes: HTMLSelectElement = fixture.nativeElement.querySelector('#param-value-minute');
    expect(Array.from(hours.options, option => option.value)).toEqual(['', ...Array.from({ length: 24 }, (_, hour) => String(hour).padStart(2, '0'))]);
    expect(Array.from(minutes.options, option => option.value)).toEqual(['', ...Array.from({ length: 60 }, (_, minute) => String(minute).padStart(2, '0'))]);
    hours.value = '23';
    hours.dispatchEvent(new Event('change'));
    minutes.value = '45';
    minutes.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(control.value).toBe('2026-03-14T23:45');
    expect(control.valid).toBe(true);
    expect(fixture.nativeElement.textContent).not.toContain('24-hour');
  });

  it.each([
    ['DATE_RANGE', 'date', '2024-02-29', '2026-12-31'],
    ['YEAR_RANGE', 'number', '2025', '2026']
  ] as const)('renders paired %s inputs and validates both endpoints', (type, inputType, from, to) => {
    render(type, false);
    expect(control.valid).toBe(true);
    const fromInput = enter('#param-value-from', from);
    expect(fromInput.type).toBe(inputType);
    if (type === 'YEAR_RANGE') {
      expect(fromInput.min).toBe('1');
      expect(fromInput.max).toBe('9999');
    }
    expect(control.invalid).toBe(true);
    enter('#param-value-to', to);
    expect(control.value).toBe(`${from}/${to}`);
    expect(control.valid).toBe(true);
    enter('#param-value-from', to);
    enter('#param-value-to', from);
    expect(control.getError('parameterValue')).toContain('From must not exceed To');
    enter('#param-value-to', to);
    expect(control.valid).toBe(true);
    enter('#param-value-from', '');
    expect(control.invalid).toBe(true);
    enter('#param-value-to', '');
    expect(control.value).toBe('');
    expect(control.valid).toBe(true);
  });

  it('builds YEAR_MONTH_RANGE from separate year and month endpoint controls', () => {
    render('YEAR_MONTH_RANGE', false);
    const chooseMonth = (selector: string, value: string): void => {
      const month: HTMLSelectElement = fixture.nativeElement.querySelector(selector);
      month.value = value;
      month.dispatchEvent(new Event('change'));
      fixture.detectChanges();
    };
    const fromYear = enter('#param-value-from-year', '2026');
    expect(fromYear.type).toBe('number');
    expect(control.invalid).toBe(true);
    chooseMonth('#param-value-from-month', '01');
    expect(control.value).toBe('2026-01/');
    enter('#param-value-to-year', '2026');
    chooseMonth('#param-value-to-month', '12');
    fixture.detectChanges();
    expect(control.value).toBe('2026-01/2026-12');
    expect(control.valid).toBe(true);
    expect(fixture.nativeElement.querySelector('label[for="param-value-from-year"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('label[for="param-value-from-month"]')).not.toBeNull();
    chooseMonth('#param-value-from-month', '12');
    chooseMonth('#param-value-to-month', '01');
    expect(control.getError('parameterValue')).toContain('From must not exceed To');
  });

  it('renders TIME as hour and minute dropdowns and binds HH:mm', () => {
    render('TIME');
    const hours: HTMLSelectElement = fixture.nativeElement.querySelector('#param-value-hour');
    const minutes: HTMLSelectElement = fixture.nativeElement.querySelector('#param-value-minute');
    expect(hours).not.toBeNull();
    expect(minutes).not.toBeNull();
    hours.value = '08';
    hours.dispatchEvent(new Event('change'));
    minutes.value = '30';
    minutes.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(control.value).toBe('08:30');
    expect(control.valid).toBe(true);
    expect(fixture.nativeElement.textContent).not.toContain('24-hour');
  });

  it('renders TIME_RANGE endpoints as dropdowns and binds both local times', () => {
    render('TIME_RANGE', false);
    for (const [selector, value] of [
      ['#param-value-from-hour', '08'], ['#param-value-from-minute', '30'],
      ['#param-value-to-hour', '17'], ['#param-value-to-minute', '00']
    ]) {
      const select: HTMLSelectElement = fixture.nativeElement.querySelector(selector);
      expect(select).not.toBeNull();
      select.value = value;
      select.dispatchEvent(new Event('change'));
    }
    fixture.detectChanges();
    expect(control.value).toBe('08:30/17:00');
    expect(control.valid).toBe(true);
    expect(fixture.nativeElement.textContent).not.toContain('24-hour');
  });

  it('builds both DATE_TIME_RANGE endpoints with 24-hour time selects', () => {
    render('DATE_TIME_RANGE', false);
    enter('#param-value-from-date', '2026-01-01');
    const fromHour: HTMLSelectElement = fixture.nativeElement.querySelector('#param-value-from-hour');
    const fromMinute: HTMLSelectElement = fixture.nativeElement.querySelector('#param-value-from-minute');
    fromHour.value = '08';
    fromHour.dispatchEvent(new Event('change'));
    fromMinute.value = '30';
    fromMinute.dispatchEvent(new Event('change'));
    enter('#param-value-to-date', '2026-01-02');
    const toHour: HTMLSelectElement = fixture.nativeElement.querySelector('#param-value-to-hour');
    const toMinute: HTMLSelectElement = fixture.nativeElement.querySelector('#param-value-to-minute');
    toHour.value = '17';
    toHour.dispatchEvent(new Event('change'));
    toMinute.value = '45';
    toMinute.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(control.value).toBe('2026-01-01T08:30/2026-01-02T17:45');
    expect(control.valid).toBe(true);
  });

  it('selects ISO weekdays in sorted order and requires a selection when configured', () => {
    render('SET_OF_WEEKDAYS');
    const checkboxes: NodeListOf<HTMLInputElement> = fixture.nativeElement.querySelectorAll('input[type="checkbox"]');
    expect(checkboxes).toHaveLength(7);
    expect(control.invalid).toBe(true);
    checkboxes[6].click();
    checkboxes[0].click();
    fixture.detectChanges();
    expect(control.value).toBe('1,7');
    expect(control.valid).toBe(true);
    checkboxes[0].click();
    checkboxes[6].click();
    expect(control.value).toBe('');
    expect(control.invalid).toBe(true);
  });

  it.each([
    ['WEEKDAY', '7', 'Sunday', 7], ['MONTH', '12', 'December', 12]
  ] as const)('renders %s as a labeled integer dropdown', (type, selected, label, count) => {
    render(type);
    const select: HTMLSelectElement = fixture.nativeElement.querySelector('#param-value');
    expect(Array.from(select.options, option => option.value)).toHaveLength(count + 1);
    expect(Array.from(select.options, option => option.textContent?.trim())).toContain(label);
    select.value = selected;
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(control.value).toBe(selected);
    expect(control.valid).toBe(true);
  });

  it.each([
    ['STRING_SELECT_ONE_RADIO', 'North,South,West', 'South', 'radio'],
    ['NUMERIC_SELECT_ONE_RADIO', '1,2.5,10', '2.5', 'radio'],
    ['STRING_SELECT_ONE_DROPDOWN', 'Open,Closed,Pending', 'Closed', 'select'],
    ['NUMERIC_SELECT_ONE_DROPDOWN', '1,2.5,10', '2.5', 'select']
  ] as const)('renders %s choices and binds only the selected value', (type, optionValues, selected, controlTag) => {
    render(type, true, optionValues);
    expect(control.invalid).toBe(true);
    if (controlTag === 'radio') {
      const radios: NodeListOf<HTMLInputElement> = fixture.nativeElement.querySelectorAll('input[type="radio"]');
      expect(radios).toHaveLength(3);
      expect(radios[0].name).toBe(radios[1].name);
      expect(Array.from(radios, radio => radio.value)).toEqual(optionValues.split(','));
      radios[1].click();
    } else {
      const select: HTMLSelectElement = fixture.nativeElement.querySelector('select');
      expect(select.required).toBe(true);
      expect(Array.from(select.options, option => option.value)).toEqual(['', ...optionValues.split(',')]);
      select.value = selected;
      select.dispatchEvent(new Event('change'));
    }
    fixture.detectChanges();
    expect(control.value).toBe(selected);
    expect(control.valid).toBe(true);
    expect(fixture.nativeElement.textContent).toContain('Report filter');
  });

  it.each(['STRING_SELECT_ONE_RADIO', 'STRING_SELECT_ONE_DROPDOWN'] as const)
    ('parses quoted commas and doubled quotes in %s choices', type => {
      const optionValues = 'North,"East, West","The ""best"" value"';
      render(type, true, optionValues);
      const selector = type.endsWith('_RADIO') ? 'input[type="radio"]' : 'option';
      const options = Array.from(fixture.nativeElement.querySelectorAll(selector) as NodeListOf<HTMLInputElement | HTMLOptionElement>);
      expect(options.map(option => option.value)).toEqual(type.endsWith('_RADIO')
        ? ['North', 'East, West', 'The "best" value']
        : ['', 'North', 'East, West', 'The "best" value']);
      if (type.endsWith('_RADIO')) (options[1] as HTMLInputElement).click();
      else {
        const select: HTMLSelectElement = fixture.nativeElement.querySelector('select');
        select.value = 'East, West';
        select.dispatchEvent(new Event('change'));
      }
      fixture.detectChanges();
      expect(control.value).toBe('East, West');
      expect(control.valid).toBe(true);
    });

  it('allows optional choices to remain blank but rejects values outside the configured list', () => {
    render('STRING_SELECT_ONE_DROPDOWN', false, 'Open,Closed');
    expect(control.valid).toBe(true);
    control.setValue('Unknown');
    expect(control.hasError('parameterValue')).toBe(true);
  });

  it.each([
    ['STRING_SELECT_MANY', 'North,South,West', 'South,West'],
    ['NUMERIC_SELECT_MANY', '1,2.5,10', '2.5,10']
  ] as const)('renders %s checkboxes and submits the selected values', (type, optionValues, selected) => {
    render(type, true, optionValues);
    expect(control.invalid).toBe(true);
    const checkboxes: NodeListOf<HTMLInputElement> = fixture.nativeElement.querySelectorAll('input[type="checkbox"]');
    expect(checkboxes).toHaveLength(3);
    checkboxes[1].click();
    checkboxes[2].click();
    fixture.detectChanges();
    expect(control.value).toBe(selected);
    expect(control.valid).toBe(true);
    checkboxes[1].click();
    fixture.detectChanges();
    expect(control.value).toBe(selected.split(',')[1]);
    control.setValue('Unknown');
    expect(control.hasError('parameterValue')).toBe(true);
  });

  it('encodes comma and quote string choices in multi-choice submissions', () => {
    render('STRING_SELECT_MANY', true, 'North,"East, West","The ""best"" value"');
    const checkboxes: NodeListOf<HTMLInputElement> = fixture.nativeElement.querySelectorAll('input[type="checkbox"]');
    checkboxes[1].click();
    checkboxes[2].click();
    fixture.detectChanges();
    expect(control.value).toBe('"East, West","The ""best"" value"');
    expect(control.valid).toBe(true);
    checkboxes[1].click();
    fixture.detectChanges();
    expect(control.value).toBe('"The ""best"" value"');
    expect(control.valid).toBe(true);
  });

  it('rejects malformed string-choice quoting in the value and option validators', () => {
    render('STRING_SELECT_MANY', true, 'Open,Closed');
    control.setValue('"Open,Closed');
    expect(control.hasError('parameterValue')).toBe(true);
    const optionControl = new FormControl('Open,"Closed', { validators: [choiceValuesValidator('STRING_SELECT_MANY')] });
    expect(optionControl.hasError('choiceValues')).toBe(true);
  });

  it('associates range errors with both inputs and prevents changes while busy', () => {
    render('YEAR_RANGE');
    fixture.componentRef.setInput('error', 'Enter both From and To');
    fixture.componentRef.setInput('disabled', true);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('fieldset').disabled).toBe(true);
    const inputs: NodeListOf<HTMLInputElement> = fixture.nativeElement.querySelectorAll('input');
    for (const input of Array.from(inputs)) {
      expect(input.getAttribute('aria-invalid')).toBe('true');
      expect(input.getAttribute('aria-describedby')).toBe('hint-value');
    }
    fixture.componentInstance.setRange(0, '2026');
    expect(control.value).toBe('');
    expect(fixture.nativeElement.querySelector('#hint-value').textContent).toContain('Enter both From and To');
  });

  it.each(parameterTypes)('accepts empty optional %s values', type => {
    render(type, false);
    expect(control.valid).toBe(true);
  });

  it.each([
    ['YEAR', '0'], ['YEAR', '10000'], ['YEAR', '2026.1'], ['YEAR', '2e3'],
    ['YEAR_MONTH', '2026-13'], ['YEAR_MONTH', '0000-01'], ['TIME', '24:00'], ['TIME', '12:60'],
    ['DATE_RANGE', '2026-02-29/2026-03-01'], ['DATE_TIME_RANGE', '2026-01-01T25:00/2026-01-02T12:00'],
    ['SET_OF_WEEKDAYS', '1,1'], ['SET_OF_WEEKDAYS', '1,8'], ['SET_OF_WEEKDAYS', '1,'],
    ['WEEKDAY', '0'], ['WEEKDAY', '8'], ['WEEKDAY', '01'], ['MONTH', '0'], ['MONTH', '13'], ['MONTH', '01']
  ] as const)('rejects invalid %s value %s', (type, value) => {
    render(type);
    control.setValue(value);
    expect(control.hasError('parameterValue')).toBe(true);
  });
});