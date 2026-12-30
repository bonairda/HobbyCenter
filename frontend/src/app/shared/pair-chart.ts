import { booleanAttribute, Component, computed, inject, input, signal } from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';
import { LanguageService } from '../core/i18n/language.service';
import { money } from './money';
import { ticks } from './money-chart';

/** Un punto de las dos series: lo que se pone (`out`) y lo que se tiene o se recibe (`in`), en céntimos. */
export interface PairPoint {
  key: string;
  /** Entera, en el recuadro que sale al señalarlo. */
  label: string;
  /** Bajo el eje, si cabe. */
  short?: string;
  /** Día (aaaa-mm-dd), en las líneas: los días sin cambios también ocupan. */
  day?: string;
  out: number;
  in: number;
}

type Point = [number, number];

/** Los trozos entre las dos líneas, separados donde se cruzan: por encima se gana y por debajo se pierde. */
export function bands(
  points: { x: number; out: number; in: number }[],
): { gain: boolean; points: Point[] }[] {
  const out: { gain: boolean; top: Point[]; bottom: Point[] }[] = [];
  const start = (gain: boolean, at: Point) => out.push({ gain, top: [at], bottom: [at] });
  points.forEach((p, i) => {
    const diff = p.in - p.out;
    const last = out[out.length - 1];
    if (!last) {
      out.push({ gain: diff >= 0, top: [[p.x, p.in]], bottom: [[p.x, p.out]] });
      return;
    }
    const gain = diff === 0 ? last.gain : diff > 0;
    if (gain !== last.gain) {
      const q = points[i - 1];
      const before = q.in - q.out;
      const k = before / (before - diff);
      const cross: Point = [q.x + (p.x - q.x) * k, q.in + (p.in - q.in) * k];
      last.top.push(cross);
      last.bottom.push(cross);
      start(gain, cross);
    }
    const now = out[out.length - 1];
    now.top.push([p.x, p.in]);
    now.bottom.push([p.x, p.out]);
  });
  return out
    .filter((b) => b.top.length > 1)
    .map((b) => ({ gain: b.gain, points: [...b.top, ...b.bottom.reverse()] }));
}

/**
 * Dos importes a la vez (ADR-380), siempre con los mismos colores: naranja lo que se pone y azul lo que se
 * recibe o vale. Barras por meses o líneas por días, con lo ganado o perdido entre las dos.
 */
@Component({
  selector: 'hc-pair-chart',
  imports: [TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <div class="legend">
        <span class="out">{{ outLabel() }}</span>
        <span class="in">{{ inLabel() }}</span>
      </div>
      <div class="plot">
        <div class="axis" aria-hidden="true">
          @for (v of scale(); track v) {
            <span [style.bottom.%]="y(v)">{{ axis(v) }}</span>
          }
        </div>
        <div
          class="area"
          tabindex="0"
          role="img"
          [attr.aria-label]="label() || outLabel() + ' · ' + inLabel()"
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
          @if (shown(); as s) {
            <i
              class="cross"
              [class.wide]="kind() === 'bars'"
              [style.left.%]="s.x"
              [style.width.%]="kind() === 'bars' ? 100 / points().length : null"
            ></i>
          }
          @if (kind() === 'lines') {
            <svg viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
              @for (b of fill(); track $index) {
                <polygon [class.gain]="b.gain" [attr.points]="b.points" />
              }
              <polyline class="out" [attr.points]="line('out')" />
              <polyline class="in" [attr.points]="line('in')" />
            </svg>
            @if (shown(); as s) {
              <i class="dot out" [style.left.%]="s.x" [style.bottom.%]="y(s.p.out)"></i>
              <i class="dot in" [style.left.%]="s.x" [style.bottom.%]="y(s.p.in)"></i>
            }
          } @else {
            <div class="cols" aria-hidden="true">
              @for (p of points(); track p.key) {
                <span>
                  <i class="bar out" [class.zero]="!p.out" [style.height.%]="y(p.out)"></i>
                  <i class="bar in" [class.zero]="!p.in" [style.height.%]="y(p.in)"></i>
                </span>
              }
            </div>
          }
          @if (shown(); as s) {
            <div class="tip" [class.left]="s.x > 50" [style.left.%]="s.x" role="status">
              <span>{{ s.p.label }}</span>
              <span class="out">{{ outLabel() }} {{ fmt(s.p.out) }}</span>
              <span class="in">{{ inLabel() }} {{ fmt(s.p.in) }}</span>
              @if (compare()) {
                <strong>{{ signed(s.p.in - s.p.out) }}</strong>
              }
            </div>
          }
        </div>
        <div class="under" [class.each]="kind() === 'bars'" aria-hidden="true">
          @if (kind() === 'bars') {
            @for (p of points(); track p.key) {
              <span>{{ p.short }}</span>
            }
          } @else {
            <span>{{ points()[0].label }}</span>
            <span>{{ points()[points().length - 1].label }}</span>
          }
        </div>
      </div>
      <details>
        <summary>{{ t('money.table') }}</summary>
        <div class="table" tabindex="0" role="region" [attr.aria-label]="t('money.table')">
          <table>
            <thead>
              <tr>
                <th>{{ t(kind() === 'bars' ? 'money.periods.MONTH' : 'ledger.trades.day') }}</th>
                <th>{{ outLabel() }}</th>
                <th>{{ inLabel() }}</th>
                @if (compare()) {
                  <th>{{ t('money.difference') }}</th>
                }
              </tr>
            </thead>
            <tbody>
              @for (p of points(); track p.key) {
                <tr>
                  <td>{{ p.label }}</td>
                  <td>{{ fmt(p.out) }}</td>
                  <td>{{ fmt(p.in) }}</td>
                  @if (compare()) {
                    <td>{{ signed(p.in - p.out) }}</td>
                  }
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
      container-type: inline-size;
    }
    .legend {
      display: flex;
      flex-wrap: wrap;
      gap: 4px 16px;
      margin-bottom: 12px;
      font: var(--mat-sys-label-medium);
    }
    .legend span::before,
    .tip .out::before,
    .tip .in::before {
      content: '';
      display: inline-block;
      width: 10px;
      height: 10px;
      margin-right: 6px;
      border-radius: 50%;
    }
    .out::before,
    .dot.out,
    .bar.out {
      background: var(--hc-money-out);
    }
    .in::before,
    .dot.in,
    .bar.in {
      background: var(--hc-money-in);
    }
    .plot {
      display: grid;
      grid-template-columns: auto minmax(0, 1fr);
      gap: 4px 8px;
    }
    .axis {
      position: relative;
      min-width: 52px;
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
      height: var(--chart-height, 200px);
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      touch-action: pan-y;
      &:focus-visible {
        outline: 2px solid var(--mat-sys-primary);
        outline-offset: 4px;
      }
    }
    .grid {
      position: absolute;
      inset-inline: 0;
      border-top: 1px solid color-mix(in srgb, var(--mat-sys-outline-variant) 55%, transparent);
    }
    svg,
    .cols {
      position: absolute;
      inset: 0;
      width: 100%;
      height: 100%;
    }
    polygon {
      fill: var(--hc-loss);
      opacity: 0.18;
      &.gain {
        fill: var(--hc-gain);
      }
    }
    polyline {
      fill: none;
      stroke-width: 2;
      stroke-linejoin: round;
      stroke-linecap: round;
      vector-effect: non-scaling-stroke;
      &.out {
        stroke: var(--hc-money-out);
      }
      &.in {
        stroke: var(--hc-money-in);
      }
    }
    .cols {
      display: flex;
      span {
        flex: 1;
        min-width: 0;
        display: flex;
        align-items: flex-end;
        justify-content: center;
        gap: 2px;
      }
    }
    .bar {
      flex: 0 1 18px;
      min-width: 2px;
      min-height: 3px;
      border-radius: var(--hc-radius-sm) var(--hc-radius-sm) 0 0;
      &.zero {
        min-height: 0;
      }
    }
    .cross {
      position: absolute;
      inset-block: 0;
      border-left: 1px solid var(--mat-sys-outline);
      &.wide {
        border: 0;
        transform: translateX(-50%);
        background: color-mix(in srgb, var(--mat-sys-on-surface) 8%, transparent);
      }
    }
    .dot {
      position: absolute;
      width: 8px;
      height: 8px;
      border-radius: 50%;
      transform: translate(-50%, 50%);
      box-shadow: 0 0 0 2px var(--mat-sys-surface);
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
    .under {
      grid-column: 2;
      display: flex;
      justify-content: space-between;
      font: var(--mat-sys-label-small);
      color: var(--mat-sys-on-surface-variant);
      white-space: nowrap;
      &.each span {
        flex: 1;
        min-width: 0;
        text-align: center;
      }
    }
    summary {
      cursor: pointer;
      margin-top: 12px;
      font: var(--mat-sys-label-large);
    }
    .table {
      overflow-x: auto;
      max-height: 280px;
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
    /* En estrecho, una etiqueta de cada dos: no se pisan */
    @container (max-width: 480px) {
      .each span:nth-last-child(even) {
        visibility: hidden;
      }
    }
  `,
})
export class PairChart {
  private readonly language = inject(LanguageService);
  /** En las líneas, al menos dos. */
  readonly points = input.required<PairPoint[]>();
  readonly currency = input.required<string>();
  /** Cómo se llama cada serie. */
  readonly outLabel = input.required<string>();
  readonly inLabel = input.required<string>();
  readonly kind = input<'lines' | 'bars'>('lines');
  readonly label = input('');
  /** Dice también la diferencia. */
  readonly compare = input(false, { transform: booleanAttribute });
  protected readonly over = signal<number | null>(null);

  protected readonly scale = computed(() => {
    const all = this.points().flatMap((p) => [p.out, p.in]);
    const max = Math.max(...all);
    if (this.kind() === 'bars') return ticks(0, max);
    const min = Math.min(...all);
    const room = Math.max((max - min) * 0.1, max * 0.02, 1);
    return ticks(Math.max(0, min - room), max + room);
  });
  /** Dónde cae cada punto, de 0 a 100. */
  protected readonly xs = computed(() => {
    const points = this.points();
    if (this.kind() === 'bars') return points.map((_, i) => ((i + 0.5) * 100) / points.length);
    const at = points.map((p, i) => (p.day ? Date.parse(p.day) : i));
    const span = at[at.length - 1] - at[0] || 1;
    return at.map((d) => ((d - at[0]) * 100) / span);
  });
  protected readonly shown = computed(() => {
    const i = this.over();
    const p = i === null ? undefined : this.points()[i];
    return p ? { p, x: this.xs()[i!] } : null;
  });
  protected readonly fill = computed(() => {
    const xs = this.xs();
    return bands(this.points().map((p, i) => ({ x: xs[i], out: p.out, in: p.in }))).map((b) => ({
      gain: b.gain,
      points: b.points.map(([x, v]) => this.at(x, v)).join(' '),
    }));
  });

  protected y(cents: number): number {
    const s = this.scale();
    return ((cents - s[0]) * 100) / (s[s.length - 1] - s[0]);
  }

  protected line(serie: 'out' | 'in'): string {
    const xs = this.xs();
    return this.points()
      .map((p, i) => this.at(xs[i], p[serie]))
      .join(' ');
  }

  private at(x: number, cents: number): string {
    return `${x.toFixed(2)},${(100 - this.y(cents)).toFixed(2)}`;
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
    const now = this.over();
    this.over.set(now === null ? (by > 0 ? 0 : last) : Math.min(last, Math.max(0, now + by)));
  }

  protected fmt(cents: number): string {
    return money(cents, this.currency(), this.language.current());
  }

  protected signed(cents: number): string {
    return (cents > 0 ? '+' : '') + this.fmt(cents);
  }

  protected axis(cents: number): string {
    return new Intl.NumberFormat(this.language.current(), {
      style: 'currency',
      currency: this.currency(),
      minimumFractionDigits: 0,
      maximumFractionDigits: this.scale().some((v) => v % 100) ? 2 : 0,
      notation: cents >= 1_000_000 ? 'compact' : 'standard',
    }).format(cents / 100);
  }
}
