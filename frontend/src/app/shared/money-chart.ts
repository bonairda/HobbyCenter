import {
  booleanAttribute,
  Component,
  computed,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';
import { LanguageService } from '../core/i18n/language.service';
import { money } from './money';

/** Un punto de la gráfica: su importe en céntimos, o null si ese periodo no se sabe. */
export interface MoneyPoint {
  key: string;
  /** Bajo el eje; corta. */
  short: string;
  /** Entera, en el recuadro que sale al señalarla. */
  label: string;
  cents: number | null;
  /** Otra línea del recuadro («3 compras»). */
  note?: string;
}

/** Escalones redondos para el eje: los que cubren de {@code min} a {@code max}. */
export function ticks(min: number, max: number): number[] {
  if (max <= min) max = min + 100;
  const raw = (max - min) / 3;
  const power = 10 ** Math.floor(Math.log10(raw));
  const step = [1, 2, 2.5, 5, 10].map((n) => n * power).find((s) => s >= raw)!;
  const out = [Math.floor(min / step) * step];
  while (out[out.length - 1] < max) out.push(out[out.length - 1] + step);
  return out;
}

/**
 * Importes por periodos (ADR-194): barras para lo gastado, línea para lo que vale. Cada columna se
 * señala con el ratón, el dedo o el teclado y dice su importe; con `pickable`, pulsarla la elige.
 */
@Component({
  selector: 'hc-money-chart',
  imports: [TranslocoDirective],
  template: `
    <div class="plot" *transloco="let t" [class.compact]="compact()" (mouseleave)="over.set(null)">
      @if (!compact()) {
        <div class="axis" aria-hidden="true">
          @for (v of scale(); track v) {
            <span [style.bottom.%]="at(v)">{{ axis(v) }}</span>
          }
        </div>
      }
      <div class="area">
        @if (!compact()) {
          @for (v of scale(); track v) {
            <i class="grid" [style.bottom.%]="at(v)"></i>
          }
        }
        @if (kind() === 'line') {
          <svg viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
            @for (s of lines(); track $index) {
              <polygon [attr.points]="s.area" />
              <polyline [attr.points]="s.line" />
            }
          </svg>
        }
        @for (p of points(); track p.key; let i = $index) {
          <button
            type="button"
            class="col"
            [class.on]="p.key === selected()"
            [class.over]="over() === i"
            [attr.aria-label]="
              p.label + ': ' + (p.cents === null ? t('money.unknown') : fmt(p.cents))
            "
            [attr.aria-pressed]="pickable() ? p.key === selected() : null"
            (mouseenter)="over.set(i)"
            (focus)="over.set(i)"
            (blur)="over.set(null)"
            (click)="pickable() ? picked.emit(p.key) : over.set(i)"
          >
            @if (p.cents !== null) {
              @if (kind() === 'bars') {
                <span
                  class="bar"
                  [class.zero]="!p.cents"
                  [class.gain]="signed() && p.cents > 0"
                  [class.loss]="signed() && p.cents < 0"
                  [style.bottom.%]="at(min(p.cents, 0))"
                  [style.height.%]="at(max(p.cents, 0)) - at(min(p.cents, 0))"
                ></span>
              } @else {
                <span
                  class="dot"
                  [class.last]="i === points().length - 1"
                  [style.bottom.%]="at(p.cents)"
                ></span>
              }
            }
          </button>
        }
        @if (signed() && scale()[0] < 0) {
          <i class="base" [style.bottom.%]="at(0)"></i>
        }
        @if (reference(); as r) {
          <i class="ref" [style.bottom.%]="at(r.cents)"
            ><span>{{ r.label }} {{ fmt(r.cents) }}</span></i
          >
        }
        @if (shown(); as s) {
          <div
            class="tip"
            [class.left]="s.i > points().length / 2"
            [style.left.%]="((s.i + 0.5) * 100) / points().length"
          >
            <strong>{{ s.p.cents === null ? t('money.unknown') : fmt(s.p.cents) }}</strong>
            <span>{{ s.p.label }}</span>
            @if (s.p.note) {
              <span>{{ s.p.note }}</span>
            }
          </div>
        }
      </div>
      <div class="labels" aria-hidden="true">
        @for (p of points(); track p.key) {
          <span [class.on]="p.key === selected()">{{ p.short }}</span>
        }
      </div>
    </div>
  `,
  styles: `
    :host {
      display: block;
      container-type: inline-size;
    }
    .plot {
      --mark: var(--hc-accent, var(--mat-sys-primary));
      display: grid;
      grid-template-columns: auto 1fr;
      gap: 4px 8px;
      &.compact {
        /* Llena el alto que le den */
        height: 100%;
        grid-template-columns: 1fr;
        grid-template-rows: 1fr auto;
        .area {
          height: auto;
          min-height: 40px;
        }
        .labels {
          grid-column: 1;
        }
      }
    }
    .axis {
      position: relative;
      min-width: 52px;
      margin-top: 8px;
      span {
        position: absolute;
        right: 0;
        transform: translateY(50%);
        font: var(--mat-sys-label-small);
        color: var(--mat-sys-on-surface-variant);
        font-variant-numeric: tabular-nums;
        white-space: nowrap;
      }
    }
    .area {
      position: relative;
      height: var(--chart-height, 180px);
      display: flex;
      margin-top: 8px;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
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
      polyline {
        fill: none;
        stroke: var(--mark);
        stroke-width: 2;
        stroke-linejoin: round;
        stroke-linecap: round;
        vector-effect: non-scaling-stroke;
      }
      polygon {
        fill: var(--mark);
        opacity: 0.1;
      }
    }
    .col {
      position: relative;
      flex: 1;
      min-width: 0;
      padding: 0 1px;
      border: 0;
      background: none;
      display: flex;
      justify-content: center;
      align-items: flex-end;
      cursor: pointer;
      color: inherit;
      &.over {
        background: color-mix(in srgb, var(--mat-sys-on-surface) 6%, transparent);
      }
      &:focus-visible {
        outline: 2px solid var(--mat-sys-primary);
        outline-offset: -2px;
      }
    }
    .bar {
      position: absolute;
      width: calc(100% - 2px);
      max-width: 24px;
      min-height: 3px;
      border-radius: var(--hc-radius-sm) var(--hc-radius-sm) 0 0;
      background: color-mix(in srgb, var(--mark) 60%, var(--mat-sys-surface));
      &.zero {
        min-height: 0;
      }
    }
    /* Ganar o perder: hacia arriba o hacia abajo del cero, además del color */
    .gain {
      background: light-dark(#0b6b2b, #7ddc95);
    }
    .loss {
      border-radius: 0 0 var(--hc-radius-sm) var(--hc-radius-sm);
      background: light-dark(#b3261e, #ffb4ab);
    }
    .base {
      position: absolute;
      inset-inline: 0;
      border-top: 1px solid var(--mat-sys-outline);
      pointer-events: none;
    }
    .on > .bar {
      background: var(--mark);
    }
    .dot {
      position: absolute;
      left: 50%;
      width: 8px;
      height: 8px;
      border-radius: 50%;
      transform: translate(-50%, 50%);
      background: var(--mark);
      box-shadow: 0 0 0 2px var(--mat-sys-surface);
      opacity: 0;
    }
    .dot.last,
    .on > .dot,
    .over > .dot {
      opacity: 1;
    }
    .ref {
      position: absolute;
      inset-inline: 0;
      border-top: 1.5px dashed var(--mat-sys-on-surface-variant);
      pointer-events: none;
      font-style: normal;
      span {
        position: absolute;
        left: 0;
        bottom: 2px;
        padding: 0 4px;
        border-radius: var(--hc-radius-sm);
        background: color-mix(in srgb, var(--mat-sys-surface) 80%, transparent);
        font: var(--mat-sys-label-small);
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .tip {
      position: absolute;
      top: 0;
      z-index: 1;
      margin-left: 14px;
      padding: 6px 10px;
      display: flex;
      flex-direction: column;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-inverse-surface);
      color: var(--mat-sys-inverse-on-surface);
      font: var(--mat-sys-label-small);
      white-space: nowrap;
      pointer-events: none;
      strong {
        font: var(--mat-sys-title-small);
      }
      &.left {
        transform: translateX(-100%);
        margin-left: -14px;
      }
    }
    .labels {
      grid-column: 2;
      display: flex;
      span {
        flex: 1;
        min-width: 0;
        text-align: center;
        font: var(--mat-sys-label-small);
        color: var(--mat-sys-on-surface-variant);
        white-space: nowrap;
        &.on {
          color: var(--mat-sys-on-surface);
          font-weight: 700;
        }
      }
    }
    /* En estrecho, una etiqueta de cada dos: no se pisan */
    @container (max-width: 480px) {
      .labels span:nth-last-child(even) {
        visibility: hidden;
      }
    }
  `,
})
export class MoneyChart {
  private readonly language = inject(LanguageService);
  readonly points = input.required<MoneyPoint[]>();
  readonly currency = input.required<string>();
  readonly kind = input<'bars' | 'line'>('bars');
  readonly selected = input<string | null>(null);
  readonly pickable = input(false);
  readonly compact = input(false);
  /** Barras de ganancias y pérdidas, a los dos lados del cero. */
  readonly signed = input(false, { transform: booleanAttribute });
  protected readonly min = Math.min;
  protected readonly max = Math.max;
  /** Línea discontinua con un valor de referencia (la media). */
  readonly reference = input<{ label: string; cents: number } | null>(null);
  readonly picked = output<string>();
  protected readonly over = signal<number | null>(null);

  protected readonly shown = computed(() => {
    const i = this.over();
    const p = i === null ? undefined : this.points()[i];
    return p ? { i: i!, p } : null;
  });

  protected readonly scale = computed(() => {
    const known = this.points().flatMap((p) => (p.cents === null ? [] : [p.cents]));
    const max = Math.max(0, ...known, this.reference()?.cents ?? 0);
    if (this.kind() === 'bars' || !known.length) {
      return ticks(this.signed() ? Math.min(0, ...known) : 0, max);
    }
    // Lo que vale no empieza en cero: se vería plano
    const min = Math.min(...known);
    const room = Math.max((max - min) * 0.15, max * 0.02);
    return ticks(min < 0 ? min - room : Math.max(0, min - room), max + room);
  });

  /** Tramos seguidos: un periodo sin apuntar corta la línea, no se inventa. */
  protected readonly lines = computed(() => {
    const n = this.points().length;
    // Con ganancias y pérdidas, lo relleno sale del cero
    const base = 100 - Math.max(0, this.at(this.signed() ? 0 : this.scale()[0]));
    const runs: [number, number][][] = [[]];
    this.points().forEach((p, i) => {
      if (p.cents === null) runs.push([]);
      else runs[runs.length - 1].push([((i + 0.5) * 100) / n, 100 - this.at(p.cents)]);
    });
    return runs
      .filter((r) => r.length > 1)
      .map((r) => {
        const line = r.map(([x, y]) => `${x.toFixed(2)},${y.toFixed(2)}`).join(' ');
        return { line, area: `${r[0][0]},${base} ${line} ${r[r.length - 1][0]},${base}` };
      });
  });

  protected at(cents: number): number {
    const s = this.scale();
    return ((cents - s[0]) * 100) / (s[s.length - 1] - s[0]);
  }

  protected fmt(cents: number): string {
    return money(cents, this.currency(), this.language.current());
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
