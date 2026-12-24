import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';
import { Api } from '../../api/api';
import { quoteItems } from '../../api/fn/ledger-controller/quote-items';
import { autocompleteItems } from '../../api/fn/items-controller/autocomplete-items';
import { ItemSuggestionView } from '../../api/models/item-suggestion-view';
import { LedgerQuoteView } from '../../api/models/ledger-quote-view';
import { LedgerLotRequest } from '../../api/models/ledger-lot-request';
import { LedgerLotView } from '../../api/models/ledger-lot-view';
import { LedgerSaleRequest } from '../../api/models/ledger-sale-request';
import { RecordPreferences } from '../../core/collection/record-preferences.service';
import { problemKey } from '../../core/errors/problem';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { LanguageService } from '../../core/i18n/language.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { money } from '../../shared/money';
import { LanguageChips } from '../../shared/language-chips';
import { DealPrice } from './deal';
import { cents, today } from './day';
import { LedgerScope, LedgerScopePicker, scopeMissing, startScope } from './ledger-scope';

export interface LedgerDialogData {
  /** Apuntar o corregir un lote entero, o vender uno que ya está. */
  mode: 'add' | 'edit' | 'sell';
  lot?: Partial<LedgerLotView>;
  /** Se abre ya como vendido. */
  sold?: boolean;
  /** Las cuentas de una persona: se puede tocar también su colección. */
  personal: boolean;
  hobby?: string;
  save: (body: LedgerLotRequest) => Promise<LedgerLotView>;
  sell: (body: LedgerSaleRequest) => Promise<LedgerLotView>;
}

/** Apuntar una compra (y su venta), corregirla o vender algo ya apuntado (ADR-197). */
@Component({
  selector: 'hc-ledger-dialog',
  imports: [
    FormsModule,
    LedgerScopePicker,
    MatAutocompleteModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatSlideToggleModule,
    TranslocoDirective,
    DealPrice,
    LanguageChips,
  ],
  template: `
    <form *transloco="let t" (ngSubmit)="save()">
      <h2 mat-dialog-title>
        @if (data.mode === 'add') {
          {{ t(sold() ? 'ledger.addSale' : 'ledger.addBuy') }}
        } @else {
          {{ t('ledger.dialog.' + data.mode, { title: lot.title ?? '' }) }}
        }
      </h2>
      <mat-dialog-content class="content">
        @if (data.mode !== 'sell') {
          @if ((!itemId() || itemId() !== lot.itemId) && hobbies().length) {
            <hc-ledger-scope class="wide" [scope]="scope()" (scopeChange)="look($event)" />
          }
          <mat-form-field class="wide">
            <mat-label>{{ t('ledger.what') }}</mat-label>
            <input
              matInput
              name="what"
              maxlength="300"
              [ngModel]="what()"
              (ngModelChange)="typed($event)"
              [matAutocomplete]="auto"
              [attr.cdkFocusInitial]="what() ? null : ''"
              autocomplete="off"
            />
            <mat-autocomplete
              #auto="matAutocomplete"
              [displayWith]="display"
              (optionSelected)="pick($event.option.value)"
            >
              @for (s of suggestions(); track s.id) {
                <mat-option [value]="s">
                  {{ s.title }}
                  @if (s.detail) {
                    <small>{{ s.detail }}</small>
                  }
                </mat-option>
              }
            </mat-autocomplete>
            <mat-hint>{{ t(itemId() ? 'ledger.linked' : 'ledger.whatHint') }}</mat-hint>
          </mat-form-field>
        }
        <mat-form-field class="n">
          <mat-label>{{ t('ledger.quantity') }}</mat-label>
          <input
            matInput
            type="number"
            name="quantity"
            min="1"
            step="1"
            inputmode="numeric"
            [max]="data.mode === 'sell' ? (lot.quantity ?? 1) : 100000"
            [ngModel]="quantity()"
            (ngModelChange)="quantity.set($event)"
          />
          @if (data.mode === 'sell' && (lot.quantity ?? 1) > 1) {
            <mat-hint>{{ t('ledger.ofYours', { count: lot.quantity }) }}</mat-hint>
          }
        </mat-form-field>
        @if (card()) {
          <hc-language-chips
            class="wide"
            [options]="codes()"
            [value]="copyLanguage()"
            (changed)="copyLanguage.set($event)"
          />
        }
        <!-- Lo que importa: el precio y a qué porcentaje sale (ADR-295) -->
        @if (sold()) {
          <hc-deal-price
            class="wide"
            [auto]="data.mode !== 'edit'"
            askValue
            [focus]="data.mode === 'sell' || !!what()"
            [label]="t('ledger.sellPrice')"
            [value]="worth()"
            [currency]="currency()"
            [(price)]="sell"
            [(own)]="own"
          />
          @if (profit() !== null) {
            <p class="profit" [class.up]="profit()! > 0" [class.down]="profit()! < 0" role="status">
              <mat-icon aria-hidden="true">{{
                profit()! < 0 ? 'trending_down' : 'trending_up'
              }}</mat-icon>
              {{
                t(profit()! < 0 ? 'ledger.youLose' : 'ledger.youWin', {
                  amount: fmt(abs(profit()!)),
                })
              }}
            </p>
          }
        } @else {
          <hc-deal-price
            class="wide"
            kind="buy"
            askValue
            [label]="t('ledger.buyPrice')"
            [value]="worth()"
            [currency]="currency()"
            [(price)]="buy"
            [(own)]="own"
          />
        }
        <details class="hc-more wide" [open]="data.mode === 'edit'">
          <summary>{{ t('deal.more') }}</summary>
          <div class="content">
            @if (sold()) {
              <mat-form-field>
                <mat-label>{{ t('ledger.costs') }}</mat-label>
                <input
                  matInput
                  type="number"
                  name="costs"
                  min="0"
                  step="0.01"
                  inputmode="decimal"
                  [ngModel]="costs()"
                  (ngModelChange)="costs.set($event)"
                />
                <mat-hint>{{ t('ledger.costsHint') }}</mat-hint>
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('ledger.soldOn') }}</mat-label>
                <input
                  matInput
                  type="date"
                  name="soldOn"
                  [max]="now"
                  [ngModel]="soldOn()"
                  (ngModelChange)="soldOn.set($event)"
                />
              </mat-form-field>
            }
            @if (data.mode !== 'sell') {
              @if (sold()) {
                <mat-form-field>
                  <mat-label>{{ t('ledger.buyPrice') }}</mat-label>
                  <input
                    matInput
                    type="number"
                    name="buy"
                    min="0"
                    step="0.01"
                    inputmode="decimal"
                    [ngModel]="buy()"
                    (ngModelChange)="buy.set($event)"
                  />
                  <mat-hint>{{ t(itemId() ? 'deal.costHint' : 'ledger.buyHint') }}</mat-hint>
                </mat-form-field>
              }
              <mat-form-field>
                <mat-label>{{ t('ledger.boughtOn') }}</mat-label>
                <input
                  matInput
                  type="date"
                  name="bought"
                  [max]="now"
                  [ngModel]="boughtOn()"
                  (ngModelChange)="boughtOn.set($event)"
                />
                <mat-hint>{{ t('ledger.dayHint') }}</mat-hint>
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('attributeForm.currency') }}</mat-label>
                <mat-select
                  name="currency"
                  [ngModel]="currency()"
                  (ngModelChange)="currency.set($event)"
                >
                  @for (c of currencies; track c) {
                    <mat-option [value]="c">{{ c }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
              <mat-form-field class="wide">
                <mat-label>{{ t('ledger.note') }}</mat-label>
                <input matInput name="note" maxlength="500" [(ngModel)]="note" />
              </mat-form-field>
              @if (!data.sold) {
                <mat-slide-toggle
                  class="wide"
                  name="sold"
                  [ngModel]="sold()"
                  (ngModelChange)="sold.set($event)"
                  >{{ t('ledger.alreadySold') }}</mat-slide-toggle
                >
              }
            }
          </div>
        </details>
        @if (data.personal && data.mode !== 'edit' && itemId()) {
          <mat-checkbox
            class="wide"
            name="collection"
            [ngModel]="collection()"
            (ngModelChange)="collection.set($event)"
            >{{ t(sold() ? 'ledger.takeOut' : 'ledger.putIn') }}</mat-checkbox
          >
        }
        @if (error(); as e) {
          <p class="error wide" role="alert">{{ t(e) }}</p>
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
    .content {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 4px 12px;
      padding-top: 8px !important;
    }
    .wide,
    .profit {
      grid-column: 1 / -1;
    }
    mat-form-field {
      min-width: 0;
    }
    details .content {
      padding-top: 0 !important;
    }
    mat-slide-toggle {
      margin: 4px 0 12px;
    }
    .profit {
      display: flex;
      align-items: center;
      gap: 8px;
      margin: 0 0 12px;
      font: var(--mat-sys-title-medium);
    }
    .up {
      color: light-dark(#0b6b2b, #7ddc95);
    }
    .down,
    .error {
      color: light-dark(#b3261e, #ffb4ab);
    }
    small {
      color: var(--mat-sys-on-surface-variant);
      margin-left: 6px;
    }
    @media (max-width: 419px) {
      .content {
        grid-template-columns: 1fr;
      }
    }
  `,
})
export class LedgerDialog {
  protected readonly data = inject<LedgerDialogData>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<LedgerDialog, LedgerLotView>);
  private readonly api = inject(Api);
  private readonly language = inject(LanguageService);
  private readonly navigation = inject(NavigationService);
  private readonly records = inject(RecordPreferences);
  private readonly preferences = this.records.value();
  protected readonly lot = this.data.lot ?? {};
  protected readonly now = today();
  protected readonly currencies = [
    ...new Set([this.lot.currency ?? this.preferences.currency, ...this.preferences.currencies]),
  ];

  protected readonly what = signal<string>(this.lot.title ?? '');
  protected readonly itemId = signal<string | undefined>(this.lot.itemId);
  protected readonly suggestions = signal<ItemSuggestionView[]>([]);
  protected readonly quantity = signal<number | null>(this.lot.quantity ?? 1);
  protected readonly currency = signal(this.lot.currency ?? this.preferences.currency);
  protected readonly buy = signal(euros(this.lot.buyCents));
  protected readonly sell = signal(euros(this.lot.sellCents));
  protected readonly costs = signal(euros(this.lot.costsCents || null));
  protected readonly sold = signal(
    this.data.mode === 'sell' || !!this.data.sold || !!this.lot.soldOn,
  );
  /** Al corregir algo que no es de ningún hobby, sigue sin serlo si no se elige. */
  protected readonly scope = signal(
    this.data.mode === 'edit' && !this.lot.hobby
      ? { hobby: '', section: '' }
      : startScope(this.lot.hobby ?? this.data.hobby),
  );
  private readonly sections = inject(HobbySections);
  protected readonly boughtOn = signal(
    this.lot.boughtOn ?? (this.data.mode === 'edit' || this.data.sold ? '' : this.now),
  );
  protected readonly soldOn = signal(this.lot.soldOn ?? this.now);
  /** Es una carta: tiene idioma. */
  protected readonly card = signal(!!this.lot.itemId && (!!this.lot.detail || !!this.lot.language));
  protected readonly copyLanguage = signal<string | null>(this.lot.language ?? null);
  protected readonly codes = computed(() => this.records.value().cardLanguages);
  /** Lo que valía cada una ese día, y lo de cada idioma. */
  private readonly quote = signal<LedgerQuoteView | null>(null);
  /** Lo que vale, escrito a mano porque no se sabe. */
  protected readonly own = signal<number | null>(null);
  protected readonly worth = computed(() => {
    const q = this.quote();
    if (!q || q.itemId !== this.itemId()) return null;
    const language = this.copyLanguage();
    const each = (language ? q.languages[language] : undefined) ?? q.unitCents;
    return each == null ? null : each * Math.max(1, Math.floor(Number(this.quantity())) || 1);
  });
  protected note = this.lot.note ?? '';
  protected readonly collection = signal(this.preferences.updateCollection);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly hobbies = this.navigation.hobbies;
  private asked = 0;

  protected readonly ready = computed(
    () =>
      (this.data.mode === 'sell' || !!this.what().trim()) &&
      Number(this.quantity()) >= 1 &&
      (!this.sold() || cents(this.sell()) !== null),
  );

  /** Lo que se gana, según se escribe. */
  protected readonly profit = computed(() => {
    const sell = cents(this.sell());
    let buy = cents(this.buy());
    if (this.data.mode === 'sell') {
      const { buyCents, quantity } = this.lot;
      buy =
        buyCents === undefined || buyCents === null
          ? null
          : Math.floor((buyCents * Number(this.quantity())) / (quantity || 1));
    }
    return sell === null || buy === null ? null : sell - (cents(this.costs()) ?? 0) - buy;
  });

  constructor() {
    effect(() => {
      const itemId = this.itemId();
      const day = this.sold() ? this.soldOn() : this.boughtOn();
      const currency = this.currency();
      if (itemId) untracked(() => void this.price(itemId, day, currency));
    });
  }

  private async price(itemId: string, day: string, currency: string): Promise<void> {
    try {
      const [q] = await this.api.invoke(quoteItems, {
        itemIds: [itemId],
        day: day || undefined,
        currency,
      });
      // Un precio de después de ese día no dice lo que valía entonces
      this.quote.set(q && !(day && q.day && q.day > day) ? q : null);
    } catch {
      this.quote.set(null);
    }
  }

  protected readonly display = (s: ItemSuggestionView | string | null): string =>
    typeof s === 'string' ? s : (s?.title ?? '');
  protected readonly abs = Math.abs;

  protected fmt(amount: number): string {
    return money(amount, this.currency(), this.language.current());
  }

  protected typed(value: string | ItemSuggestionView): void {
    if (typeof value !== 'string') return;
    this.what.set(value);
    this.itemId.set(undefined);
    this.suggest(value.trim());
  }

  /** Otro hobby u otro juego: lo escrito se busca ahí, y lo enlazado del anterior ya no vale. */
  protected look(scope: LedgerScope): void {
    this.scope.set(scope);
    this.itemId.set(undefined);
    this.suggest(this.what().trim());
  }

  private suggest(q: string): void {
    const n = ++this.asked;
    const { hobby, section } = this.scope();
    if (q.length < 2 || scopeMissing(this.scope(), this.sections)) {
      this.suggestions.set([]);
      return;
    }
    this.api
      .invoke(autocompleteItems, { q, hobby, section: section || undefined, limit: 8 })
      .then((s) => {
        if (n === this.asked) this.suggestions.set(s);
      })
      .catch(() => undefined);
  }

  protected pick(s: ItemSuggestionView): void {
    this.what.set(s.title);
    this.itemId.set(s.id);
    this.card.set(s.contentType === 'CARD');
    this.copyLanguage.set(this.card() ? (this.preferences.cardLanguage ?? null) : null);
  }

  protected async save(): Promise<void> {
    if (!this.ready() || this.busy()) return;
    this.busy.set(true);
    this.error.set(null);
    const quantity = Math.max(1, Math.floor(Number(this.quantity())));
    const sale = {
      sellCents: cents(this.sell()) ?? 0,
      costsCents: cents(this.costs()) ?? undefined,
      soldOn: this.soldOn() || undefined,
      valueCents: cents(this.own()) ?? undefined,
      language: (this.card() && this.copyLanguage()) || undefined,
    };
    const updateCollection = this.data.personal && !!this.itemId() && this.collection();
    try {
      const lot =
        this.data.mode === 'sell'
          ? await this.data.sell({ ...sale, quantity, updateCollection })
          : await this.data.save({
              itemId: this.itemId(),
              title: this.what().trim(),
              hobby: this.scope().hobby || undefined,
              quantity,
              currency: this.currency(),
              buyCents: cents(this.buy()) ?? undefined,
              boughtOn: this.boughtOn() || undefined,
              valueCents: sale.valueCents,
              language: sale.language,
              ...(this.sold() ? sale : {}),
              note: this.note.trim() || undefined,
              updateCollection,
            });
      this.ref.close(lot);
    } catch (e) {
      this.error.set(problemKey(e));
    } finally {
      this.busy.set(false);
    }
  }
}

function euros(value: number | null | undefined): number | null {
  return value === undefined || value === null ? null : value / 100;
}

/** El lote guardado, o undefined si se cierra sin guardar. */
export function openLedgerDialog(
  dialog: MatDialog,
  data: LedgerDialogData,
): Promise<LedgerLotView | undefined> {
  const ref = dialog.open<LedgerDialog, LedgerDialogData, LedgerLotView>(LedgerDialog, {
    data,
    width: '560px',
    maxWidth: '95vw',
  });
  return firstValueFrom(ref.afterClosed());
}
