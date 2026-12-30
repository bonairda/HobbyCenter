import { Component, computed, inject, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { LanguageService } from '../core/i18n/language.service';
import { money } from './money';
import { MoneyDelta } from './money-delta';

/**
 * De cuánto a cuánto (ADR-380): los dos importes, la diferencia y una línea del uno al otro, verde si ha
 * subido y roja si ha bajado. Con la misma `scale`, varias se comparan entre sí.
 */
@Component({
  selector: 'hc-money-move',
  imports: [MatIconModule, MoneyDelta],
  template: `
    <span class="nums">
      <span class="was">
        @if (wasLabel()) {
          <small>{{ wasLabel() }}</small>
        }
        {{ fmt(was()) }}</span
      >
      <mat-icon aria-hidden="true">arrow_forward</mat-icon>
      <strong>
        @if (nowLabel()) {
          <small>{{ nowLabel() }}</small>
        }
        {{ fmt(now()) }}</strong
      >
      <hc-money-delta gain [now]="now()" [before]="was()" [currency]="currency()" />
    </span>
    <span class="rail" aria-hidden="true">
      <i class="line" [style.left.%]="from()" [style.width.%]="to() - from()"></i>
      <i class="dot then" [style.left.%]="at(was())"></i>
      <i class="dot" [style.left.%]="at(now())"></i>
    </span>
  `,
  styles: `
    :host {
      --move: var(--mat-sys-outline);
      display: block;
      min-width: 0;
      font-variant-numeric: tabular-nums;
    }
    :host(.up) {
      --move: var(--hc-gain);
    }
    :host(.down) {
      --move: var(--hc-loss);
    }
    .nums {
      display: flex;
      flex-wrap: wrap;
      align-items: flex-end;
      gap: 0 6px;
      white-space: nowrap;
      mat-icon {
        width: 16px;
        height: 20px;
        font-size: 16px;
        line-height: 20px;
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .was,
    strong {
      display: flex;
      flex-direction: column;
      font: var(--mat-sys-body-medium);
      color: var(--mat-sys-on-surface-variant);
    }
    strong {
      font: var(--mat-sys-title-small);
      color: var(--mat-sys-on-surface);
    }
    :host(.big) strong {
      font: var(--mat-sys-title-large);
    }
    :host(.big) .was {
      font: var(--mat-sys-title-medium);
    }
    small {
      font: var(--mat-sys-label-small);
      color: var(--mat-sys-on-surface-variant);
    }
    hc-money-delta {
      margin-left: auto;
    }
    .rail {
      position: relative;
      display: block;
      height: 4px;
      margin: 8px 6px 6px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-surface-container-highest);
    }
    .line {
      position: absolute;
      inset-block: 0;
      background: var(--move);
    }
    .dot {
      position: absolute;
      top: 50%;
      box-sizing: border-box;
      width: 12px;
      height: 12px;
      border-radius: 50%;
      transform: translate(-50%, -50%);
      background: var(--move);
      box-shadow: 0 0 0 2px var(--mat-sys-surface);
      &.then {
        width: 10px;
        height: 10px;
        border: 2px solid var(--move);
        background: var(--mat-sys-surface);
      }
    }
  `,
  host: { '[class.up]': 'now() > was()', '[class.down]': 'now() < was()' },
})
export class MoneyMove {
  private readonly language = inject(LanguageService);
  readonly was = input.required<number>();
  readonly now = input.required<number>();
  readonly currency = input.required<string>();
  readonly wasLabel = input('');
  readonly nowLabel = input('');
  /** Hasta dónde llega la línea; sin él, hasta el mayor de los dos. */
  readonly scale = input<number | null>(null);
  protected readonly from = computed(() => this.at(Math.min(this.was(), this.now())));
  protected readonly to = computed(() => this.at(Math.max(this.was(), this.now())));

  protected at(cents: number): number {
    const max = this.scale() || Math.max(this.was(), this.now(), 1);
    return Math.min(100, Math.max(0, (cents * 100) / max));
  }

  protected fmt(cents: number): string {
    return money(cents, this.currency(), this.language.current());
  }
}
