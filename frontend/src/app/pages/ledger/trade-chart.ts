import { DatePipe } from '@angular/common';
import { Component, computed, inject, input, signal } from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';
import { LedgerTradePointView } from '../../api/models/ledger-trade-point-view';
import { LanguageService } from '../../core/i18n/language.service';
import { money } from '../../shared/money';
import { ticks } from '../../shared/money-chart';

const DAY = 86_400_000;

/** Cómo van valiendo las dos partes de un intercambio desde que se hizo (ADR-203). */
@Component({
  selector: 'hc-trade-chart',
  imports: [DatePipe, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <div class="legend">
        <span class="given">{{ t('ledger.trades.give') }}</span>
        <span class="received">{{ t('ledger.trades.get') }}</span>
      </div>
      <div class="plot">
        <div class="axis" aria-hidden="true">
          @for (v of scale(); track v) {
            <span [style.bottom.%]="y(v)">{{ fmt(v) }}</span>
          }
        </div>
        <div
          class="area"
          tabindex="0"
          role="img"
          [attr.aria-label]="t('ledger.trades.chart')"
          (pointermove)="point($event)"
          (pointerdown)="point($event)"
          (pointerleave)="over.set(null)"
          (blur)="over.set(null)"
          (keydown.arrowleft)="step($event, -1)"
          (keydown.arrowright)="step($event, 1)"
        >
          @for (v of scale(); track v) {
            <i class="grid" [style.bottom.%]="y(v)"></i>
          }
          <svg viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
            <polyline class="given" [attr.points]="line('givenCents')" />
            <polyline class="received" [attr.points]="line('receivedCents')" />
          </svg>
          @if (shown(); as s) {
            <i class="cross" [style.left.%]="s.x"></i>
            <i class="dot given" [style.left.%]="s.x" [style.bottom.%]="y(s.p.givenCents)"></i>
            <i
              class="dot received"
              [style.left.%]="s.x"
              [style.bottom.%]="y(s.p.receivedCents)"
            ></i>
            <div class="tip" [class.left]="s.x > 50" [style.left.%]="s.x" role="status">
              <span>{{ s.p.day | date: 'mediumDate' : undefined : language.current() }}</span>
              <span class="given">{{ t('ledger.trades.give') }} {{ fmt(s.p.givenCents) }}</span>
              <span class="received"
                >{{ t('ledger.trades.get') }} {{ fmt(s.p.receivedCents) }}</span
              >
            </div>
          }
        </div>
        <div class="days" aria-hidden="true">
          <span>{{ points()[0].day | date: 'mediumDate' : undefined : language.current() }}</span>
          <span>{{
            points()[points().length - 1].day | date: 'mediumDate' : undefined : language.current()
          }}</span>
        </div>
      </div>
      <details>
        <summary>{{ t('money.table') }}</summary>
        <div class="table" tabindex="0" role="region" [attr.aria-label]="t('money.table')">
          <table>
            <thead>
              <tr>
                <th>{{ t('ledger.trades.day') }}</th>
                <th>{{ t('ledger.trades.give') }}</th>
                <th>{{ t('ledger.trades.get') }}</th>
              </tr>
            </thead>
            <tbody>
              @for (p of points(); track p.day) {
                <tr>
                  <td>{{ p.day | date: 'mediumDate' : undefined : language.current() }}</td>
                  <td>{{ fmt(p.givenCents) }}</td>
                  <td>{{ fmt(p.receivedCents) }}</td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      </details>
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
      --given: light-dark(#f47230, #e76624);
      --received: light-dark(#257de0, #338ced);
    }
    .legend {
      display: flex;
      gap: 16px;
      margin-bottom: 8px;
      font: var(--mat-sys-label-medium);
    }
    .legend span::before,
    .tip .given::before,
    .tip .received::before {
      content: '';
      display: inline-block;
      width: 10px;
      height: 10px;
      margin-right: 6px;
      border-radius: 50%;
      background: var(--received);
    }
    .legend .given::before,
    .tip .given::before {
      background: var(--given);
    }
    .plot {
      display: grid;
      grid-template-columns: auto 1fr;
      gap: 4px 8px;
    }
    .axis {
      position: relative;
      min-width: 60px;
      span {
        position: absolute;
        right: 0;
        transform: translateY(50%);
        font: var(--mat-sys-label-small);
        color: var(--mat-sys-on-surface-variant);
        white-space: nowrap;
      }
    }
    .area {
      position: relative;
      height: 160px;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      touch-action: pan-y;
    }
    .grid {
      position: absolute;
      inset-inline: 0;
      border-top: 1px solid color-mix(in srgb, var(--mat-sys-outline-variant) 55%, transparent);
    }
    svg {
      position: absolute;
      inset: 0;
      width: 100%;
      height: 100%;
    }
    polyline {
      fill: none;
      stroke-width: 2;
      stroke-linejoin: round;
      stroke-linecap: round;
      vector-effect: non-scaling-stroke;
      &.given {
        stroke: var(--given);
      }
      &.received {
        stroke: var(--received);
      }
    }
    .cross {
      position: absolute;
      inset-block: 0;
      border-left: 1px solid var(--mat-sys-outline);
    }
    .dot {
      position: absolute;
      width: 8px;
      height: 8px;
      border-radius: 50%;
      transform: translate(-50%, 50%);
      box-shadow: 0 0 0 2px var(--mat-sys-surface);
      background: var(--received);
      &.given {
        background: var(--given);
      }
    }
    .tip {
      position: absolute;
      top: 0;
      z-index: 1;
      margin-left: 12px;
      padding: 6px 10px;
      display: flex;
      flex-direction: column;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-inverse-surface);
      color: var(--mat-sys-inverse-on-surface);
      font: var(--mat-sys-label-small);
      white-space: nowrap;
      pointer-events: none;
      &.left {
        transform: translateX(-100%);
        margin-left: -12px;
      }
    }
    .days {
      grid-column: 2;
      display: flex;
      justify-content: space-between;
      font: var(--mat-sys-label-small);
      color: var(--mat-sys-on-surface-variant);
    }
    summary {
      cursor: pointer;
      margin-top: 8px;
      font: var(--mat-sys-label-large);
    }
    .table {
      overflow-x: auto;
      max-height: 240px;
    }
    table {
      width: 100%;
      border-collapse: collapse;
      font-variant-numeric: tabular-nums;
      th,
      td {
        padding: 6px 10px;
        text-align: right;
        white-space: nowrap;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
        &:first-child {
          text-align: left;
        }
      }
    }
  `,
})
export class TradeChart {
  protected readonly language = inject(LanguageService);
  /** Al menos dos. */
  readonly points = input.required<LedgerTradePointView[]>();
  readonly currency = input.required<string>();
  protected readonly over = signal<number | null>(null);

  protected readonly scale = computed(() => {
    const all = this.points().flatMap((p) => [p.givenCents, p.receivedCents]);
    const min = Math.min(...all);
    const max = Math.max(...all);
    const room = Math.max((max - min) * 0.1, max * 0.02, 1);
    return ticks(Math.max(0, min - room), max + room);
  });
  /** Dónde cae cada día, de 0 a 100: los días sin cambios también ocupan. */
  protected readonly xs = computed(() => {
    const at = this.points().map((p) => Date.parse(p.day) / DAY);
    const span = at[at.length - 1] - at[0] || 1;
    return at.map((d) => ((d - at[0]) * 100) / span);
  });
  protected readonly shown = computed(() => {
    const i = this.over();
    const p = i === null ? undefined : this.points()[i];
    return p ? { p, x: this.xs()[i!] } : null;
  });

  protected y(cents: number): number {
    const s = this.scale();
    return ((cents - s[0]) * 100) / (s[s.length - 1] - s[0]);
  }

  protected line(key: 'givenCents' | 'receivedCents'): string {
    return this.points()
      .map((p, i) => `${this.xs()[i].toFixed(2)},${(100 - this.y(p[key])).toFixed(2)}`)
      .join(' ');
  }

  protected fmt(cents: number): string {
    return money(cents, this.currency(), this.language.current());
  }

  protected point(e: PointerEvent): void {
    const box = (e.currentTarget as HTMLElement).getBoundingClientRect();
    const x = ((e.clientX - box.left) * 100) / box.width;
    const xs = this.xs();
    this.over.set(
      xs.reduce((best, v, i) => (Math.abs(v - x) < Math.abs(xs[best] - x) ? i : best), 0),
    );
  }

  protected step(e: Event, by: number): void {
    e.preventDefault();
    const last = this.points().length - 1;
    this.over.update((i) => Math.min(last, Math.max(0, (i ?? last) + by)));
  }
}
