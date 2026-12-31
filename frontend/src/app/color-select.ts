import { Component, ElementRef, afterRenderEffect, effect, inject, input, signal, viewChild } from '@angular/core';
import { FormControl } from '@angular/forms';

@Component({
  selector: 'app-color-select',
  host: { '(document:click)': 'outsideClick($event)', '(focusout)': 'focusOut($event)' },
  template: `
    <div class="query-color-selector">
      <button #trigger type="button" class="query-color-trigger" role="combobox" [id]="id()"
        [disabled]="isDisabled()" aria-haspopup="listbox" aria-required="true"
        [attr.aria-expanded]="expanded()" [attr.aria-controls]="id() + '-options'"
        [attr.aria-labelledby]="id() + '-label'" [attr.aria-describedby]="describedBy()"
        [attr.aria-activedescendant]="activeOptionId()"
        [attr.aria-valuetext]="selectedColor()?.rbg ?? 'Select a color'"
        [attr.aria-invalid]="control().touched && control().invalid ? 'true' : null"
        (click)="toggle()" (keydown)="onKeydown($event)">
        @if (selectedColor(); as color) {
          <span class="query-color-swatch" [style.--query-color]="color.rbg" aria-hidden="true"></span>
        } @else {
          <span>Select a color</span>
        }
        <span class="query-color-arrow" aria-hidden="true">▾</span>
      </button>
      @if (expanded()) {
        <ul class="query-color-options" role="listbox" [id]="id() + '-options'"
          [attr.aria-labelledby]="id() + '-label'" (mousedown)="$event.preventDefault()">
          @for (color of colors(); track color.id; let index = $index) {
            <li class="query-color-option" role="option" [id]="id() + '-option-' + color.id"
              [attr.aria-label]="color.rbg"
              [attr.aria-selected]="control().value === color.id"
              [class.query-color-option--active]="activeIndex() === index"
              (mouseenter)="activeIndex.set(index)" (click)="choose(index)">
              <span class="query-color-swatch" [style.--query-color]="color.rbg" aria-hidden="true"></span>
              @if (control().value === color.id) { <span class="query-color-check" aria-hidden="true">✓</span> }
            </li>
          }
        </ul>
      }
    </div>
  `
})
export class ColorSelect {
  readonly id = input.required<string>();
  readonly describedBy = input('');
  readonly colors = input.required<readonly { id: number; rbg: string }[]>();
  readonly control = input.required<FormControl<number | null>>();
  readonly disabled = input(false);
  readonly opened = signal(false);
  readonly activeIndex = signal(0);
  private readonly element: ElementRef<HTMLElement> = inject(ElementRef);
  private readonly trigger = viewChild<ElementRef<HTMLButtonElement>>('trigger');
  private search = '';
  private searchedAt = 0;

  constructor() {
    effect(() => { if (this.disabled() || !this.colors().length) this.opened.set(false); });
    afterRenderEffect(() => {
      this.activeIndex();
      if (this.expanded()) this.element.nativeElement.querySelector<HTMLElement>('.query-color-option--active')
        ?.scrollIntoView?.({ block: 'nearest' });
    });
  }

  selectedColor() { return this.colors().find(color => color.id === this.control().value); }
  isDisabled(): boolean { return this.disabled() || this.control().disabled || !this.colors().length; }
  expanded(): boolean { return this.opened() && !this.isDisabled(); }
  activeOptionId(): string | null {
    const color = this.colors()[this.activeIndex()];
    return this.expanded() && color ? `${this.id()}-option-${color.id}` : null;
  }

  toggle(): void {
    if (this.expanded()) this.opened.set(false); else this.open();
  }

  private open(): void {
    if (this.isDisabled()) return;
    this.activeIndex.set(Math.max(0, this.colors().findIndex(color => color.id === this.control().value)));
    this.search = '';
    this.opened.set(true);
  }

  choose(index: number): void {
    const color = this.colors()[index];
    if (this.isDisabled() || !color) return;
    this.control().setValue(color.id);
    this.control().markAsDirty();
    this.control().markAsTouched();
    this.opened.set(false);
    this.trigger()?.nativeElement.focus();
  }

  onKeydown(event: KeyboardEvent): void {
    if (this.isDisabled()) return;
    const wasExpanded = this.expanded();
    switch (event.key) {
      case 'ArrowDown':
      case 'ArrowUp':
      case 'ArrowLeft':
      case 'ArrowRight':
        event.preventDefault();
        if (!wasExpanded) this.open();
        else this.activeIndex.update(index => Math.max(0, Math.min(this.colors().length - 1,
          index + (event.key === 'ArrowDown' ? 10 : event.key === 'ArrowUp' ? -10 : event.key === 'ArrowRight' ? 1 : -1))));
        break;
      case 'Home':
      case 'End':
        event.preventDefault();
        if (!wasExpanded) this.open();
        this.activeIndex.set(event.key === 'Home' ? 0 : this.colors().length - 1);
        break;
      case 'Enter':
      case ' ':
        event.preventDefault();
        if (wasExpanded) this.choose(this.activeIndex()); else this.open();
        break;
      case 'Escape':
        if (wasExpanded) { event.preventDefault(); event.stopPropagation(); this.opened.set(false); }
        break;
      case 'Tab':
        this.opened.set(false);
        break;
      default:
        if (event.ctrlKey || event.metaKey || event.altKey || !/^[#0-9a-f]$/i.test(event.key)) return;
        event.preventDefault();
        if (!wasExpanded) this.open();
        this.search = (Date.now() - this.searchedAt < 700 ? this.search : '') + event.key.toLowerCase();
        this.searchedAt = Date.now();
        const index = this.colors().findIndex(color => color.rbg.toLowerCase().replace(/^#/, '').startsWith(this.search.replace(/^#/, '')));
        if (index >= 0) this.activeIndex.set(index);
    }
  }

  outsideClick(event: MouseEvent): void {
    if (this.expanded() && !this.element.nativeElement.contains(event.target as Node)) {
      this.opened.set(false);
      this.control().markAsTouched();
    }
  }

  focusOut(event: FocusEvent): void {
    if (!this.element.nativeElement.contains(event.relatedTarget as Node | null)) {
      this.opened.set(false);
      this.control().markAsTouched();
    }
  }
}