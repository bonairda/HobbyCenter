import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';
import { LedgerStatsView } from '../../api/models/ledger-stats-view';
import { LedgerWorthPointView } from '../../api/models/ledger-worth-point-view';
import { LanguageService } from '../../core/i18n/language.service';
import { MoneyMove } from '../../shared/money-move';
import { PairChart, PairPoint } from '../../shared/pair-chart';
import { LedgerStore } from './ledger-store';

/** Lo pagado frente a lo que vale lo que queda por vender (ADR-380): el total y cómo ha ido día a día. */
@Component({
  selector: 'hc-ledger-worth',
  imports: [MoneyMove, PairChart, TranslocoDirective],
  template: `
    <section *transloco="let t" [attr.aria-label]="t('ledger.worth.title')">
      <h2>{{ t('ledger.worth.title') }}</h2>
      <hc-money-move
        class="big"
        [was]="stats().openValuedCostCents"
        [now]="stats().openValueCents"
        [currency]="stats().currency"
        [wasLabel]="t('ledger.worth.paid')"
        [nowLabel]="t('ledger.worth.today')"
      />
      @if (points().length > 1) {
        <hc-pair-chart
          compare
          [points]="points()"
          [currency]="stats().currency"
          [outLabel]="t('ledger.worth.paid')"
          [inLabel]="t('ledger.worth.value')"
        />
      } @else if (days()) {
        <p>{{ t('money.worthSoon') }}</p>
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
    h2 {
      margin: 0 0 12px;
      font: var(--mat-sys-title-medium);
    }
    hc-pair-chart {
      margin-top: 16px;
    }
    p {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class LedgerWorth {
  private readonly language = inject(LanguageService);
  readonly store = input.required<LedgerStore>();
  readonly stats = input.required<LedgerStatsView>();
  readonly hobby = input<string>();
  /** Sube cuando cambia algo del cuaderno. */
  readonly version = input(0);
  protected readonly days = signal<LedgerWorthPointView[] | null>(null);
  private asked = 0;

  protected readonly points = computed<PairPoint[]>(() => {
    const day = new Intl.DateTimeFormat(this.language.current(), { dateStyle: 'medium' });
    return (this.days() ?? []).map((d) => ({
      key: d.day,
      day: d.day,
      label: day.format(new Date(d.day + 'T00:00')),
      out: d.paidCents,
      in: d.valueCents,
    }));
  });

  constructor() {
    effect(() => {
      const store = this.store();
      const q = { hobby: this.hobby(), currency: this.stats().currency };
      this.version();
      const turn = ++this.asked;
      untracked(() =>
        store
          .worth(q)
          .catch(() => [])
          .then((days) => {
            if (turn === this.asked) this.days.set(days);
          }),
      );
    });
  }
}
