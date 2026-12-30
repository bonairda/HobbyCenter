import { Component, computed, inject, input } from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';
import { LedgerTradeView } from '../../api/models/ledger-trade-view';
import { LanguageService } from '../../core/i18n/language.service';
import { money } from '../../shared/money';

/** Un intercambio como una balanza (ADR-380): lo dado a la izquierda y lo recibido a la derecha, entonces y hoy. */
@Component({
  selector: 'hc-trade-scale',
  imports: [TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @for (r of rows(); track r.key) {
        <div class="row">
          <span class="when">{{ t('ledger.trades.' + r.key) }}</span>
          <span class="side out">
            <span class="amount"
              ><span class="cdk-visually-hidden">{{ t('ledger.trades.give') }} </span
              >{{ fmt(r.given) }}</span
            >
            <i [style.width.%]="width(r.given)"></i>
          </span>
          <span class="side in">
            <span class="amount"
              ><span class="cdk-visually-hidden">{{ t('ledger.trades.get') }} </span
              >{{ fmt(r.received) }}</span
            >
            <i [style.width.%]="width(r.received)"></i>
          </span>
          <strong [class.up]="r.diff > 0" [class.down]="r.diff < 0">{{ signed(r.diff) }}</strong>
        </div>
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
      container-type: inline-size;
      font-variant-numeric: tabular-nums;
    }
    .row {
      display: grid;
      grid-template-columns: 64px 1fr 1fr minmax(72px, auto);
      align-items: end;
      gap: 0 2px;
      padding: 4px 0;
    }
    .when {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-label-medium);
    }
    .side {
      display: flex;
      flex-direction: column;
      min-width: 0;
      font: var(--mat-sys-label-medium);
      i {
        height: 10px;
        min-width: 3px;
      }
    }
    .out {
      align-items: flex-end;
      i {
        border-radius: var(--hc-radius-sm) 0 0 var(--hc-radius-sm);
        background: var(--hc-money-out);
      }
      .amount {
        padding-right: 6px;
      }
    }
    .in i {
      border-radius: 0 var(--hc-radius-sm) var(--hc-radius-sm) 0;
      background: var(--hc-money-in);
    }
    .in .amount {
      padding-left: 6px;
    }
    .amount,
    strong {
      white-space: nowrap;
    }
    strong {
      padding-left: 8px;
      text-align: right;
      font: var(--mat-sys-title-small);
    }
    .up {
      color: var(--hc-gain);
    }
    .down {
      color: var(--hc-loss);
    }
    /* En estrecho, cuándo y cuánto encima de la balanza */
    @container (max-width: 420px) {
      .row {
        grid-template-columns: 1fr 1fr;
      }
      strong {
        order: -1;
      }
      .when {
        order: -2;
      }
    }
  `,
})
export class TradeScale {
  private readonly language = inject(LanguageService);
  readonly trade = input.required<LedgerTradeView>();
  protected readonly rows = computed(() => {
    const x = this.trade();
    return [
      { key: 'thatDay', given: x.givenCents, received: x.receivedCents },
      { key: 'nowadays', given: x.givenNowCents, received: x.receivedNowCents },
    ].map((r) => ({ ...r, diff: r.received - r.given }));
  });
  private readonly max = computed(() =>
    Math.max(1, ...this.rows().flatMap((r) => [r.given, r.received])),
  );

  protected width(cents: number): number {
    return (cents * 100) / this.max();
  }

  protected fmt(cents: number): string {
    return money(cents, this.trade().currency, this.language.current());
  }

  protected signed(cents: number): string {
    return (cents > 0 ? '+' : '') + this.fmt(cents);
  }
}
