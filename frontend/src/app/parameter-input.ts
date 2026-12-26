import { Component, input } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import type { Parameter } from './app';
import { baseType, isChoice, isMultiChoice, isRadioChoice, isRange, parameterInputType, parseChoiceValues, weekdays } from './parameters';

@Component({
  selector: 'app-parameter-input',
  imports: [ReactiveFormsModule],
  template: `
    @if (isRange(parameter().type)) {
      <fieldset [attr.aria-describedby]="'hint-' + parameter().name" [disabled]="disabled()">
        <legend>{{ parameter().label }} {{ parameter().required ? '*' : '(optional)' }}</legend>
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
        [attr.aria-invalid]="error() ? 'true' : null" [attr.aria-describedby]="'hint-' + parameter().name" step="any">
    }
    <div [id]="'hint-' + parameter().name" class="field-hint">
      @if (parameter().type === 'BOOLEAN') { <span>Checked = true; unchecked = false.</span> }
      @if (parameter().pattern) { <span>Required format: {{ parameter().pattern }}</span> }
      @if (error()) { <span class="field-error">{{ error() }}</span> }
    </div>
  `,
  styles: [`
    :host { display: block; }
    fieldset { border: 1px solid var(--border); border-radius: 5px; margin: .75rem 0 0; padding: .6rem; min-width: 0; }
    legend { font-size: .8125rem; font-weight: 600; }
    .range-fields { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 180px), 1fr)); gap: .6rem; }
    .range-fields input { min-width: 0; }
    .weekday-options { display: flex; flex-wrap: wrap; gap: .25rem .75rem; }
    .weekday-options label { margin: 0; }
    .choice-options { display: flex; flex-direction: column; gap: .25rem; }
    .choice-options label { display: flex; align-items: center; gap: .45rem; margin: .15rem 0; font-weight: 400; }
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
  readonly endpoints = ['from', 'to'];
  readonly isRange = isRange;
  readonly isChoice = isChoice;
  readonly isMultiChoice = isMultiChoice;
  readonly isRadioChoice = isRadioChoice;
  readonly inputType = parameterInputType;

  choices(): string[] { return parseChoiceValues(this.parameter().optionValues); }

  selectedChoice(choice: string): boolean { return String(this.control().value).split(',').includes(choice); }

  toggleChoice(choice: string, checked: boolean): void {
    if (this.disabled()) return;
    const selected = new Set(String(this.control().value).split(',').filter(Boolean));
    checked ? selected.add(choice) : selected.delete(choice);
    this.control().setValue(this.choices().filter(value => selected.has(value)).join(','));
    this.control().markAsDirty();
    this.control().markAsTouched();
  }

  minimum(): string | number | null {
    switch (baseType(this.parameter().type)) {
      case 'YEAR': return 1;
      case 'YEAR_MONTH': return '0001-01';
      default: return this.parameter().minimum;
    }
  }

  maximum(): string | number | null {
    switch (baseType(this.parameter().type)) {
      case 'YEAR': return 9999;
      case 'YEAR_MONTH': return '9999-12';
      default: return this.parameter().maximum;
    }
  }

  rangeValue(index: number): string { return String(this.control().value).split('/')[index] ?? ''; }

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