import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../api/api';
import { getItemPriceHistory } from '../api/fn/collection-controller/get-item-price-history';
import { PriceHistoryView } from '../api/models/price-history-view';
import { LanguageService } from '../core/i18n/language.service';
import { money } from './money';
import { MoneyDelta } from './money-delta';

/** Puntos de una línea (SVG) para una serie de valores, en un lienzo de {@code w}×{@code h}. */
export function sparkline(values: number[], w = 240, h = 56): string {
  if (values.length === 0) return '';
  if (values.length === 1) return `0,${h / 2} ${w},${h / 2}`;
  const min = Math.min(...values);
  const max = Math.max(...values);
  const span = max - min || 1;
  return values
    .map((v, i) => {
      const x = (i / (values.length - 1)) * w;
      const y = h - 4 - ((v - min) / span) * (h - 8);
      return `${x.toFixed(1)},${y.toFixed(1)}`;
    })
    .join(' ');
}

/**
 * Valor estimado de un item y su histórico de precio (ADR-100): mediana de las ventas de los
 * últimos 90 días en el mercado y las tiendas, o de lo que se pide si aún no hay ventas. Si lo que
 * vale es lo que dice Cardmarket (ADR-179), solo sale cuando su precio ha cambiado (ADR-194).
 */
@Component({
  selector: 'hc-price-history',
  imports: [DatePipe, MatIconModule, MoneyDelta, TranslocoDirective],
  template: `
    @if (data(); as d) {
      @if (shown(); as e) {
        <section class="price" *transloco="let t">
          <h2>{{ t('valuation.title') }}</h2>
          <div class="row">
            <div>
              <strong class="value">{{ fmt(e.valueCents, e.currency) }}</strong>
              <small class="muted">{{
                t('valuation.basis.' + e.basis, { count: e.samples })
              }}</small>
            </div>
            @if (points(); as pts) {
              <svg
                viewBox="0 0 240 56"
                class="spark"
                role="img"
                [attr.aria-label]="t('valuation.line')"
              >
                <polyline [attr.points]="pts" />
              </svg>
            }
          </div>
          @if (change(); as c) {
            <hc-money-delta gain [now]="c.now" [before]="c.before" [currency]="e.currency">{{
              t('valuation.since', {
                day: (c.day | date: 'mediumDate' : undefined : language.current()),
              })
            }}</hc-money-delta>
          }
          <p class="muted small">{{ t('valuation.hint') }}</p>
        </section>
      }
    }
  `,
  styles: `
    .row {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 16px;
    }
    .value {
      display: block;
      font: var(--mat-sys-headline-small);
      color: var(--mat-sys-primary);
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .spark {
      width: 240px;
      height: 56px;
      polyline {
        fill: none;
        stroke: var(--mat-sys-primary);
        stroke-width: 2.5;
        stroke-linejoin: round;
        stroke-linecap: round;
      }
    }
  `,
})
export class PriceHistory {
  private readonly api = inject(Api);
  protected readonly language = inject(LanguageService);
  readonly itemId = input.required<string>();
  protected readonly data = signal<PriceHistoryView | null>(null);
  /** El precio de Cardmarket ya sale en la ficha de la carta: aquí solo lo que sale de HobbyCenter. */
  protected readonly shown = computed(() => {
    const e = this.data()?.estimate;
    return e && (e.basis !== 'MARKET' || this.change()) ? e : null;
  });
  protected readonly points = computed(() => {
    const d = this.data();
    const line =
      (d?.days.length ?? 0) >= 2
        ? d!.days.map((x) => x.valueCents)
        : (d?.weeks ?? []).map((w) => w.medianCents);
    return line.length >= 2 ? sparkline(line) : null;
  });

  /** Cuánto ha cambiado desde que se apunta su precio (ADR-194). */
  protected readonly change = computed(() => {
    const days = this.data()?.days ?? [];
    return days.length < 2
      ? null
      : {
          now: days[days.length - 1].valueCents,
          before: days[0].valueCents,
          day: days[0].day,
        };
  });

  constructor() {
    effect(() => {
      const id = this.itemId();
      untracked(() =>
        this.api
          .invoke(getItemPriceHistory, { itemId: id })
          .then((d) => this.data.set(d))
          .catch(() => this.data.set(null)),
      );
    });
  }

  protected fmt(cents: number, currency: string): string {
    return money(cents, currency, this.language.current());
  }
}
