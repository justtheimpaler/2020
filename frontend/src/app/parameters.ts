import type { ValidatorFn } from '@angular/forms';

export const parameterTypes = ['STRING', 'STRING_SELECT_ONE_RADIO', 'STRING_SELECT_ONE_DROPDOWN', 'STRING_SELECT_MANY',
  'NUMERIC', 'NUMERIC_SELECT_ONE_RADIO', 'NUMERIC_SELECT_ONE_DROPDOWN', 'NUMERIC_SELECT_MANY', 'BOOLEAN',
  'DATE', 'DATETIME', 'DATE_RANGE', 'DATE_TIME_RANGE', 'SET_OF_WEEKDAYS', 'WEEKDAY', 'MONTH', 'TIME', 'TIME_RANGE',
  'YEAR', 'YEAR_MONTH', 'YEAR_RANGE', 'YEAR_MONTH_RANGE'] as const;
export type ParameterType = typeof parameterTypes[number];

export const defaultYearMinimum = 1900;
export const defaultYearMaximum = 2100;

const patternlessTypes: ParameterType[] = ['DATE', 'DATE_RANGE', 'DATETIME', 'DATE_TIME_RANGE', 'TIME', 'TIME_RANGE', 'WEEKDAY', 'MONTH',
  'YEAR', 'YEAR_MONTH', 'YEAR_RANGE', 'YEAR_MONTH_RANGE', 'SET_OF_WEEKDAYS',
  'STRING_SELECT_ONE_RADIO', 'NUMERIC_SELECT_ONE_RADIO',
  'STRING_SELECT_ONE_DROPDOWN', 'NUMERIC_SELECT_ONE_DROPDOWN',
  'STRING_SELECT_MANY', 'NUMERIC_SELECT_MANY'];
export function supportsPattern(type: ParameterType): boolean { return !patternlessTypes.includes(type); }

const choiceTypes: ParameterType[] = ['STRING_SELECT_ONE_RADIO', 'NUMERIC_SELECT_ONE_RADIO',
  'STRING_SELECT_ONE_DROPDOWN', 'NUMERIC_SELECT_ONE_DROPDOWN', 'STRING_SELECT_MANY', 'NUMERIC_SELECT_MANY'];
export function isChoice(type: ParameterType): boolean { return choiceTypes.includes(type); }
export function isRadioChoice(type: ParameterType): boolean { return type.endsWith('_RADIO'); }
export function isMultiChoice(type: ParameterType): boolean { return type.endsWith('_MANY'); }
export function supportsMaxLength(type: ParameterType): boolean {
  return !['BOOLEAN', 'DATE', 'DATE_RANGE', 'DATETIME', 'DATE_TIME_RANGE', 'TIME', 'TIME_RANGE', 'WEEKDAY', 'MONTH',
    'YEAR', 'YEAR_MONTH', 'YEAR_RANGE', 'YEAR_MONTH_RANGE', 'SET_OF_WEEKDAYS'].includes(type)
    && !isChoice(type);
}
export function isNumericChoice(type: ParameterType): boolean { return type.startsWith('NUMERIC_'); }
export function parseChoiceValues(value: string | null | undefined, type?: ParameterType): string[] {
  if (!value) return [];
  if (!type || isNumericChoice(type)) return value.split(',').map(choice => choice.trim());
  const choices: string[] = [];
  let index = 0;
  while (true) {
    while (index < value.length && /\s/.test(value[index])) index++;
    let choice: string;
    if (value[index] === '"') {
      index++;
      let decoded = '';
      let closed = false;
      while (index < value.length) {
        const current = value[index++];
        if (current !== '"') decoded += current;
        else if (value[index] === '"') { decoded += '"'; index++; }
        else { closed = true; break; }
      }
      if (!closed) throw new Error('Use double quotes for choices containing commas, and double embedded quotes');
      choice = decoded;
      while (index < value.length && /\s/.test(value[index])) index++;
      if (index < value.length && value[index] !== ',')
        throw new Error('Use double quotes for choices containing commas, and double embedded quotes');
    } else {
      const start = index;
      while (index < value.length && value[index] !== ',') {
        if (value[index] === '"') throw new Error('Use double quotes for choices containing commas, and double embedded quotes');
        index++;
      }
      choice = value.slice(start, index).trim();
    }
    choices.push(choice);
    if (index === value.length) break;
    index++;
    if (index === value.length) { choices.push(''); break; }
  }
  return choices;
}

export function serializeChoiceValues(values: string[], type: ParameterType): string {
  if (isNumericChoice(type)) return values.join(',');
  return values.map(choice => choice.includes(',') || choice.includes('"') || choice !== choice.trim()
    ? `"${choice.replaceAll('"', '""')}"` : choice).join(',');
}

function numericChoiceKey(value: string): string | null {
  const match = /^([+-]?)(\d*)(?:\.(\d*))?(?:[eE]([+-]?\d+))?$/.exec(value);
  if (!match || (!match[2] && !match[3])) return null;
  const exponent = Number(match[4] ?? 0);
  if (!Number.isInteger(exponent) || Math.abs(exponent) > 2147483647) return null;
  let digits = (match[2] || '0') + (match[3] ?? '');
  let scale = (match[3] ?? '').length - exponent;
  digits = digits.replace(/^0+/, '') || '0';
  if (digits === '0') return '0';
  while (digits.length > 1 && digits.endsWith('0')) { digits = digits.slice(0, -1); scale--; }
  if (scale < -2147483648 || scale > 2147483647) return null;
  return (match[1] === '-' ? '-' : '') + digits + 'e' + -scale;
}

export function choiceValuesValidator(type: ParameterType): ValidatorFn {
  return control => {
    if (!isChoice(type)) return null;
    const raw = String(control.value ?? '');
    if (!raw.trim()) return { choiceValues: 'Enter a comma-separated list of choices' };
    if (raw.length > 4096) return { choiceValues: 'Choice list must not exceed 4096 characters' };
    let choices: string[];
    try { choices = parseChoiceValues(raw, type); }
    catch (error) { return { choiceValues: error instanceof Error ? error.message : 'Enter valid choices' }; }
    if (choices.length > 100) return { choiceValues: 'At most 100 choices are allowed' };
    if (choices.some(choice => !choice)) return { choiceValues: 'Choices must not be empty' };
    if (new Set(choices).size !== choices.length) return { choiceValues: 'Choices must not contain duplicates' };
    if (isNumericChoice(type)) {
      const numbers = choices.map(numericChoiceKey);
      if (numbers.some(number => number === null)) return { choiceValues: 'Numeric choices must be valid numbers' };
      if (new Set(numbers).size !== numbers.length) return { choiceValues: 'Choices must not contain duplicates' };
    }
    return null;
  };
}

const rangeTypes: Partial<Record<ParameterType, ParameterType>> = {
  DATE_RANGE: 'DATE', DATE_TIME_RANGE: 'DATETIME', YEAR_RANGE: 'YEAR',
  YEAR_MONTH_RANGE: 'YEAR_MONTH', TIME_RANGE: 'TIME'
};
export const weekdays = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'];
export const months = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];
export function isRange(type: ParameterType): boolean { return type in rangeTypes; }
export function baseType(type: ParameterType): ParameterType { return rangeTypes[type] ?? type; }
export function parameterInputType(type: ParameterType): string {
  switch (baseType(type)) {
    case 'DATE': return 'date';
    case 'DATETIME': return 'datetime-local';
    case 'YEAR_MONTH': return 'month';
    case 'TIME': return 'time';
    case 'YEAR': case 'NUMERIC': return 'number';
    case 'BOOLEAN': return 'checkbox';
    default: return 'text';
  }
}

function dateValue(value: string): number | null {
  if (!/^[0-9]{4}-[0-9]{2}-[0-9]{2}$/.test(value)) return null;
  const [year, month, day] = value.split('-').map(Number);
  const leap = year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0);
  const days = [31, leap ? 29 : 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31];
  return year >= 1 && month >= 1 && month <= 12 && day >= 1 && day <= days[month - 1]
    ? Date.UTC(year + 400, month - 1, day) / 86400000 : null;
}

function timeValue(value: string): number | null {
  if (!/^[0-9]{2}:[0-9]{2}(?::[0-9]{2}(?:\.[0-9]{1,9})?)?$/.test(value)) return null;
  const [hour, minute, second = 0] = value.split(':').map(Number);
  return hour < 24 && minute < 60 && second < 60 ? hour * 3600 + minute * 60 + second : null;
}

function temporalValue(type: ParameterType, value: string): number | null {
  switch (baseType(type)) {
    case 'YEAR': return /^[0-9]{1,4}$/.test(value) && Number(value) >= 1 ? Number(value) : null;
    case 'YEAR_MONTH': return /^[0-9]{4}-[0-9]{2}$/.test(value) ? dateValue(value + '-01') : null;
    case 'DATE': return dateValue(value);
    case 'TIME': return timeValue(value);
    case 'DATETIME': {
      const parts = value.split('T');
      if (parts.length !== 2) return null;
      const date = dateValue(parts[0]), time = timeValue(parts[1]);
      return date !== null && time !== null ? date * 86400 + time : null;
    }
    default: return null;
  }
}

// Java regex rules remain server-side; this only validates the built-in value formats.
export function parameterValueValidator(type: ParameterType, optionValues?: string | null,
                                        minimum?: number | null, maximum?: number | null): ValidatorFn {
  return control => {
    const value = String(control.value ?? '');
    if (!value || ['STRING', 'NUMERIC', 'BOOLEAN'].includes(type)) return null;
    if (isChoice(type)) {
      let selected: string[], choices: string[];
      try {
        selected = isMultiChoice(type) ? parseChoiceValues(value, type) : [value];
        choices = parseChoiceValues(optionValues, type);
      }
      catch { return { parameterValue: 'Select listed values without duplicates' }; }
      if (selected.some(choice => !choice) || new Set(selected).size !== selected.length)
        return { parameterValue: 'Select listed values without duplicates' };
      const allowed = isNumericChoice(type)
        ? new Set(choices.map(numericChoiceKey)) : new Set(choices);
      const selectedKeys = isNumericChoice(type) ? selected.map(numericChoiceKey) : selected;
      return selectedKeys.every(choice => choice !== null && allowed.has(choice))
        ? null : { parameterValue: isMultiChoice(type) ? 'Select only listed values' : 'Select one of the listed values' };
    }
    if (type === 'SET_OF_WEEKDAYS') {
      const days = value.split(',');
      return days.every(day => /^[1-7]$/.test(day)) && new Set(days).size === days.length
        ? null : { parameterValue: 'Select weekdays from Monday to Sunday, without duplicates' };
    }
    if (type === 'WEEKDAY') return /^[1-7]$/.test(value)
      ? null : { parameterValue: 'Select a weekday from Monday (1) to Sunday (7)' };
    if (type === 'MONTH') return /^(?:[1-9]|1[0-2])$/.test(value)
      ? null : { parameterValue: 'Select a month from January (1) to December (12)' };
    if (type === 'YEAR') {
      const year = temporalValue(type, value);
      if (year === null) return { parameterValue: 'Enter a whole year from 1 to 9999' };
      const min = minimum ?? defaultYearMinimum, max = maximum ?? defaultYearMaximum;
      if (year < min) return { parameterValue: `Minimum year is ${min}` };
      if (year > max) return { parameterValue: `Maximum year is ${max}` };
      return null;
    }
    if (isRange(type)) {
      const parts = value.split('/');
      if (parts.length !== 2 || !parts[0] || !parts[1]) return { parameterValue: 'Enter both From and To' };
      const from = temporalValue(type, parts[0]), to = temporalValue(type, parts[1]);
      if (from === null || to === null) return { parameterValue: 'Enter valid range endpoints' };
      return from <= to ? null : { parameterValue: 'From must not exceed To' };
    }
    return temporalValue(type, value) === null ? { parameterValue: 'Enter a valid ' + baseType(type).toLowerCase().replace('_', '-') } : null;
  };
}