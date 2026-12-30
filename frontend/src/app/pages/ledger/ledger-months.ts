import { Component, computed, inject, input, signal } from '@angular/core';
import { MatChipsModule } from '@angular/material/chips';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { LedgerStatsView } from '../../api/models/ledger-stats-view';
import { LanguageService } from '../../core/i18n/language.service';
import { keepSignals } from '../../core/navigation/back.service';
import { money } from '../../shared/money';
import { MoneyChart, MoneyPoint } from '../../shared/money-chart';
import { periodLabel, periodShort } from '../../shared/money-period';
import { PairChart, PairPoint } from '../../shared/pair-chart';

const VIEWS = ['flow', 'profit', 'total'] as const;

/** Mes a mes en «Compras y ventas» (ADR-380): lo que entra y sale, lo ganado y lo acumulado. */
@Component({
  selector: 'hc-ledger-months',
  imports: [MatChipsModule, MoneyChart, PairChart, TranslocoDirective],
  template: `
    <section *transloco="let t" [attr.aria-label]="t('ledger.byMonth')">
      <div class="top">
        <h2>{{ t('ledger.byMonth') }}</h2>
        <mat-chip-listbox
          class="hc-scroll-chips"
          [attr.aria-label]="t('ledger.show')"
          [value]="view()"
          hideSingleSelectionIndicator
        >
          @for (v of views; track v) {
            <mat-chip-option [value]="v" [selectable]="view() !== v" (click)="view.set(v)">{{
              t('ledger.months.' + v)
            }}</mat-chip-option>
          }
        </mat-chip-listbox>
      </div>
      @if (view() === 'flow') {
        <hc-pair-chart
          kind="bars"
          compare
          [points]="flow()"
          [currency]="stats().currency"
          [outLabel]="t('ledger.spent')"
          [inLabel]="t('ledger.income')"
        />
      } @else if (!stats().soldUnits) {
        <p class="muted">{{ t('ledger.noSales') }}</p>
      } @else if (view() === 'profit') {
        <hc-money-chart signed [points]="profit()" [currency]="stats().currency" />
      } @else {
        <hc-money-chart signed kind="line" [points]="total()" [currency]="stats().currency" />
      }
    </section>
  `,
  styles: `
    section {
      box-sizing: border-box;
      height: 100%;
      min-width: 0;
      padding: 16px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
    }
    .top {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 8px 16px;
      margin-bottom: 12px;
    }
    h2 {
      margin: 0;
      font: var(--mat-sys-title-medium);
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class LedgerMonths {
  private readonly language = inject(LanguageService);
  private readonly i18n = inject(TranslocoService);
  readonly stats = input.required<LedgerStatsView>();
  protected readonly views = VIEWS;
  protected readonly view = signal<(typeof VIEWS)[number]>('flow');

  private readonly months = computed(() => {
    const lang = this.language.current();
    return this.stats().months.map((m) => ({
      ...m,
      key: m.start,
      short: periodShort(m.start, 'MONTH', lang),
      label: periodLabel(m.start, 'MONTH', lang),
    }));
  });
  protected readonly flow = computed<PairPoint[]>(() =>
    this.months().map((m) => ({ ...m, out: m.spentCents, in: m.incomeCents })),
  );
  protected readonly profit = computed<MoneyPoint[]>(() =>
    this.months().map((m) => ({
      ...m,
      cents: m.profitCents,
      note:
        m.spentCents || m.incomeCents
          ? this.i18n.translate('ledger.monthNote', {
              spent: this.fmt(m.spentCents),
              income: this.fmt(m.incomeCents),
            })
          : undefined,
    })),
  );
  protected readonly total = computed<MoneyPoint[]>(() => {
    let sum = 0;
    return this.months().map((m) => ({ ...m, cents: (sum += m.profitCents) }));
  });

  constructor() {
    keepSignals('ledger-months', { view: this.view });
  }

  private fmt(cents: number): string {
    return money(cents, this.stats().currency, this.language.current());
  }
}
