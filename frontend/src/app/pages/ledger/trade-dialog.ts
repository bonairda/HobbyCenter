import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';
import { LedgerTradeLineRequest } from '../../api/models/ledger-trade-line-request';
import { LedgerTradeLineView } from '../../api/models/ledger-trade-line-view';
import { LedgerTradeRequest } from '../../api/models/ledger-trade-request';
import { LedgerTradeView } from '../../api/models/ledger-trade-view';
import { RecordPreferences } from '../../core/collection/record-preferences.service';
import { problemKey } from '../../core/errors/problem';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { LanguageService } from '../../core/i18n/language.service';
import { money } from '../../shared/money';
import { cents, today } from './day';
import { DealBalance, DealPrice, DealTag, Table, tradePercent, dealKind } from './deal';
import { draft, DraftLine, LedgerLines, worth } from './ledger-lines';
import { LedgerScopePicker, scopeMissing, startScope } from './ledger-scope';

export interface TradeDialogData {
  personal: boolean;
  /** El que se corrige; sin él, uno nuevo. */
  trade?: LedgerTradeView;
  /** Ya puesto en lo que doy. */
  give?: DraftLine;
  /** El sitio del último intercambio, si fue hoy: en un evento se hacen varios seguidos. */
  place?: string;
  hobby?: string;
  /** Vender varias cosas de una vez: sin nada que recibir más que el dinero (ADR-276). */
  sale?: boolean;
  save: (body: LedgerTradeRequest) => Promise<LedgerTradeView>;
}

/** Una línea guardada, con sus precios de aquel día ya escritos: solo cambian si se tocan. */
function saved(l: LedgerTradeLineView): DraftLine {
  return draft({
    id: l.id,
    itemId: l.itemId,
    title: l.title,
    detail: l.detail,
    coverUrl: l.coverUrl,
    card: !!l.itemId && (!!l.detail || !!l.language),
    quantity: l.quantity,
    language: l.language ?? null,
    price: l.unitCents === undefined || l.unitCents === null ? null : l.unitCents / 100,
  });
}

/** Apuntar un intercambio (ADR-203): qué doy, qué recibo y si hay dinero; el precio de cada cosa sale solo. */
@Component({
  selector: 'hc-trade-dialog',
  imports: [
    DealBalance,
    DealPrice,
    DealTag,
    FormsModule,
    LedgerLines,
    LedgerScopePicker,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <form *transloco="let t" (ngSubmit)="save()">
      <h2 mat-dialog-title>
        {{
          t(
            data.sale
              ? 'ledger.trades.sellMany'
              : data.trade
                ? 'ledger.trades.edit'
                : 'ledger.trades.new'
          )
        }}
      </h2>
      <mat-dialog-content>
        <p class="hint">
          {{ t(data.sale ? 'ledger.trades.sellHint' : 'ledger.trades.moneyHint') }}
        </p>
        <hc-ledger-scope [(scope)]="scope" />
        <section>
          @if (!data.sale) {
            <h3>{{ t('ledger.trades.give') }}</h3>
          }
          <hc-ledger-lines
            [label]="t(data.sale ? 'ledger.trades.addSold' : 'ledger.trades.addGiven')"
            [(lines)]="given"
            [currency]="currency()"
            [day]="day()"
            [hobby]="scope().hobby"
            [section]="scope().section"
            [ready]="!missing()"
          />
          @if (!data.sale) {
            <mat-form-field class="cash">
              <mat-label>{{ t('ledger.trades.cashGiven') }}</mat-label>
              <input
                matInput
                type="number"
                name="cashGiven"
                min="0"
                step="0.01"
                inputmode="decimal"
                [ngModel]="cashGiven()"
                (ngModelChange)="cashGiven.set($event)"
              />
            </mat-form-field>
          }
        </section>
        <section>
          @if (!data.sale) {
            <h3>{{ t('ledger.trades.get') }}</h3>
            <hc-ledger-lines
              [label]="t('ledger.trades.addReceived')"
              [(lines)]="received"
              [currency]="currency()"
              [day]="day()"
              [hobby]="scope().hobby"
              [section]="scope().section"
              [ready]="!missing()"
            />
          }
          @if (data.sale) {
            <hc-deal-price
              class="total"
              auto
              [label]="t('ledger.trades.soldFor')"
              [value]="given().length && priced() ? sums().given : null"
              [currency]="currency()"
              [(price)]="cashReceived"
            />
          } @else {
            <mat-form-field class="cash">
              <mat-label>{{ t('ledger.trades.cashReceived') }}</mat-label>
              <input
                matInput
                type="number"
                name="cashReceived"
                min="0"
                step="0.01"
                inputmode="decimal"
                [ngModel]="cashReceived()"
                (ngModelChange)="cashReceived.set($event)"
              />
            </mat-form-field>
          }
        </section>
        @if (received().length && priced()) {
          <hc-deal-balance
            [given]="table().given"
            [received]="table().received"
            [percent]="percent()"
            (cashChange)="balance($event)"
          />
        }
        <p class="sum" role="status">
          <span
            >{{ t(data.sale ? 'ledger.trades.worth' : 'ledger.trades.give') }}:
            {{ fmt(sums().given) }}</span
          >
          <span
            >{{ t(data.sale ? 'ledger.trades.charged' : 'ledger.trades.get') }}:
            {{ fmt(sums().received) }}</span
          >
          @if (kind() && priced()) {
            <strong [class.up]="diff() > 0" [class.down]="diff() < 0">{{
              diff()
                ? t(diff() > 0 ? 'ledger.trades.ahead' : 'ledger.trades.behind', {
                    amount: fmt(abs(diff())),
                  })
                : t('ledger.trades.even')
            }}</strong>
          } @else if (kind()) {
            <span>{{ t('ledger.trades.missing') }}</span>
          }
          <hc-deal-tag [kind]="dealKind(table())" [percent]="percent()" />
        </p>
        <details class="hc-more" [open]="!!data.trade">
          <summary>{{ t('deal.moreTrade') }}</summary>
          <div class="grid">
            <mat-form-field>
              <mat-label>{{ t('ledger.trades.day') }}</mat-label>
              <input
                matInput
                type="date"
                name="day"
                [max]="now"
                [ngModel]="day()"
                (ngModelChange)="day.set($event)"
              />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('attributeForm.currency') }}</mat-label>
              <mat-select
                name="currency"
                [disabled]="!!data.trade"
                [ngModel]="currency()"
                (ngModelChange)="currency.set($event)"
              >
                @for (c of currencies; track c) {
                  <mat-option [value]="c">{{ c }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('ledger.trades.place') }}</mat-label>
              <input matInput name="place" maxlength="120" [(ngModel)]="place" />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('ledger.trades.person') }}</mat-label>
              <input matInput name="person" maxlength="120" [(ngModel)]="person" />
            </mat-form-field>
            <mat-form-field class="wide">
              <mat-label>{{ t('ledger.note') }}</mat-label>
              <input matInput name="note" maxlength="500" [(ngModel)]="note" />
            </mat-form-field>
          </div>
        </details>
        @if (data.personal && !data.trade) {
          <mat-checkbox
            name="collection"
            [ngModel]="collection()"
            (ngModelChange)="collection.set($event)"
            >{{ t('ledger.trades.updateCollection') }}</mat-checkbox
          >
        }
        <mat-checkbox
          name="accounts"
          [disabled]="!countable()"
          [ngModel]="counted()"
          (ngModelChange)="accounts.set($event)"
          >{{ t('ledger.trades.inAccounts') }}</mat-checkbox
        >
        @if (error(); as e) {
          <p class="error" role="alert">{{ t(e) }}</p>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button mat-flat-button type="submit" [disabled]="!kind() || busy()">
          {{ t('common.save') }}
        </button>
      </mat-dialog-actions>
    </form>
  `,
  styles: `
    mat-dialog-content {
      padding-top: 8px !important;
    }
    .hint {
      margin: 0 0 12px;
      color: var(--mat-sys-on-surface-variant);
    }
    h3 {
      margin: 0 0 8px;
      font: var(--mat-sys-title-medium);
    }
    section + section {
      margin-top: 8px;
    }
    .total {
      margin: 12px 0;
    }
    .cash {
      width: 180px;
      margin-top: 12px;
    }
    .sum {
      display: flex;
      flex-wrap: wrap;
      gap: 4px 20px;
      margin: 4px 0 16px;
      padding: 12px;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface-container);
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
      gap: 4px 12px;
      align-items: start;
    }
    .wide {
      grid-column: 1 / -1;
    }
    mat-form-field {
      min-width: 0;
    }
    mat-checkbox {
      display: block;
    }
    .up {
      color: light-dark(#0b6b2b, #7ddc95);
    }
    .down,
    .error {
      color: light-dark(#b3261e, #ffb4ab);
    }
  `,
})
export class TradeDialog {
  protected readonly data = inject<TradeDialogData>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<TradeDialog, LedgerTradeView>);
  private readonly language = inject(LanguageService);
  private readonly preferences = inject(RecordPreferences);
  private readonly was = this.data.trade;
  private readonly sections = inject(HobbySections);
  protected readonly scope = signal(startScope(this.data.hobby || this.data.give?.hobby));
  protected readonly missing = computed(() => scopeMissing(this.scope(), this.sections));
  protected readonly now = today();
  protected readonly given = signal<DraftLine[]>(
    this.was?.given.map(saved) ?? (this.data.give ? [this.data.give] : []),
  );
  protected readonly received = signal<DraftLine[]>(this.was?.received.map(saved) ?? []);
  protected readonly cashGiven = signal(euros(this.was?.givenCashCents));
  protected readonly cashReceived = signal(euros(this.was?.receivedCashCents));
  protected readonly currency = signal(this.was?.currency ?? this.preferences.value().currency);
  protected readonly currencies = [
    ...new Set([this.currency(), ...this.preferences.value().currencies]),
  ];
  protected readonly day = signal(this.was?.tradedOn ?? this.now);
  protected place = this.was?.place ?? this.data.place ?? '';
  protected person = this.was?.person ?? '';
  protected note = this.was?.note ?? '';
  protected readonly collection = signal(this.preferences.value().updateCollection);
  /** Lo marcado a mano; sin tocar, lo decide {@link counted}. */
  protected readonly accounts = signal<boolean | null>(this.was?.inAccounts ?? null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly abs = Math.abs;

  protected readonly sums = computed(() => {
    return {
      given: sideTotal(this.given(), this.cashGiven()),
      received: sideTotal(this.received(), this.cashReceived()),
    };
  });
  protected readonly kind = computed(() =>
    tradeKind(this.given(), this.received(), this.cashGiven(), this.cashReceived()),
  );
  protected readonly countable = computed(() => this.kind() !== 'trade' || this.priced());
  protected readonly counted = computed(
    () => this.countable() && countsByDefault(this.kind(), this.accounts(), this.preferences),
  );
  protected readonly diff = computed(() => this.sums().received - this.sums().given);
  protected readonly table = computed(() =>
    tableOf(this.given(), this.received(), this.cashGiven(), this.cashReceived()),
  );
  /** A qué porcentaje sale (ADR-295). */
  protected readonly percent = computed(() =>
    this.kind() && this.priced() ? tradePercent(this.table()) : null,
  );
  /** Se sabe lo que vale todo. */
  protected readonly priced = computed(() => allPriced([...this.given(), ...this.received()]));

  protected fmt(amount: number): string {
    return money(amount, this.currency(), this.language.current());
  }

  protected readonly dealKind = dealKind;

  protected balance(cash: { cashGiven: number; cashReceived: number } | null): void {
    this.cashGiven.set(cash?.cashGiven ? cash.cashGiven / 100 : null);
    this.cashReceived.set(cash?.cashReceived ? cash.cashReceived / 100 : null);
  }

  protected async save(): Promise<void> {
    if (!this.kind() || this.busy()) return;
    this.busy.set(true);
    this.error.set(null);
    try {
      this.ref.close(
        await this.data.save({
          tradedOn: this.day() || undefined,
          currency: this.currency(),
          place: this.place.trim() || undefined,
          person: this.person.trim() || undefined,
          note: this.note.trim() || undefined,
          givenCashCents: cents(this.cashGiven()) ?? 0,
          receivedCashCents: cents(this.cashReceived()) ?? 0,
          inAccounts: this.counted(),
          updateCollection: this.data.personal && !this.was && this.collection(),
          lines: tradeLines(this.given(), this.received(), this.scope().hobby),
        }),
      );
    } catch (e) {
      this.error.set(problemKey(e));
    } finally {
      this.busy.set(false);
    }
  }
}

/** Lo que vale una: lo escrito o, sin nada, su precio de ese día. */
export function unit(l: DraftLine): number | null {
  return cents(l.price) ?? worth(l);
}

export function allPriced(lines: DraftLine[]): boolean {
  return lines.every((l) => unit(l) !== null);
}

export type TradeKind = 'trade' | 'sale' | 'purchase';

/** Qué es lo que hay puesto: un lado solo con dinero es una venta o una compra (ADR-276). null si falta algo. */
export function tradeKind(
  given: readonly unknown[],
  received: readonly unknown[],
  cashGiven: number | null,
  cashReceived: number | null,
): TradeKind | null {
  if (given.length && received.length) return 'trade';
  const net = (cashReceived ?? 0) - (cashGiven ?? 0);
  if (given.length && net > 0) return 'sale';
  return received.length && net < 0 ? 'purchase' : null;
}

/** Una venta o una compra cuenta en las cuentas; un intercambio, según lo elegido en los ajustes. */
export function countsByDefault(
  kind: TradeKind | null,
  chosen: boolean | null,
  preferences: RecordPreferences,
): boolean {
  return chosen ?? (kind === 'trade' ? preferences.value().tradesInAccounts : true);
}

/** Lo que suma un lado, con el dinero que se pone. */
export function sideTotal(lines: DraftLine[], cash: number | null): number {
  return lines.reduce((sum, l) => sum + (unit(l) ?? 0) * l.quantity, cents(cash) ?? 0);
}

/** Las cosas y el dinero de cada lado, por separado: el porcentaje se saca de las cosas. */
export function tableOf(
  given: DraftLine[],
  received: DraftLine[],
  cashGiven: number | null,
  cashReceived: number | null,
): Table {
  return {
    given: sideTotal(given, null),
    received: sideTotal(received, null),
    cashGiven: cents(cashGiven) ?? 0,
    cashReceived: cents(cashReceived) ?? 0,
  };
}

export function tradeLines(
  given: DraftLine[],
  received: DraftLine[],
  hobby?: string,
): LedgerTradeLineRequest[] {
  const line =
    (side: 'GIVEN' | 'RECEIVED') =>
    (l: DraftLine): LedgerTradeLineRequest => ({
      side,
      id: l.id,
      itemId: l.itemId,
      title: l.title,
      hobby: l.itemId ? undefined : l.hobby || hobby || undefined,
      quantity: l.quantity,
      language: l.language ?? undefined,
      unitCents: unit(l) ?? undefined,
    });
  return [...given.map(line('GIVEN')), ...received.map(line('RECEIVED'))];
}

function euros(value: number | undefined): number | null {
  return value ? value / 100 : null;
}

export function openTradeDialog(
  dialog: MatDialog,
  data: TradeDialogData,
): Promise<LedgerTradeView | undefined> {
  return firstValueFrom(
    dialog
      .open<TradeDialog, TradeDialogData, LedgerTradeView>(TradeDialog, {
        data,
        width: '720px',
        maxWidth: '96vw',
      })
      .afterClosed(),
  );
}
