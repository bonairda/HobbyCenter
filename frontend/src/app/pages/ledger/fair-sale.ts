import {
  Component,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { bulkEditMyItems } from '../../api/fn/collection-controller/bulk-edit-my-items';
import { listMyItems } from '../../api/fn/collection-controller/list-my-items';
import { getMyLedgerReport } from '../../api/fn/ledger-controller/get-my-ledger-report';
import { quoteItems } from '../../api/fn/ledger-controller/quote-items';
import { sellFromMyCollection } from '../../api/fn/ledger-controller/sell-from-my-collection';
import { UserItemView } from '../../api/models/user-item-view';
import { MyItems } from '../../core/collection/my-items.service';
import { RecordPreferences } from '../../core/collection/record-preferences.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { cardLanguageName } from '../../shared/card-language';
import { CoverPlaceholder } from '../../shared/cover-placeholder';
import { money } from '../../shared/money';
import { cents, today } from './day';
import { DealPrice } from './deal';
import { splitPurchase } from './split';

const SIZE = 48;

/** Algo que me están comprando. */
interface SaleLine {
  item: UserItemView;
  quantity: number;
  language: string | null;
  /** Escrito a mano, por todas sus unidades. */
  price: number | null;
  /** Lo que vale una, en céntimos. */
  worth: number | null;
  languages: Record<string, number>;
}

/**
 * Vender en el modo feria (ADR-232): lo que se lleva de la colección, delante. Se toca lo que compran,
 * se cobra todo junto y queda apuntado como vendido y fuera de la colección.
 */
@Component({
  selector: 'hc-fair-sale',
  imports: [
    DealPrice,
    CoverPlaceholder,
    FormsModule,
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <section class="fair" *transloco="let t" [attr.aria-label]="t('fairSale.title')">
      @if (sold(); as s) {
        <strong role="status">{{
          t('fairSale.today', { count: s.units, amount: fmt(s.cents) })
        }}</strong>
      }
      <p class="muted">{{ t(picking() ? 'fairSale.pickLead' : 'fairSale.lead') }}</p>
      <div class="bar">
        <mat-chip-listbox
          [attr.aria-label]="t('fairSale.which')"
          [value]="picking()"
          hideSingleSelectionIndicator
        >
          <mat-chip-option [value]="false" [selectable]="picking()" (click)="see(false)">{{
            t('fairSale.taken')
          }}</mat-chip-option>
          <mat-chip-option [value]="true" [selectable]="!picking()" (click)="see(true)">{{
            t('fairSale.pick')
          }}</mat-chip-option>
        </mat-chip-listbox>
        <mat-form-field subscriptSizing="dynamic">
          <mat-label>{{ t('fairSale.search') }}</mat-label>
          <mat-icon matPrefix aria-hidden="true">search</mat-icon>
          <input matInput #box [value]="q()" (input)="search(box.value)" autocomplete="off" />
        </mat-form-field>
      </div>

      @if (failed(); as key) {
        <p class="bad" role="alert">
          {{ t(key) }} <button mat-button (click)="load()">{{ t('common.retry') }}</button>
        </p>
      }
      <ul class="cards" [attr.aria-busy]="loading()">
        @for (u of items(); track u.itemId) {
          <li [class.on]="picking() ? u.forSale : units(u)">
            <button
              type="button"
              (click)="tap(u)"
              [attr.aria-pressed]="picking() ? u.forSale : !!units(u)"
              [attr.aria-label]="
                t(picking() ? 'fairSale.takeOne' : 'fairSale.sellOne', { title: u.item?.title })
              "
            >
              <span class="cover">
                @if (u.item?.coverUrl; as src) {
                  <img [src]="src" alt="" loading="lazy" />
                } @else {
                  <hc-cover-placeholder icon="sell" />
                }
                @if (picking()) {
                  @if (u.forSale) {
                    <span class="mark"><mat-icon>check</mat-icon></span>
                  }
                } @else if (units(u)) {
                  <span class="mark">{{ units(u) }}</span>
                }
              </span>
              <span class="title">{{ u.item?.title }}</span>
              @if (u.item?.detail) {
                <small>{{ u.item?.detail }}</small>
              }
              <span class="foot">
                <strong>{{ market(u) }}</strong>
                @if (u.quantity > 1) {
                  <small>×{{ u.quantity }}</small>
                }
              </span>
            </button>
          </li>
        }
      </ul>
      @if (!items().length && !loading() && !failed()) {
        <div class="none">
          <p>
            {{
              t(
                q().trim()
                  ? 'fairSale.nothing'
                  : picking()
                    ? 'fairSale.empty'
                    : 'fairSale.noneTaken'
              )
            }}
          </p>
          @if (!picking() && !q().trim()) {
            <button mat-flat-button (click)="see(true)">
              <mat-icon>checklist</mat-icon>{{ t('fairSale.pick') }}
            </button>
          }
        </div>
      }
      @if (items().length < total()) {
        <button mat-stroked-button class="more" [disabled]="loading()" (click)="load(true)">
          {{ t('catalog.more') }}
        </button>
      }

      @if (lines().length) {
        <form class="sale" (ngSubmit)="save()">
          <h3>{{ t('fairSale.selling') }}</h3>
          <ul>
            @for (l of lines(); track l.item.itemId; let i = $index) {
              <li>
                <span class="what"
                  >{{ l.item.item?.title }}
                  @if (l.quantity > 1) {
                    <b>×{{ l.quantity }}</b>
                  }
                </span>
                @if (codes(l.item); as options) {
                  <mat-form-field class="lang" subscriptSizing="dynamic" floatLabel="always">
                    <mat-label>{{ t('cardLanguage.label') }}</mat-label>
                    <mat-select
                      [value]="l.language"
                      (selectionChange)="change(l, { language: $event.value })"
                      [attr.aria-label]="
                        t('ledger.lines.languageOf', { title: l.item.item?.title })
                      "
                    >
                      <mat-option [value]="null">—</mat-option>
                      @for (c of options; track c.code) {
                        <mat-option [value]="c.code">{{ c.name }}</mat-option>
                      }
                    </mat-select>
                  </mat-form-field>
                }
                <mat-form-field class="price" subscriptSizing="dynamic" floatLabel="always">
                  <mat-label>{{ t('ledger.lines.amount') }}</mat-label>
                  <input
                    matInput
                    type="number"
                    [name]="'p' + l.item.itemId"
                    min="0"
                    step="0.01"
                    inputmode="decimal"
                    [placeholder]="hint(i)"
                    [ngModel]="l.price"
                    (ngModelChange)="change(l, { price: $event })"
                    [attr.aria-label]="t('ledger.lines.priceOf', { title: l.item.item?.title })"
                  />
                </mat-form-field>
                <button
                  mat-icon-button
                  type="button"
                  (click)="less(l)"
                  [attr.aria-label]="t('fairSale.less', { title: l.item.item?.title })"
                >
                  <mat-icon>remove</mat-icon>
                </button>
              </li>
            }
          </ul>
          @if (error(); as e) {
            <p class="bad" role="alert">{{ t(e) }}</p>
          }
        </form>
        <div class="save-bar">
          <hc-deal-price
            auto
            [label]="t('fairSale.total')"
            [value]="worthAll()"
            [currency]="currency()"
            [placeholder]="suggested()"
            [(price)]="amount"
            (keydown.enter)="save()"
          />
          <button
            mat-icon-button
            type="button"
            (click)="lines.set([]); amount.set(null)"
            [attr.aria-label]="t('fair.clear')"
          >
            <mat-icon>delete_sweep</mat-icon>
          </button>
          <button
            mat-flat-button
            type="button"
            [disabled]="due() === null || busy()"
            (click)="save()"
          >
            <mat-icon>payments</mat-icon>{{ t('fairSale.charge') }}
            @if (due(); as d) {
              {{ fmt(d) }}
            }
          </button>
        </div>
      }
    </section>
  `,
  styles: `
    .fair {
      margin-bottom: 24px;
    }
    .bar {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 8px 16px;
    }
    h3 {
      margin: 0 0 4px;
      font: var(--mat-sys-title-medium);
    }
    .muted,
    small {
      color: var(--mat-sys-on-surface-variant);
    }
    .bad {
      color: light-dark(#b3261e, #ffb4ab);
    }
    .bar mat-form-field {
      flex: 1 1 200px;
      max-width: 360px;
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    .cards {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(104px, 1fr));
      gap: 8px;
      margin: 12px 0;
      li {
        min-width: 0;
      }
      button {
        display: flex;
        flex-direction: column;
        gap: 2px;
        box-sizing: border-box;
        width: 100%;
        height: 100%;
        padding: 6px;
        border: 2px solid transparent;
        border-radius: var(--hc-radius);
        background: var(--mat-sys-surface-container);
        color: inherit;
        font: var(--mat-sys-body-small);
        text-align: left;
        cursor: pointer;
      }
      .on button {
        border-color: var(--mat-sys-primary);
      }
    }
    .cover {
      position: relative;
      aspect-ratio: 5 / 7;
      overflow: hidden;
      border-radius: var(--hc-radius-sm);
      img {
        width: 100%;
        height: 100%;
        object-fit: contain;
      }
    }
    .mark {
      position: absolute;
      top: 4px;
      right: 4px;
      display: grid;
      place-items: center;
      min-width: 28px;
      height: 28px;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-primary);
      color: var(--mat-sys-on-primary);
      font: var(--mat-sys-title-small);
    }
    .title {
      display: -webkit-box;
      -webkit-line-clamp: 2;
      -webkit-box-orient: vertical;
      overflow: hidden;
      font-weight: 600;
    }
    .cards small {
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .foot {
      display: flex;
      justify-content: space-between;
      margin-top: auto;
    }
    .none {
      padding: 16px;
      text-align: center;
    }
    .more {
      display: block;
      margin: 0 auto 12px;
    }
    .sale li {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 4px 8px;
      padding: 6px 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .what {
      flex: 1 1 140px;
      min-width: 0;
      overflow-wrap: anywhere;
    }
    .lang {
      width: 116px;
    }
    .price {
      width: 112px;
    }
    .save-bar hc-deal-price {
      flex: 1 1 100%;
    }
    .save-bar [mat-flat-button] {
      flex: 1;
    }
  `,
})
export class FairSale {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly language = inject(LanguageService);
  private readonly mine = inject(MyItems);
  private readonly preferences = inject(RecordPreferences);
  readonly hobby = input('');
  /** Se ha apuntado una venta. */
  readonly changed = output<void>();

  protected readonly currency = computed(() => this.preferences.value().currency);
  /** Eligiendo qué llevar, con toda la colección a la vista; si no, solo lo que se lleva. */
  protected readonly picking = signal(false);
  protected readonly q = signal('');
  protected readonly items = signal<UserItemView[]>([]);
  protected readonly total = signal(0);
  protected readonly loading = signal(false);
  protected readonly failed = signal<string | null>(null);
  protected readonly lines = signal<SaleLine[]>([]);
  /** Lo que se cobra por todo, si se ha acordado un precio. */
  protected readonly amount = signal<number | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  /** Lo vendido hoy. */
  protected readonly sold = signal<{ units: number; cents: number } | null>(null);
  private asked = 0;
  private typing: ReturnType<typeof setTimeout> | null = null;

  protected readonly parts = computed(() =>
    splitPurchase(
      cents(this.amount()),
      this.lines().map((l) => ({ fixed: cents(l.price), value: worthOf(l), units: l.quantity })),
      'VALUE',
    ),
  );
  /** Lo que toca a cada una: lo escrito, su parte del total o lo que vale. */
  private readonly shares = computed(() => {
    const { cents: parts } = this.parts();
    return this.lines().map((l, i) => {
      const each = worthOf(l);
      return parts[i] ?? (each === null ? null : each * l.quantity);
    });
  });
  /** Lo que se cobra; null si falta algún precio o no cuadra. */
  protected readonly due = computed(() => {
    const shares = this.shares();
    return this.parts().over || shares.includes(null)
      ? null
      : shares.reduce<number>((sum, c) => sum + c!, 0);
  });
  /** Lo que vale todo; null si de algo no se sabe o se ha escrito su precio. */
  protected readonly worthAll = computed(() => {
    const values = this.lines().map((l) => (cents(l.price) === null ? worthOf(l) : null));
    return values.includes(null)
      ? null
      : this.lines().reduce((sum, l, i) => sum + values[i]! * l.quantity, 0);
  });
  protected readonly suggested = computed(() => {
    const due = this.due();
    return due === null ? '' : (due / 100).toFixed(2);
  });

  constructor() {
    void this.preferences.load();
    effect(() => {
      this.hobby();
      untracked(() => {
        void this.load();
        void this.readToday();
      });
    });
  }

  protected fmt(amount: number): string {
    return money(amount, this.currency(), this.language.current());
  }

  protected market(u: UserItemView): string {
    const m = u.item?.market;
    return m?.amountCents === undefined || m.amountCents === null
      ? '—'
      : money(m.amountCents, m.currency ?? 'EUR', this.language.current());
  }

  protected units(u: UserItemView): number {
    return this.lines().find((l) => l.item.itemId === u.itemId)?.quantity ?? 0;
  }

  protected hint(i: number): string {
    const share = this.shares()[i];
    return share === null ? '' : (share / 100).toFixed(2);
  }

  /** Los idiomas de sus copias, si hay más de uno que elegir. */
  protected codes(u: UserItemView): { code: string; name: string }[] | null {
    const codes = Object.keys(u.languages);
    return codes.length > 1
      ? codes.map((code) => ({ code, name: cardLanguageName(code, this.language.current()) }))
      : null;
  }

  protected see(picking: boolean): void {
    if (picking === this.picking()) return;
    this.picking.set(picking);
    this.items.set([]);
    void this.load();
  }

  protected search(value: string): void {
    this.q.set(value);
    if (this.typing) clearTimeout(this.typing);
    this.typing = setTimeout(() => void this.load(), 250);
  }

  async load(more = false): Promise<void> {
    const n = ++this.asked;
    this.loading.set(true);
    this.failed.set(null);
    try {
      const r = await this.api.invoke(listMyItems, {
        inCollection: true,
        forSale: this.picking() ? undefined : true,
        hobby: this.hobby() || undefined,
        q: this.q().trim() || undefined,
        sort: 'sale',
        page: more ? Math.floor(this.items().length / SIZE) : 0,
        size: SIZE,
      });
      if (n !== this.asked) return;
      this.items.update((all) => {
        const seen = new Set(more ? all.map((u) => u.itemId) : []);
        return more ? [...all, ...r.content.filter((u) => !seen.has(u.itemId))] : r.content;
      });
      this.total.set(r.totalElements);
    } catch (e) {
      if (n === this.asked) this.failed.set(problemKey(e));
    } finally {
      if (n === this.asked) this.loading.set(false);
    }
  }

  protected tap(u: UserItemView): void {
    if (this.picking()) void this.take(u);
    else this.sell(u);
  }

  /** Lo llevo, o ya no. */
  private async take(u: UserItemView): Promise<void> {
    const forSale = !u.forSale;
    const mark = (value: boolean) =>
      this.items.update((all) =>
        all.map((i) => (i.itemId === u.itemId ? { ...i, forSale: value } : i)),
      );
    mark(forSale);
    try {
      await this.api.invoke(bulkEditMyItems, {
        body: { itemIds: [u.itemId], action: 'FOR_SALE', forSale },
      });
    } catch (e) {
      mark(!forSale);
      this.say(problemKey(e));
    }
  }

  /** Una más, hasta las que tengo. */
  private sell(u: UserItemView): void {
    this.error.set(null);
    const line = this.lines().find((l) => l.item.itemId === u.itemId);
    if (line) {
      if (line.quantity < u.quantity) this.change(line, { quantity: line.quantity + 1 });
      else this.say('fairSale.noMore');
      return;
    }
    const m = u.item?.market;
    const languages = Object.keys(u.languages);
    this.lines.update((all) => [
      ...all,
      {
        item: u,
        quantity: 1,
        language: languages.length === 1 ? languages[0] : null,
        price: null,
        worth: m && (m.currency ?? 'EUR') === this.currency() ? (m.amountCents ?? null) : null,
        languages: {},
      },
    ]);
    void this.quote(u.itemId);
  }

  /** El precio de hoy, también el de cada idioma. */
  private async quote(itemId: string): Promise<void> {
    try {
      const [q] = await this.api.invoke(quoteItems, {
        itemIds: [itemId],
        currency: this.currency(),
      });
      if (!q) return;
      this.lines.update((all) =>
        all.map((l) =>
          l.item.itemId === itemId
            ? { ...l, worth: q.unitCents ?? l.worth, languages: q.languages }
            : l,
        ),
      );
    } catch {
      // Sin él, el de la ficha o el que se escriba
    }
  }

  protected change(line: SaleLine, patch: Partial<SaleLine>): void {
    this.lines.update((all) =>
      all.map((l) => (l.item.itemId === line.item.itemId ? { ...l, ...patch } : l)),
    );
  }

  protected less(line: SaleLine): void {
    if (line.quantity > 1) this.change(line, { quantity: line.quantity - 1 });
    else this.lines.update((all) => all.filter((l) => l.item.itemId !== line.item.itemId));
    if (!this.lines().length) this.amount.set(null);
  }

  protected async save(): Promise<void> {
    const due = this.due();
    if (due === null || this.busy() || !this.lines().length) return;
    this.busy.set(true);
    this.error.set(null);
    const shares = this.shares();
    try {
      await this.api.invoke(sellFromMyCollection, {
        body: {
          soldOn: today(),
          currency: this.currency(),
          lines: this.lines().map((l, i) => ({
            itemId: l.item.itemId,
            quantity: l.quantity,
            sellCents: shares[i]!,
            language: l.language ?? undefined,
          })),
        },
      });
      this.lines.set([]);
      this.amount.set(null);
      this.q.set('');
      this.say('fairSale.saved', { amount: this.fmt(due) });
      void this.mine.reload();
      void this.readToday();
      this.changed.emit();
      await this.load();
    } catch (e) {
      this.error.set(problemKey(e));
    } finally {
      this.busy.set(false);
    }
  }

  private async readToday(): Promise<void> {
    try {
      const r = await this.api.invoke(getMyLedgerReport, {
        from: today(),
        to: today(),
        hobby: this.hobby() || undefined,
        currency: this.currency(),
      });
      this.sold.set(r.soldUnits ? { units: r.soldUnits, cents: r.soldCents } : null);
    } catch {
      // Solo es un resumen
    }
  }

  private say(key: string, params?: object): void {
    this.snack.open(this.i18n.translate(key, params), undefined, { duration: 3000 });
  }
}

function worthOf(l: SaleLine): number | null {
  return (l.language ? l.languages[l.language] : undefined) ?? l.worth;
}
