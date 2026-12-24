import { SmallImage } from '../../shared/small-image';
import {
  Component,
  computed,
  effect,
  inject,
  input,
  model,
  signal,
  untracked,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatAutocompleteModule, MatAutocompleteTrigger } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { refreshItemPrices } from '../../api/fn/integrations-controller/refresh-item-prices';
import { autocompleteItems } from '../../api/fn/items-controller/autocomplete-items';
import { quoteItems } from '../../api/fn/ledger-controller/quote-items';
import { ItemSuggestionView } from '../../api/models/item-suggestion-view';
import { LedgerQuoteView } from '../../api/models/ledger-quote-view';
import { RecordPreferences } from '../../core/collection/record-preferences.service';
import { LanguageService } from '../../core/i18n/language.service';
import { cardLanguageName } from '../../shared/card-language';
import { CoverPlaceholder } from '../../shared/cover-placeholder';
import { money } from '../../shared/money';

/** Una cosa que se está apuntando. */
export interface DraftLine {
  key: number;
  /** La línea ya guardada, al corregir. */
  id?: string;
  itemId?: string;
  /** De qué hobby es, si no está en el catálogo. */
  hobby?: string;
  title: string;
  detail?: string;
  coverUrl?: string;
  /** Es una carta: tiene idioma. */
  card?: boolean;
  quantity: number;
  language: string | null;
  /** Escrito a mano, en la moneda (no en céntimos); null, lo que diga el precio o el reparto. */
  price: number | null;
  /** Lo que vale una ese día, en céntimos, y lo apuntado por idioma. */
  quote: number | null;
  languages: Record<string, number>;
  /** La foto de la que ha salido, en el modo feria (ADR-227). */
  scan?: string;
}

/** Algo que conviene saber de una línea: que ya la tengo, que la busco… */
export interface LineNote {
  key: string;
  params?: object;
  icon: string;
  good?: boolean;
}

let next = 0;

export function draft(line: Partial<DraftLine> & { title: string }): DraftLine {
  return {
    quantity: 1,
    language: null,
    price: null,
    quote: null,
    languages: {},
    ...line,
    key: ++next,
  };
}

/** Lo que vale una, según el idioma si tiene precio apuntado; null si no se sabe. */
export function worth(l: DraftLine): number | null {
  return (l.language ? l.languages[l.language] : undefined) ?? l.quote;
}

/**
 * Las cosas de un intercambio o de una compra conjunta: se busca, se pulsa y se añade, con su precio de
 * ese día ya puesto. Lo que no está en el catálogo se escribe y se añade con Intro.
 */
@Component({
  selector: 'hc-ledger-lines',
  imports: [
    SmallImage,
    CoverPlaceholder,
    FormsModule,
    MatAutocompleteModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <mat-form-field class="search" subscriptSizing="dynamic">
        <mat-label>{{ label() }}</mat-label>
        <mat-icon matPrefix aria-hidden="true">search</mat-icon>
        <input
          matInput
          #box
          #trigger="matAutocompleteTrigger"
          maxlength="300"
          autocomplete="off"
          [disabled]="!ready()"
          [value]="text()"
          (input)="search(box.value)"
          (keydown.enter)="typed($event, box.value, trigger)"
          [matAutocomplete]="auto"
        />
        <mat-autocomplete
          #auto="matAutocomplete"
          (optionSelected)="pick($event.option.value); box.value = ''"
        >
          @for (s of suggestions(); track s.id) {
            <mat-option [value]="s">
              {{ s.title }}
              @if (s.detail) {
                <small>{{ s.detail }}</small>
              }
            </mat-option>
          }
          @if (text().trim().length > 1) {
            <mat-option [value]="text().trim()">
              <mat-icon aria-hidden="true">edit</mat-icon
              >{{ t('ledger.lines.free', { title: text().trim() }) }}
            </mat-option>
          }
        </mat-autocomplete>
      </mat-form-field>
      <ul>
        @for (l of lines(); track l.key; let i = $index) {
          <li>
            <span class="cover">
              @if (l.coverUrl) {
                <img [src]="l.coverUrl | smallImage" alt="" loading="lazy" />
              } @else {
                <hc-cover-placeholder icon="sell" />
              }
            </span>
            <div class="what">
              <strong>{{ l.title }}</strong>
              @if (l.detail) {
                <small>{{ l.detail }}</small>
              }
              @if (note(l, i); as n) {
                <small>{{ t(n.key, n.params) }}</small>
              }
              @if (tag()?.(l); as n) {
                <small class="tag" [class.good]="n.good"
                  ><mat-icon inline>{{ n.icon }}</mat-icon
                  >{{ t(n.key, n.params) }}</small
                >
              }
            </div>
            <div class="fields">
              <mat-form-field class="n" subscriptSizing="dynamic">
                <mat-label>{{ t('ledger.lines.units') }}</mat-label>
                <input
                  matInput
                  type="number"
                  min="1"
                  max="100000"
                  step="1"
                  inputmode="numeric"
                  [ngModel]="l.quantity"
                  (ngModelChange)="change(l, { quantity: units($event) })"
                  [attr.aria-label]="t('ledger.lines.unitsOf', { title: l.title })"
                />
              </mat-form-field>
              @if (languages() && l.itemId && l.card) {
                <mat-form-field class="lang" subscriptSizing="dynamic" floatLabel="always">
                  <mat-label>{{ t('cardLanguage.label') }}</mat-label>
                  <mat-select
                    [value]="l.language"
                    (selectionChange)="change(l, { language: $event.value })"
                    [attr.aria-label]="t('ledger.lines.languageOf', { title: l.title })"
                  >
                    <mat-option [value]="null">—</mat-option>
                    @for (c of codes(); track c.code) {
                      <mat-option [value]="c.code">{{ c.name }}</mat-option>
                    }
                  </mat-select>
                </mat-form-field>
              }
              <mat-form-field class="price" subscriptSizing="dynamic" floatLabel="always">
                <mat-label>{{
                  t(total() ? 'ledger.lines.amount' : 'ledger.lines.each')
                }}</mat-label>
                <input
                  matInput
                  type="number"
                  min="0"
                  step="0.01"
                  inputmode="decimal"
                  [placeholder]="hint(l, i)"
                  [ngModel]="l.price"
                  (ngModelChange)="change(l, { price: $event })"
                  [attr.aria-label]="t('ledger.lines.priceOf', { title: l.title })"
                />
              </mat-form-field>
              <button
                mat-icon-button
                type="button"
                (click)="remove(l)"
                [attr.aria-label]="t('ledger.lines.remove', { title: l.title })"
              >
                <mat-icon>close</mat-icon>
              </button>
            </div>
          </li>
        }
      </ul>
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
    }
    .search {
      width: 100%;
    }
    ul {
      list-style: none;
      margin: 8px 0 0;
      padding: 0;
    }
    li {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 12px;
      padding: 8px 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .cover {
      position: relative;
      flex: none;
      width: 40px;
      height: 54px;
      overflow: hidden;
      border-radius: var(--hc-radius-sm);
      img {
        width: 100%;
        height: 100%;
        object-fit: contain;
      }
    }
    .what {
      flex: 1 1 140px;
      min-width: 0;
      display: flex;
      flex-direction: column;
      overflow-wrap: anywhere;
      strong {
        font: var(--mat-sys-title-small);
      }
    }
    small {
      color: var(--mat-sys-on-surface-variant);
    }
    .tag {
      display: flex;
      align-items: center;
      gap: 4px;
      &.good {
        color: var(--mat-sys-primary);
        font-weight: 600;
      }
    }
    .fields {
      display: flex;
      flex: 1 1 250px;
      align-items: center;
      justify-content: flex-end;
      gap: 6px;
      min-width: 0;
    }
    .n {
      width: 76px;
    }
    .lang {
      width: 112px;
    }
    .price {
      width: 104px;
    }
    mat-form-field {
      min-width: 0;
    }
  `,
})
export class LedgerLines {
  private readonly api = inject(Api);
  private readonly language = inject(LanguageService);
  private readonly preferences = inject(RecordPreferences);
  readonly lines = model.required<DraftLine[]>();
  readonly label = input.required<string>();
  readonly currency = input.required<string>();
  /** aaaa-mm-dd: los precios, de ese día. */
  readonly day = input('');
  readonly hobby = input('');
  /** El juego, en las cartas. */
  readonly section = input('');
  /** Ya se ha dicho dónde buscar (ADR-277). */
  readonly ready = input(true);
  /** El importe es el de todas las unidades (compra), no el de cada una (intercambio). */
  readonly total = input(false);
  /** Lo que le toca a cada línea en el reparto, en céntimos. */
  readonly shares = input<(number | null)[] | null>(null);
  /** Se puede decir el idioma de las cartas. */
  readonly languages = input(true);
  /** Un aviso propio de cada línea. */
  readonly tag = input<(line: DraftLine) => LineNote | null>();

  protected readonly text = signal('');
  protected readonly suggestions = signal<ItemSuggestionView[]>([]);
  protected readonly codes = computed(() =>
    this.preferences.value().cardLanguages.map((code) => ({
      code,
      name: cardLanguageName(code, this.language.current()),
    })),
  );
  private asked = 0;
  /** Cartas cuyo precio ya se ha pedido poner al día. */
  private readonly refreshed = new Set<string>();

  constructor() {
    // Los precios de lo que se añade, aquí o desde fuera; al cambiar el día o la moneda, son otros
    const ids = computed(() => [...new Set(this.lines().flatMap((l) => l.itemId ?? []))].join());
    effect(() => {
      this.day();
      this.currency();
      const all = ids();
      untracked(() => void this.quote(all ? all.split(',') : []));
    });
  }

  protected fmt(cents: number): string {
    return money(cents, this.currency(), this.language.current());
  }

  protected units(value: unknown): number {
    return Math.min(100_000, Math.max(1, Math.floor(Number(value)) || 1));
  }

  /** Lo que saldrá si no se escribe nada. */
  protected hint(l: DraftLine, i: number): string {
    const cents = this.total() ? this.shares()?.[i] : worth(l);
    return cents === null || cents === undefined ? '' : (cents / 100).toFixed(2);
  }

  /** Lo que vale, bajo el nombre: para comparar con lo que se paga. */
  protected note(l: DraftLine, i: number): { key: string; params: object } | null {
    const each = worth(l);
    if (each === null) return l.itemId ? { key: 'ledger.lines.noPrice', params: {} } : null;
    const paid = this.shares()?.[i];
    const value = each * l.quantity;
    if (this.total() && paid !== null && paid !== undefined && value > 0) {
      const percent = Math.round((paid / value) * 100);
      return { key: 'ledger.lines.worthPaid', params: { value: this.fmt(value), percent } };
    }
    return { key: 'ledger.lines.worth', params: { value: this.fmt(each) } };
  }

  protected change(line: DraftLine, patch: Partial<DraftLine>): void {
    this.lines.update((all) => all.map((l) => (l.key === line.key ? { ...l, ...patch } : l)));
  }

  protected remove(line: DraftLine): void {
    this.lines.update((all) => all.filter((l) => l.key !== line.key));
  }

  protected search(value: string): void {
    this.text.set(value);
    const q = value.trim();
    const n = ++this.asked;
    if (q.length < 2) {
      this.suggestions.set([]);
      return;
    }
    this.api
      .invoke(autocompleteItems, {
        q,
        hobby: this.hobby() || undefined,
        section: this.section() || undefined,
        limit: 8,
      })
      .then((s) => {
        if (n === this.asked) this.suggestions.set(s);
      })
      .catch(() => undefined);
  }

  /** Intro sin elegir nada de la lista: se añade lo escrito. */
  protected typed(event: Event, value: string, trigger: MatAutocompleteTrigger): void {
    event.preventDefault();
    if (trigger.activeOption || value.trim().length < 2) return;
    this.pick(value.trim());
    (event.target as HTMLInputElement).value = '';
    trigger.closePanel();
  }

  protected pick(s: ItemSuggestionView | string): void {
    this.asked++;
    this.text.set('');
    this.suggestions.set([]);
    if (typeof s === 'string') {
      this.lines.update((all) => [...all, draft({ title: s, hobby: this.hobby() || undefined })]);
      return;
    }
    const card = s.contentType === 'CARD';
    const usual = card ? (this.preferences.value().cardLanguage ?? null) : null;
    const same = this.lines().find((l) => l.itemId === s.id && l.language === usual);
    if (same) {
      this.change(same, { quantity: same.quantity + 1 });
      return;
    }
    this.lines.update((all) => [
      ...all,
      draft({
        itemId: s.id,
        title: s.title,
        detail: s.detail,
        coverUrl: s.coverUrl,
        card,
        language: this.languages() ? usual : null,
      }),
    ]);
  }

  /** Los precios de ese día; si el de hoy estaba sin mirar, se pide y se vuelve a leer. */
  private async quote(itemIds: string[]): Promise<void> {
    if (!itemIds.length) return;
    await this.read(itemIds);
    const old = itemIds.filter((id) => !this.refreshed.has(id));
    old.forEach((id) => this.refreshed.add(id));
    const updated = await Promise.all(
      old.map((id) =>
        this.api
          .invoke(refreshItemPrices, { id })
          .then((r) => r.updated)
          .catch(() => false),
      ),
    );
    if (updated.some(Boolean)) await this.read(itemIds);
  }

  private async read(itemIds: string[]): Promise<void> {
    const day = this.day();
    const currency = this.currency();
    try {
      const quotes = await this.api.invoke(quoteItems, {
        itemIds: [...new Set(itemIds)],
        day: day || undefined,
        currency,
      });
      if (day !== this.day() || currency !== this.currency()) return;
      const by = new Map<string, LedgerQuoteView>(quotes.map((q) => [q.itemId, q]));
      this.lines.update((all) =>
        all.map((l) => {
          const q = l.itemId ? by.get(l.itemId) : undefined;
          return q ? { ...l, quote: q.unitCents ?? null, languages: q.languages } : l;
        }),
      );
    } catch {
      // Sin precio se puede apuntar igual, a mano
    }
  }
}
