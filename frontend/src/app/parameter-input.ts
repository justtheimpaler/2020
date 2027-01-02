import { Component, input } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import type { Parameter } from './app';
import { baseType, defaultYearMaximum, defaultYearMinimum, isChoice, isMultiChoice, isRadioChoice, isRange, months, parameterInputType, parseChoiceValues, serializeChoiceValues, supportsPattern, weekdays } from './parameters';

@Component({
  selector: 'app-parameter-input',
  imports: [ReactiveFormsModule],
  template: `
    @if (isRange(parameter().type)) {
      <fieldset [attr.aria-describedby]="'hint-' + parameter().name" [disabled]="disabled()">
        <legend>{{ parameter().label }} {{ parameter().required ? '*' : '(optional)' }}</legend>
        @if (baseType(parameter().type) === 'DATETIME') {
          <div class="range-fields">
            @for (endpoint of endpoints; track endpoint; let index = $index) {
              <div class="datetime-endpoint">
                <strong>{{ index === 0 ? 'From' : 'To' }}</strong>
                <div class="date-field">
                  <label [for]="'param-' + parameter().name + '-' + endpoint + '-date'">Date</label>
                  <input #rangeDate [id]="'param-' + parameter().name + '-' + endpoint + '-date'" type="date"
                    [value]="dateTimePart(index, 'date')" [required]="parameter().required"
                    [attr.aria-invalid]="error() ? 'true' : null" [attr.aria-describedby]="'hint-' + parameter().name"
                    (input)="setDateTimePart(index, 'date', rangeDate.value)" (blur)="control().markAsTouched()">
                </div>
                <div class="time-selects">
                  <div>
                    <label [for]="'param-' + parameter().name + '-' + endpoint + '-hour'">Hour</label>
                    <select #rangeHour [id]="'param-' + parameter().name + '-' + endpoint + '-hour'"
                      [value]="dateTimePart(index, 'hour')" [attr.aria-invalid]="error() ? 'true' : null"
                      [attr.aria-describedby]="'hint-' + parameter().name"
                      (change)="setDateTimePart(index, 'hour', rangeHour.value)">
                      <option value="">--</option>
                      @for (hour of hours; track hour) { <option [value]="hour" [selected]="hour === dateTimePart(index, 'hour')">{{ hour }}</option> }
                    </select>
                  </div>
                  <div>
                    <label [for]="'param-' + parameter().name + '-' + endpoint + '-minute'">Minute</label>
                    <select #rangeMinute [id]="'param-' + parameter().name + '-' + endpoint + '-minute'"
                      [value]="dateTimePart(index, 'minute')" [attr.aria-invalid]="error() ? 'true' : null"
                      [attr.aria-describedby]="'hint-' + parameter().name"
                      (change)="setDateTimePart(index, 'minute', rangeMinute.value)">
                      <option value="">--</option>
                      @for (minute of minutes; track minute) { <option [value]="minute" [selected]="minute === dateTimePart(index, 'minute')">{{ minute }}</option> }
                    </select>
                  </div>
                </div>
              </div>
            }
          </div>
        } @else if (baseType(parameter().type) === 'TIME') {
          <div class="range-fields">
            @for (endpoint of endpoints; track endpoint; let index = $index) {
              <div class="time-selects">
                <div>
                  <label [for]="'param-' + parameter().name + '-' + endpoint + '-hour'">{{ index === 0 ? 'From hour' : 'To hour' }}</label>
                  <select #rangeHour [id]="'param-' + parameter().name + '-' + endpoint + '-hour'"
                    [value]="clockPart(index, 'hour')" [attr.aria-invalid]="error() ? 'true' : null"
                    [attr.required]="parameter().required ? '' : null"
                    [attr.aria-describedby]="'hint-' + parameter().name"
                    (change)="setClockPart(index, 'hour', rangeHour.value)">
                    <option value="">--</option>
                    @for (hour of hours; track hour) { <option [value]="hour" [selected]="hour === clockPart(index, 'hour')">{{ hour }}</option> }
                  </select>
                </div>
                <div>
                  <label [for]="'param-' + parameter().name + '-' + endpoint + '-minute'">{{ index === 0 ? 'From minute' : 'To minute' }}</label>
                  <select #rangeMinute [id]="'param-' + parameter().name + '-' + endpoint + '-minute'"
                    [value]="clockPart(index, 'minute')" [attr.aria-invalid]="error() ? 'true' : null"
                    [attr.required]="parameter().required ? '' : null"
                    [attr.aria-describedby]="'hint-' + parameter().name"
                    (change)="setClockPart(index, 'minute', rangeMinute.value)">
                    <option value="">--</option>
                    @for (minute of minutes; track minute) { <option [value]="minute" [selected]="minute === clockPart(index, 'minute')">{{ minute }}</option> }
                  </select>
                </div>
              </div>
            }
          </div>
        } @else if (baseType(parameter().type) === 'YEAR_MONTH') {
          <div class="range-fields">
            @for (endpoint of endpoints; track endpoint; let index = $index) {
              <div class="year-month-endpoint">
                <strong>{{ index === 0 ? 'From' : 'To' }}</strong>
                <div class="year-month-fields">
                  <div>
                    <label [for]="'param-' + parameter().name + '-' + endpoint + '-year'">Year</label>
                    <input #rangeYear [id]="'param-' + parameter().name + '-' + endpoint + '-year'" type="number"
                      [value]="yearMonthPart('year', index)" min="1" max="9999" step="1"
                      [required]="parameter().required" [attr.aria-invalid]="error() ? 'true' : null"
                      [attr.aria-describedby]="'hint-' + parameter().name"
                      (input)="setYearMonthPart('year', rangeYear.value, index)" (blur)="control().markAsTouched()">
                  </div>
                  <div>
                    <label [for]="'param-' + parameter().name + '-' + endpoint + '-month'">Month</label>
                    <select #rangeMonth [id]="'param-' + parameter().name + '-' + endpoint + '-month'"
                      [value]="yearMonthPart('month', index)" [required]="parameter().required"
                      [attr.aria-invalid]="error() ? 'true' : null" [attr.aria-describedby]="'hint-' + parameter().name"
                      (change)="setYearMonthPart('month', rangeMonth.value, index)">
                      <option value="" [disabled]="parameter().required">Select a month</option>
                      @for (month of months; track month; let monthIndex = $index) {
                        <option [value]="(monthIndex + 1).toString().padStart(2, '0')">{{ month }}</option>
                      }
                    </select>
                  </div>
                </div>
              </div>
            }
          </div>
        } @else {
          <div class="range-fields">
            @for (endpoint of endpoints; track endpoint; let index = $index) {
              <div>
                <label [for]="'param-' + parameter().name + '-' + endpoint">{{ index === 0 ? 'From' : 'To' }}</label>
                <input #rangeInput [id]="'param-' + parameter().name + '-' + endpoint" [type]="inputType(parameter().type)"
                  [value]="rangeValue(index)" [attr.min]="minimum()" [attr.max]="maximum()" step="any"
                  [required]="parameter().required" [attr.aria-invalid]="error() ? 'true' : null"
                  [attr.aria-describedby]="'hint-' + parameter().name"
                  (input)="setRange(index, rangeInput.value)" (blur)="control().markAsTouched()">
              </div>
            }
          </div>
        }
      </fieldset>
    } @else if (baseType(parameter().type) === 'DATETIME') {
      <fieldset class="date-time-fields" [attr.aria-describedby]="'hint-' + parameter().name" [disabled]="disabled()"
        [attr.aria-invalid]="error() ? 'true' : null">
        <legend>{{ parameter().label }} {{ parameter().required ? '*' : '(optional)' }}</legend>
        <div class="date-field">
          <label [for]="'param-' + parameter().name + '-date'">Date</label>
          <input #dateValue [id]="'param-' + parameter().name + '-date'" type="date"
            [value]="dateTimePart(null, 'date')" [required]="parameter().required"
            [attr.aria-invalid]="error() ? 'true' : null" [attr.aria-describedby]="'hint-' + parameter().name"
            (input)="setDateTimePart(null, 'date', dateValue.value)" (blur)="control().markAsTouched()">
        </div>
        <div class="time-selects">
          <div>
            <label [for]="'param-' + parameter().name + '-hour'">Hour</label>
            <select #hourValue [id]="'param-' + parameter().name + '-hour'" [value]="dateTimePart(null, 'hour')"
              [attr.aria-invalid]="error() ? 'true' : null" [attr.aria-describedby]="'hint-' + parameter().name"
              (change)="setDateTimePart(null, 'hour', hourValue.value)">
              <option value="">--</option>
              @for (hour of hours; track hour) { <option [value]="hour" [selected]="hour === dateTimePart(null, 'hour')">{{ hour }}</option> }
            </select>
          </div>
          <div>
            <label [for]="'param-' + parameter().name + '-minute'">Minute</label>
            <select #minuteValue [id]="'param-' + parameter().name + '-minute'" [value]="dateTimePart(null, 'minute')"
              [attr.aria-invalid]="error() ? 'true' : null" [attr.aria-describedby]="'hint-' + parameter().name"
              (change)="setDateTimePart(null, 'minute', minuteValue.value)">
              <option value="">--</option>
              @for (minute of minutes; track minute) { <option [value]="minute" [selected]="minute === dateTimePart(null, 'minute')">{{ minute }}</option> }
            </select>
          </div>
        </div>
      </fieldset>
    } @else if (parameter().type === 'TIME') {
      <fieldset [attr.aria-describedby]="'hint-' + parameter().name" [disabled]="disabled()"
        [attr.aria-invalid]="error() ? 'true' : null">
        <legend>{{ parameter().label }} {{ parameter().required ? '*' : '(optional)' }}</legend>
        <div class="time-selects">
          <div>
            <label [for]="'param-' + parameter().name + '-hour'">Hour</label>
            <select #hourValue [id]="'param-' + parameter().name + '-hour'" [value]="clockPart(null, 'hour')"
              [attr.required]="parameter().required ? '' : null"
              [attr.aria-invalid]="error() ? 'true' : null" [attr.aria-describedby]="'hint-' + parameter().name"
              (change)="setClockPart(null, 'hour', hourValue.value)" (blur)="control().markAsTouched()">
              <option value="">--</option>
              @for (hour of hours; track hour) { <option [value]="hour" [selected]="hour === clockPart(null, 'hour')">{{ hour }}</option> }
            </select>
          </div>
          <div>
            <label [for]="'param-' + parameter().name + '-minute'">Minute</label>
            <select #minuteValue [id]="'param-' + parameter().name + '-minute'" [value]="clockPart(null, 'minute')"
              [attr.required]="parameter().required ? '' : null"
              [attr.aria-invalid]="error() ? 'true' : null" [attr.aria-describedby]="'hint-' + parameter().name"
              (change)="setClockPart(null, 'minute', minuteValue.value)" (blur)="control().markAsTouched()">
              <option value="">--</option>
              @for (minute of minutes; track minute) { <option [value]="minute" [selected]="minute === clockPart(null, 'minute')">{{ minute }}</option> }
            </select>
          </div>
        </div>
      </fieldset>
    } @else if (parameter().type === 'WEEKDAY') {
      <label [for]="'param-' + parameter().name">{{ parameter().label }} {{ parameter().required ? '*' : '(optional)' }}</label>
      <select [id]="'param-' + parameter().name" [formControl]="control()"
        [attr.required]="parameter().required ? '' : null" [attr.disabled]="disabled() ? '' : null"
        [attr.aria-invalid]="error() ? 'true' : null" [attr.aria-describedby]="'hint-' + parameter().name">
        <option value="" [disabled]="parameter().required">Select a weekday</option>
        @for (day of weekdays; track day; let index = $index) { <option [value]="index + 1">{{ day }}</option> }
      </select>
    } @else if (parameter().type === 'MONTH') {
      <label [for]="'param-' + parameter().name">{{ parameter().label }} {{ parameter().required ? '*' : '(optional)' }}</label>
      <select [id]="'param-' + parameter().name" [formControl]="control()"
        [attr.required]="parameter().required ? '' : null" [attr.disabled]="disabled() ? '' : null"
        [attr.aria-invalid]="error() ? 'true' : null" [attr.aria-describedby]="'hint-' + parameter().name">
        <option value="" [disabled]="parameter().required">Select a month</option>
        @for (month of months; track month; let index = $index) { <option [value]="index + 1">{{ month }}</option> }
      </select>
    } @else if (parameter().type === 'YEAR_MONTH') {
      <fieldset class="year-month-fields" [attr.aria-describedby]="'hint-' + parameter().name"
        [attr.aria-invalid]="error() ? 'true' : null" [disabled]="disabled()">
        <legend>{{ parameter().label }} {{ parameter().required ? '*' : '(optional)' }}</legend>
        <div>
          <label [for]="'param-' + parameter().name + '-year'">Year</label>
          <input #yearValue [id]="'param-' + parameter().name + '-year'" type="number"
            [value]="yearMonthPart('year')" min="1" max="9999" step="1" [required]="parameter().required"
            [attr.aria-invalid]="error() ? 'true' : null" [attr.aria-describedby]="'hint-' + parameter().name"
            (input)="setYearMonthPart('year', yearValue.value)" (blur)="control().markAsTouched()">
        </div>
        <div>
          <label [for]="'param-' + parameter().name + '-month'">Month</label>
          <select #monthValue [id]="'param-' + parameter().name + '-month'" [value]="yearMonthPart('month')"
            [required]="parameter().required" [attr.aria-invalid]="error() ? 'true' : null"
            [attr.aria-describedby]="'hint-' + parameter().name"
            (change)="setYearMonthPart('month', monthValue.value)">
            <option value="" [disabled]="parameter().required">Select a month</option>
            @for (month of months; track month; let index = $index) {
              <option [value]="(index + 1).toString().padStart(2, '0')">{{ month }}</option>
            }
          </select>
        </div>
      </fieldset>
    } @else if (parameter().type === 'SET_OF_WEEKDAYS') {
      <fieldset [attr.aria-describedby]="'hint-' + parameter().name" [disabled]="disabled()"
        [attr.aria-invalid]="error() ? 'true' : null">
        <legend>{{ parameter().label }} {{ parameter().required ? '*' : '(optional)' }}</legend>
        <div class="weekday-options">
          @for (day of weekdays; track day; let index = $index) {
            <label class="checkbox-label" [for]="'param-' + parameter().name + '-' + (index + 1)">
              <input #weekday [id]="'param-' + parameter().name + '-' + (index + 1)" type="checkbox"
                [checked]="selectedDay(index + 1)" (change)="toggleDay(index + 1, weekday.checked)"
                (blur)="control().markAsTouched()">{{ day }}
            </label>
          }
        </div>
      </fieldset>
    } @else if (isMultiChoice(parameter().type)) {
      <fieldset class="choice-checkboxes" [attr.aria-describedby]="'hint-' + parameter().name"
        [attr.aria-invalid]="error() ? 'true' : null" [disabled]="disabled()">
        <legend>{{ parameter().label }} {{ parameter().required ? '*' : '(optional)' }}</legend>
        <div class="choice-options">
          @for (choice of choices(); track choice; let index = $index) {
            <label class="checkbox-label" [for]="'param-' + parameter().name + '-' + index">
              <input [id]="'param-' + parameter().name + '-' + index" type="checkbox"
                [checked]="selectedChoice(choice)" (change)="toggleChoice(choice, $any($event.target).checked)"
                (blur)="control().markAsTouched()">
              <span>{{ choice }}</span>
            </label>
          }
        </div>
      </fieldset>
    } @else if (isChoice(parameter().type) && isRadioChoice(parameter().type)) {
      <fieldset class="choice-radios" [attr.aria-describedby]="'hint-' + parameter().name"
        [attr.aria-invalid]="error() ? 'true' : null" [disabled]="disabled()">
        <legend>{{ parameter().label }} {{ parameter().required ? '*' : '(optional)' }}</legend>
        <div class="choice-options">
          @for (choice of choices(); track choice; let index = $index) {
            <label [for]="'param-' + parameter().name + '-' + index">
              <input [id]="'param-' + parameter().name + '-' + index" [name]="'param-' + parameter().name"
                type="radio" [value]="choice" [formControl]="control()" [required]="parameter().required"
                [attr.value]="choice"
                [attr.aria-invalid]="error() ? 'true' : null" [attr.aria-describedby]="'hint-' + parameter().name">
              <span>{{ choice }}</span>
            </label>
          }
        </div>
      </fieldset>
    } @else if (isChoice(parameter().type)) {
      <label [for]="'param-' + parameter().name">{{ parameter().label }} {{ parameter().required ? '*' : '(optional)' }}</label>
      <select [id]="'param-' + parameter().name" [formControl]="control()"
        [attr.required]="parameter().required ? '' : null" [attr.disabled]="disabled() ? '' : null"
        [attr.aria-invalid]="error() ? 'true' : null" [attr.aria-describedby]="'hint-' + parameter().name">
        <option value="" [disabled]="parameter().required">Select a value</option>
        @for (choice of choices(); track choice) { <option [value]="choice">{{ choice }}</option> }
      </select>
    } @else if (parameter().type === 'BOOLEAN') {
      <label [for]="'param-' + parameter().name">{{ parameter().label }} {{ parameter().required ? '*' : '(optional)' }}</label>
      <input [id]="'param-' + parameter().name" type="checkbox" [formControl]="control()"
        [attr.disabled]="disabled() ? '' : null" [attr.aria-invalid]="error() ? 'true' : null"
        [attr.aria-describedby]="'hint-' + parameter().name">
    } @else {
      <label [for]="'param-' + parameter().name">{{ parameter().label }} {{ parameter().required ? '*' : '(optional)' }}</label>
      <input [id]="'param-' + parameter().name" [type]="inputType(parameter().type)" [formControl]="control()"
        [attr.min]="minimum()" [attr.max]="maximum()" [attr.maxlength]="parameter().maxLength"
        [attr.required]="parameter().required ? '' : null" [attr.disabled]="disabled() ? '' : null"
        [attr.aria-invalid]="error() ? 'true' : null" [attr.aria-describedby]="'hint-' + parameter().name"
        [attr.step]="parameter().type === 'YEAR' ? 1 : 'any'">
    }
    <div [id]="'hint-' + parameter().name" class="field-hint">
      @if (parameter().type === 'BOOLEAN') { <span>Checked = true; unchecked = false.</span> }
      @if (parameter().pattern && supportsPattern(parameter().type)) { <span>Required format: {{ parameter().pattern }}</span> }
      @if (error()) { <span class="field-error">{{ error() }}</span> }
    </div>
  `,
  styles: [`
    :host { display: block; }
    fieldset { border: 1px solid var(--border); border-radius: 5px; margin: .75rem 0 0; padding: .6rem; min-width: 0; }
    legend { font-size: .8125rem; font-weight: 600; }
    .range-fields { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 180px), 1fr)); gap: .6rem; }
    .range-fields input { min-width: 0; }
    .date-time-fields { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 180px), 1fr)); gap: .6rem; }
    .datetime-endpoint { display: grid; gap: .4rem; border: 1px solid var(--border); border-radius: 4px; padding: .5rem; }
    .year-month-endpoint { display: grid; gap: .4rem; border: 1px solid var(--border); border-radius: 4px; padding: .5rem; }
    .date-field, .time-selects > div { display: grid; gap: .25rem; }
    .time-selects { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: .5rem; }
    .year-month-fields { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: .6rem; }
    .year-month-fields > div { display: grid; gap: .25rem; }
    .weekday-options { display: flex; flex-wrap: wrap; gap: .25rem .75rem; }
    .weekday-options label { margin: 0; }
    .choice-options { display: flex; flex-direction: column; gap: .25rem; }
    .choice-checkboxes .choice-options { flex-direction: row; flex-wrap: wrap; gap: .5rem 1.25rem; }
    .choice-radios .choice-options { flex-direction: row; flex-wrap: wrap; gap: .25rem .75rem; }
    .choice-options label { display: flex; align-items: center; gap: .45rem; margin: .15rem 0; font-weight: 400; }
    .choice-radios .choice-options label { gap: .2rem; }
    .choice-options input[type=radio] { width: 1.1rem; height: 1.1rem; min-height: 1.1rem; flex: 0 0 auto; }
    .choice-checkboxes .choice-options label { cursor: pointer; }
  `]
})
export class ParameterInput {
  readonly parameter = input.required<Parameter>();
  readonly control = input.required<FormControl<string | boolean>>();
  readonly error = input('');
  readonly disabled = input(false);
  readonly weekdays = weekdays;
  readonly months = months;
  readonly endpoints = ['from', 'to'];
  readonly baseType = baseType;
  readonly isRange = isRange;
  readonly isChoice = isChoice;
  readonly isMultiChoice = isMultiChoice;
  readonly isRadioChoice = isRadioChoice;
  readonly supportsPattern = supportsPattern;
  readonly inputType = parameterInputType;
  readonly hours = Array.from({ length: 24 }, (_, hour) => String(hour).padStart(2, '0'));
  readonly minutes = Array.from({ length: 60 }, (_, minute) => String(minute).padStart(2, '0'));

  choices(): string[] { return parseChoiceValues(this.parameter().optionValues, this.parameter().type); }

  yearMonthPart(part: 'year' | 'month', index: number | null = null): string {
    const value = index === null ? String(this.control().value) : this.rangeValue(index);
    const [year = '', month = ''] = value.split('-');
    return part === 'year' ? year : month;
  }

  setYearMonthPart(part: 'year' | 'month', value: string, index: number | null = null): void {
    if (this.disabled()) return;
    const parts = { year: this.yearMonthPart('year', index), month: this.yearMonthPart('month', index) };
    parts[part] = value;
    const yearMonth = parts.year || parts.month ? `${parts.year}-${parts.month}` : '';
    if (index === null) {
      this.control().setValue(yearMonth);
      this.control().markAsDirty();
    } else {
      this.setRange(index, yearMonth);
    }
  }

  selectedChoice(choice: string): boolean { return this.selectedChoices().includes(choice); }

  toggleChoice(choice: string, checked: boolean): void {
    if (this.disabled()) return;
    const selected = new Set(this.selectedChoices());
    checked ? selected.add(choice) : selected.delete(choice);
    this.control().setValue(serializeChoiceValues(this.choices().filter(value => selected.has(value)), this.parameter().type));
    this.control().markAsDirty();
    this.control().markAsTouched();
  }

  private selectedChoices(): string[] {
    const value = String(this.control().value);
    return value ? parseChoiceValues(value, this.parameter().type) : [];
  }

  minimum(): string | number | null {
    switch (baseType(this.parameter().type)) {
      case 'YEAR': return this.parameter().type === 'YEAR'
        ? this.parameter().minimum ?? defaultYearMinimum : 1;
      case 'YEAR_MONTH': return '0001-01';
      default: return this.parameter().minimum;
    }
  }

  maximum(): string | number | null {
    switch (baseType(this.parameter().type)) {
      case 'YEAR': return this.parameter().type === 'YEAR'
        ? this.parameter().maximum ?? defaultYearMaximum : 9999;
      case 'YEAR_MONTH': return '9999-12';
      default: return this.parameter().maximum;
    }
  }

  rangeValue(index: number): string { return String(this.control().value).split('/')[index] ?? ''; }

  dateTimePart(index: number | null, part: 'date' | 'hour' | 'minute'): string {
    const value = index === null ? String(this.control().value) : this.rangeValue(index);
    const [date = '', time = ''] = value.split('T');
    const [hour = '', minute = ''] = time.split(':');
    return part === 'date' ? date : part === 'hour' ? hour : minute;
  }

  clockPart(index: number | null, part: 'hour' | 'minute'): string {
    const value = index === null ? String(this.control().value) : this.rangeValue(index);
    const [hour = '', minute = ''] = value.split(':');
    return part === 'hour' ? hour : minute;
  }

  setClockPart(index: number | null, part: 'hour' | 'minute', value: string): void {
    if (this.disabled()) return;
    const parts = { hour: this.clockPart(index, 'hour'), minute: this.clockPart(index, 'minute') };
    parts[part] = value;
    const time = parts.hour || parts.minute ? `${parts.hour}:${parts.minute}` : '';
    if (index === null) {
      this.control().setValue(time);
      this.control().markAsDirty();
    } else {
      this.setRange(index, time);
    }
  }

  setDateTimePart(index: number | null, part: 'date' | 'hour' | 'minute', value: string): void {
    if (this.disabled()) return;
    const parts = {
      date: this.dateTimePart(index, 'date'),
      hour: this.dateTimePart(index, 'hour'),
      minute: this.dateTimePart(index, 'minute')
    };
    parts[part] = value;
    const dateTime = parts.date || parts.hour || parts.minute ? `${parts.date}T${parts.hour}:${parts.minute}` : '';
    if (index === null) {
      this.control().setValue(dateTime);
      this.control().markAsDirty();
    } else {
      this.setRange(index, dateTime);
    }
  }

  setRange(index: number, value: string): void {
    if (this.disabled()) return;
    const values = [this.rangeValue(0), this.rangeValue(1)];
    values[index] = value;
    this.control().setValue(values.some(Boolean) ? values.join('/') : '');
    this.control().markAsDirty();
  }

  selectedDay(day: number): boolean { return String(this.control().value).split(',').includes(String(day)); }

  toggleDay(day: number, checked: boolean): void {
    if (this.disabled()) return;
    const days = String(this.control().value).split(',').filter(Boolean).map(Number).filter(value => value !== day);
    if (checked) days.push(day);
    this.control().setValue(days.sort((a, b) => a - b).join(','));
    this.control().markAsDirty();
    this.control().markAsTouched();
  }
}