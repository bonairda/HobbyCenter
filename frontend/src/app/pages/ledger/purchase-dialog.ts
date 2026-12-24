import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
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
import { LedgerLotView } from '../../api/models/ledger-lot-view';
import { LedgerPurchaseRequest } from '../../api/models/ledger-purchase-request';
import { RecordPreferences } from '../../core/collection/record-preferences.service';
import { problemKey } from '../../core/errors/problem';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { LanguageService } from '../../core/i18n/language.service';
import { money } from '../../shared/money';
import { cents, today } from './day';
import { DealPrice } from './deal';
import { DraftLine, LedgerLines, worth } from './ledger-lines';
import { LedgerScopePicker, scopeMissing, startScope } from './ledger-scope';
import { splitPurchase } from './split';

export interface PurchaseDialogData {
  personal: boolean;
  hobby?: string;
  save: (body: LedgerPurchaseRequest) => Promise<LedgerLotView[]>;
}

/**
 * Una compra conjunta (ADR-204): lo pagado en total se reparte entre lo comprado según lo que vale cada
 * cosa; los importes que se saben se escriben y se respetan.
 */
@Component({
  selector: 'hc-purchase-dialog',
  imports: [
    DealPrice,
    FormsModule,
    LedgerLines,
    LedgerScopePicker,
    MatButtonModule,
    MatButtonToggleModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <form *transloco="let t" (ngSubmit)="save()">
      <h2 mat-dialog-title>{{ t('ledger.purchase.title') }}</h2>
      <mat-dialog-content>
        <hc-ledger-scope [(scope)]="scope" />
        <hc-ledger-lines
          [total]="true"
          [label]="t('ledger.purchase.add')"
          [(lines)]="lines"
          [currency]="currency()"
          [day]="day()"
          [hobby]="scope().hobby"
          [section]="scope().section"
          [ready]="!missing()"
          [shares]="split().cents"
        />
        <hc-deal-price
          class="total"
          kind="buy"
          [label]="t('ledger.purchase.total')"
          [value]="worthAll()"
          [currency]="currency()"
          [(price)]="total"
        />
        @if (lines().length > 1) {
          <div class="by">
            <span id="split-by">{{ t('ledger.purchase.by') }}</span>
            <mat-button-toggle-group
              hideSingleSelectionIndicator
              aria-labelledby="split-by"
              [value]="by()"
              (change)="by.set($event.value)"
            >
              <mat-button-toggle value="VALUE">{{
                t('ledger.purchase.byValue')
              }}</mat-button-toggle>
              <mat-button-toggle value="EQUAL">{{
                t('ledger.purchase.byEqual')
              }}</mat-button-toggle>
            </mat-button-toggle-group>
          </div>
        }
        @if (summary(); as s) {
          <p role="status" [class.error]="split().over">{{ t(s.key, s.params) }}</p>
        }
        <details class="hc-more">
          <summary>{{ t('deal.morePurchase') }}</summary>
          <div class="grid">
            <mat-form-field>
              <mat-label>{{ t('attributeForm.currency') }}</mat-label>
              <mat-select
                name="currency"
                [ngModel]="currency()"
                (ngModelChange)="currency.set($event)"
              >
                @for (c of preferences.value().currencies; track c) {
                  <mat-option [value]="c">{{ c }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('ledger.boughtOn') }}</mat-label>
              <input
                matInput
                type="date"
                name="day"
                [max]="now"
                [ngModel]="day()"
                (ngModelChange)="day.set($event)"
              />
            </mat-form-field>
          </div>
          <mat-form-field class="wide">
            <mat-label>{{ t('ledger.note') }}</mat-label>
            <input matInput name="note" maxlength="500" [(ngModel)]="note" />
          </mat-form-field>
        </details>
        @if (data.personal) {
          <mat-checkbox
            name="collection"
            [ngModel]="collection()"
            (ngModelChange)="collection.set($event)"
            >{{ t('ledger.purchase.putIn') }}</mat-checkbox
          >
        }
        @if (error(); as e) {
          <p class="error" role="alert">{{ t(e) }}</p>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button mat-flat-button type="submit" [disabled]="!ready() || busy()">
          {{ t('common.save') }}
        </button>
      </mat-dialog-actions>
    </form>
  `,
  styles: `
    .total {
      margin: 12px 0;
    }
    mat-dialog-content {
      padding-top: 8px !important;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(140px, 1fr));
      gap: 4px 12px;
      align-items: start;
    }
    .wide {
      width: 100%;
      margin-top: 12px;
    }
    .by {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 12px;
      margin-top: 12px;
    }
    .error {
      color: light-dark(#b3261e, #ffb4ab);
    }
  `,
})
export class PurchaseDialog {
  protected readonly data = inject<PurchaseDialogData>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<PurchaseDialog, LedgerLotView[]>);
  private readonly language = inject(LanguageService);
  protected readonly preferences = inject(RecordPreferences);
  protected readonly now = today();
  private readonly sections = inject(HobbySections);
  protected readonly scope = signal(startScope(this.data.hobby));
  protected readonly missing = computed(() => scopeMissing(this.scope(), this.sections));
  protected readonly lines = signal<DraftLine[]>([]);
  protected readonly total = signal<number | null>(null);
  protected readonly currency = signal(this.preferences.value().currency);
  protected readonly day = signal(this.now);
  protected readonly by = signal<'VALUE' | 'EQUAL'>(
    this.preferences.value().splitBy === 'EQUAL' ? 'EQUAL' : 'VALUE',
  );
  protected readonly collection = signal(this.preferences.value().updateCollection);
  protected note = '';
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly split = computed(() =>
    splitPurchase(
      cents(this.total()),
      this.lines().map((l) => ({ fixed: cents(l.price), value: worth(l), units: l.quantity })),
      this.by(),
    ),
  );
  /** Lo que vale todo; null si de algo no se sabe. */
  protected readonly worthAll = computed(() => {
    const lines = this.lines();
    const values = lines.map((l) => worth(l));
    return !lines.length || values.includes(null)
      ? null
      : lines.reduce((sum, l, i) => sum + values[i]! * l.quantity, 0);
  });
  protected readonly ready = computed(() => this.lines().length > 0 && !this.split().over);

  /** Lo pagado frente a lo que vale todo, o qué pasa con el reparto. */
  protected readonly summary = computed(() => {
    const { over, spread, cents: parts } = this.split();
    const lines = this.lines();
    if (over) return { key: 'ledger.purchase.over', params: {} };
    if (spread) {
      return {
        key: spread > 0 ? 'ledger.purchase.extra' : 'ledger.purchase.less',
        params: { amount: this.fmt(Math.abs(spread)) },
      };
    }
    const values = lines.map((l) => worth(l));
    if (!lines.length || values.includes(null) || parts.includes(null)) return null;
    const paid = parts.reduce<number>((sum, c) => sum + c!, 0);
    const value = lines.reduce((sum, l, i) => sum + values[i]! * l.quantity, 0);
    return {
      key: 'ledger.purchase.compare',
      params: { paid: this.fmt(paid), value: this.fmt(value) },
    };
  });

  private fmt(amount: number): string {
    return money(amount, this.currency(), this.language.current());
  }

  protected async save(): Promise<void> {
    if (!this.ready() || this.busy()) return;
    this.busy.set(true);
    this.error.set(null);
    const parts = this.split().cents;
    const collection = this.data.personal && this.collection();
    try {
      this.ref.close(
        await this.data.save({
          currency: this.currency(),
          boughtOn: this.day() || undefined,
          note: this.note.trim() || undefined,
          updateCollection: collection,
          lines: this.lines().map((l, i) => ({
            itemId: l.itemId,
            title: l.title,
            hobby: l.itemId ? undefined : l.hobby || undefined,
            quantity: l.quantity,
            buyCents: parts[i] ?? undefined,
            language: l.language ?? undefined,
          })),
        }),
      );
    } catch (e) {
      this.error.set(problemKey(e));
    } finally {
      this.busy.set(false);
    }
  }
}

export function openPurchaseDialog(
  dialog: MatDialog,
  data: PurchaseDialogData,
): Promise<LedgerLotView[] | undefined> {
  return firstValueFrom(
    dialog
      .open<PurchaseDialog, PurchaseDialogData, LedgerLotView[]>(PurchaseDialog, {
        data,
        width: '720px',
        maxWidth: '96vw',
      })
      .afterClosed(),
  );
}
