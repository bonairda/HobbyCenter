import { Component, computed, inject, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { LanguageService } from '../core/i18n/language.service';

/**
 * Una fecha que casi siempre se deja o se pone de un toque (ADR-299): su nombre y el día, no una casilla
 * con «dd/mm/aaaa». Se pulsa en cualquier parte y sale el calendario del dispositivo.
 */
@Component({
  selector: 'hc-date-pill',
  imports: [MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    <span class="pill" [class.set]="value()" *transloco="let t">
      <mat-icon aria-hidden="true">{{ value() ? 'event_available' : 'event' }}</mat-icon>
      <span class="text" aria-hidden="true">
        <small>{{ label() }}</small>
        {{ shown() ?? t('datePill.none') }}
      </span>
      <input
        #box
        type="date"
        [value]="value() ?? ''"
        [attr.aria-label]="label()"
        (click)="open(box)"
        (change)="changed.emit(box.value || null)"
      />
      @if (value()) {
        <button
          mat-icon-button
          type="button"
          (click)="changed.emit(null)"
          [attr.aria-label]="t('datePill.clear', { label: label() })"
        >
          <mat-icon>close</mat-icon>
        </button>
      }
    </span>
  `,
  styles: `
    :host {
      display: block;
      min-width: 0;
    }
    .pill {
      position: relative;
      display: flex;
      align-items: center;
      gap: 10px;
      box-sizing: border-box;
      min-height: 52px;
      padding: 4px 4px 4px 12px;
      border-radius: var(--hc-control-radius);
      background: var(--hc-piece);
      box-shadow: var(--hc-piece-edge);
      &:has(input:focus-visible) {
        outline: 2px solid var(--mat-sys-primary);
        outline-offset: 2px;
      }
    }
    .text {
      flex: 1;
      min-width: 0;
      font: var(--mat-sys-label-large);
    }
    small {
      display: block;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-label-small);
    }
    .pill:not(.set) .text {
      color: var(--mat-sys-on-surface-variant);
    }
    mat-icon {
      flex: none;
      color: var(--mat-sys-primary);
    }
    /* La casilla de verdad, encima e invisible: teclado, lector de pantalla y calendario del móvil */
    input {
      position: absolute;
      inset: 0;
      width: 100%;
      height: 100%;
      opacity: 0;
      cursor: pointer;
    }
    button {
      position: relative;
      z-index: 1;
      flex: none;
    }
  `,
})
export class DatePill {
  private readonly language = inject(LanguageService);
  readonly label = input.required<string>();
  /** aaaa-mm-dd */
  readonly value = input<string | null | undefined>(null);
  readonly changed = output<string | null>();

  protected readonly shown = computed(() => {
    const [y, m, d] = (this.value() ?? '').split('-').map(Number);
    if (!d) return null;
    return new Date(y, m - 1, d).toLocaleDateString(this.language.current(), {
      day: 'numeric',
      month: 'short',
      year: 'numeric',
    });
  });

  protected open(box: HTMLInputElement): void {
    try {
      box.showPicker();
    } catch {
      // Donde no se puede abrir así, se abre solo o se escribe
    }
  }
}
