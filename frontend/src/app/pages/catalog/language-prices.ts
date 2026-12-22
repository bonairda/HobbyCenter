import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listItemLanguagePrices } from '../../api/fn/item-prices-controller/list-item-language-prices';
import { saveItemLanguagePrice } from '../../api/fn/item-prices-controller/save-item-language-price';
import { LanguagePriceView } from '../../api/models/language-price-view';
import { RecordPreferences } from '../../core/collection/record-preferences.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { cardLanguageName } from '../../shared/card-language';
import { money } from '../../shared/money';

/** Número de cada idioma en Cardmarket, para abrir sus ofertas ya filtradas. */
const CARDMARKET: Record<string, number> = {
  EN: 1,
  FR: 2,
  DE: 3,
  ES: 4,
  IT: 5,
  ZH: 6,
  JA: 7,
  PT: 8,
  KO: 10,
};

/** La dirección de la carta en Cardmarket con sus ofertas en ese idioma; null si no se puede filtrar. */
export function cardmarketIn(url: string | undefined, language: string): string | null {
  const n = CARDMARKET[language];
  if (!url || !n) return null;
  try {
    const to = new URL(url);
    if (!/(^|\.)cardmarket\.com$/.test(to.hostname) || !to.searchParams.has('idProduct')) {
      return null;
    }
    to.searchParams.set('language', String(n));
    return to.toString();
  } catch {
    return null;
  }
}

/**
 * Lo que vale la carta en cada idioma (ADR-205). Las fuentes no lo dan: sale de lo que apuntan otros o
 * se estima con cartas parecidas (ADR-223). Si no cuadra, se mira en Cardmarket y se apunta.
 */
@Component({
  selector: 'hc-language-prices',
  imports: [
    FormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <details *transloco="let t" [open]="prices().length > 0">
      <summary>{{ t('languagePrices.title') }}</summary>
      <ul>
        @for (p of prices(); track p.language) {
          <li>
            <span>{{ name(p.language) }}</span>
            <strong>{{ fmt(p.nowCents, p.currency) }}</strong>
            @if (p.origin === 'ESTIMATED') {
              <small>{{ t('languagePrices.estimated', { count: p.basedOn }) }}</small>
            } @else if (p.origin === 'SHARED') {
              <small>{{ t('languagePrices.shared', { count: p.basedOn }) }}</small>
            } @else if (p.nowCents !== p.cents) {
              <small>{{ t('languagePrices.was', { amount: fmt(p.cents, p.currency) }) }}</small>
            }
            @if (p.origin === 'MINE') {
              <button
                mat-icon-button
                [attr.aria-label]="t('languagePrices.remove', { name: name(p.language) })"
                (click)="save(p.language, null)"
              >
                <mat-icon>close</mat-icon>
              </button>
            }
          </li>
        }
      </ul>
      <form (ngSubmit)="note()">
        <mat-form-field subscriptSizing="dynamic">
          <mat-label>{{ t('cardLanguage.label') }}</mat-label>
          <mat-select name="language" [ngModel]="code()" (ngModelChange)="code.set($event)">
            @for (c of preferences.value().cardLanguages; track c) {
              <mat-option [value]="c">{{ name(c) }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        @if (link(); as href) {
          <a mat-button [href]="href" target="_blank" rel="noopener"
            >{{ t('languagePrices.look')
            }}<mat-icon iconPositionEnd aria-hidden="true">open_in_new</mat-icon></a
          >
        }
        <mat-form-field class="amount" subscriptSizing="dynamic">
          <mat-label>{{
            t('languagePrices.price', { currency: preferences.value().currency })
          }}</mat-label>
          <input
            matInput
            type="number"
            name="price"
            min="0.01"
            step="0.01"
            inputmode="decimal"
            [ngModel]="price()"
            (ngModelChange)="price.set($event)"
          />
        </mat-form-field>
        <button mat-stroked-button type="submit" [disabled]="!price() || price()! <= 0 || busy()">
          {{ t('languagePrices.note') }}
        </button>
      </form>
      <p>{{ t('languagePrices.how') }}</p>
    </details>
  `,
  styles: `
    summary {
      cursor: pointer;
      font: var(--mat-sys-label-large);
    }
    ul {
      list-style: none;
      margin: 4px 0;
      padding: 0;
    }
    li,
    form {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 4px 12px;
    }
    form {
      margin-top: 8px;
    }
    mat-form-field {
      width: 160px;
    }
    .amount {
      width: 130px;
    }
    small,
    p {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
  `,
})
export class LanguagePrices {
  readonly itemId = input.required<string>();
  /** La carta en Cardmarket. */
  readonly url = input<string>();
  private readonly api = inject(Api);
  private readonly language = inject(LanguageService);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly preferences = inject(RecordPreferences);
  protected readonly prices = signal<LanguagePriceView[]>([]);
  protected readonly code = signal('ES');
  protected readonly price = signal<number | null>(null);
  protected readonly busy = signal(false);
  protected readonly link = computed(() => cardmarketIn(this.url(), this.code()));

  constructor() {
    void this.preferences.load().then((p) => {
      if (p.cardLanguage) this.code.set(p.cardLanguage);
    });
    effect(() => {
      const id = this.itemId();
      untracked(() => void this.load(id));
    });
  }

  private async load(itemId: string): Promise<void> {
    try {
      const prices = await this.api.invoke(listItemLanguagePrices, { itemId });
      if (itemId === this.itemId()) this.prices.set(prices);
    } catch {
      this.prices.set([]);
    }
  }

  protected name(code: string): string {
    return cardLanguageName(code, this.language.current());
  }

  protected fmt(cents: number, currency: string): string {
    return money(cents, currency, this.language.current());
  }

  protected note(): void {
    const amount = Math.round(Number(this.price()) * 100);
    if (amount > 0) void this.save(this.code(), amount);
  }

  protected async save(language: string, cents: number | null): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true);
    const itemId = this.itemId();
    try {
      await this.api.invoke(saveItemLanguagePrice, {
        itemId,
        language,
        body: { cents: cents ?? undefined, currency: this.preferences.value().currency },
      });
      this.price.set(null);
      await this.load(itemId);
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    } finally {
      this.busy.set(false);
    }
  }
}
