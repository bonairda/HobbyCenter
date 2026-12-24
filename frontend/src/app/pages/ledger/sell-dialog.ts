import { Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';
import { Api } from '../../api/api';
import { getMyItem } from '../../api/fn/collection-controller/get-my-item';
import { quoteItems } from '../../api/fn/ledger-controller/quote-items';
import { sellFromMyCollection } from '../../api/fn/ledger-controller/sell-from-my-collection';
import { UserItemView } from '../../api/models/user-item-view';
import { MyItems } from '../../core/collection/my-items.service';
import { RecordPreferences } from '../../core/collection/record-preferences.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { CoverPlaceholder } from '../../shared/cover-placeholder';
import { LanguageChips } from '../../shared/language-chips';
import { money } from '../../shared/money';
import { SmallImage } from '../../shared/small-image';
import { Sold } from '../../shared/sold';
import { DealPrice, percentOf } from './deal';
import { cents, today } from './day';
import { splitPurchase } from './split';

interface Line {
  mine: UserItemView;
  quantity: number;
  language: string | null;
  /** Lo que vale una, en céntimos, y lo de cada idioma. */
  quote: number | null;
  languages: Record<string, number>;
}

/**
 * Vender algo de la colección sin salir de donde se está (ADR-295): lo que vale ya está puesto, con el
 * último porcentaje; se cambia si hace falta y se guarda. Vale para una cosa o para varias a la vez.
 */
@Component({
  selector: 'hc-sell-dialog',
  imports: [
    CoverPlaceholder,
    DealPrice,
    LanguageChips,
    MatButtonModule,
    MatDialogModule,
    MatIconModule,
    MatProgressBarModule,
    SmallImage,
    TranslocoDirective,
  ],
  template: `
    <form *transloco="let t" (submit)="$event.preventDefault(); save()">
      <h2 mat-dialog-title>{{ t('deal.sell.title', { count: lines().length || 1 }) }}</h2>
      <mat-dialog-content>
        @if (loading()) {
          <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
        }
        <ul>
          @for (l of lines(); track l.mine.itemId) {
            <li>
              <span class="cover">
                @if (l.mine.item?.coverUrl; as src) {
                  <img [src]="src | smallImage" alt="" />
                } @else {
                  <hc-cover-placeholder icon="sell" />
                }
              </span>
              <div class="what">
                <strong>{{ l.mine.item?.title }}</strong>
                @if (l.mine.item?.detail) {
                  <small>{{ l.mine.item?.detail }}</small>
                }
                @if (codes(l).length > 1) {
                  <hc-language-chips
                    [options]="codes(l)"
                    [value]="l.language"
                    (changed)="change(l, { language: $event })"
                  />
                }
              </div>
              @if (l.mine.quantity > 1) {
                <div class="n">
                  <button
                    mat-icon-button
                    type="button"
                    [disabled]="l.quantity <= 1"
                    (click)="change(l, { quantity: l.quantity - 1 })"
                    [attr.aria-label]="t('fairSale.less', { title: l.mine.item?.title })"
                  >
                    <mat-icon>remove</mat-icon>
                  </button>
                  <span>{{ l.quantity }}</span>
                  <button
                    mat-icon-button
                    type="button"
                    [disabled]="l.quantity >= l.mine.quantity"
                    (click)="change(l, { quantity: l.quantity + 1 })"
                    [attr.aria-label]="t('fairSale.sellOne', { title: l.mine.item?.title })"
                  >
                    <mat-icon>add</mat-icon>
                  </button>
                </div>
              }
            </li>
          }
        </ul>
        @if (!loading() && lines().length) {
          <hc-deal-price
            auto
            [label]="t('fairSale.total')"
            [value]="worth()"
            [currency]="currency()"
            [(price)]="price"
          />
        }
        @if (error(); as e) {
          <p class="bad" role="alert">{{ t(e) }}</p>
        }
        <p class="muted">{{ t('deal.sell.note') }}</p>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button mat-flat-button type="submit" [disabled]="paid() === null || busy() || loading()">
          <mat-icon>payments</mat-icon
          >{{
            paid() === null ? t('fairSale.charge') : t('deal.sell.save', { amount: fmt(paid()!) })
          }}
        </button>
      </mat-dialog-actions>
    </form>
  `,
  styles: `
    ul {
      list-style: none;
      margin: 0 0 12px;
      padding: 0;
    }
    li {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 6px 0;
    }
    .cover {
      position: relative;
      flex: none;
      width: 44px;
      height: 60px;
      overflow: hidden;
      border-radius: var(--hc-radius-sm);
      img {
        width: 100%;
        height: 100%;
        object-fit: contain;
      }
    }
    .what {
      display: grid;
      flex: 1;
      gap: 4px;
      min-width: 0;
      overflow-wrap: anywhere;
    }
    .n {
      display: flex;
      align-items: center;
      font: var(--mat-sys-title-medium);
      font-variant-numeric: tabular-nums;
    }
    .muted,
    small {
      color: var(--mat-sys-on-surface-variant);
    }
    .muted {
      margin: 12px 0 0;
      font: var(--mat-sys-body-small);
    }
    .bad {
      color: light-dark(#b3261e, #ffb4ab);
    }
  `,
})
export class SellDialog {
  private readonly data = inject<{ itemIds: string[]; known?: UserItemView[] }>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<SellDialog, Sold>);
  private readonly api = inject(Api);
  private readonly mine = inject(MyItems);
  private readonly preferences = inject(RecordPreferences);
  private readonly language = inject(LanguageService);
  protected readonly currency = computed(() => this.preferences.value().currency);
  protected readonly lines = signal<Line[]>([]);
  protected readonly price = signal<number | null>(null);
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly paid = computed(() => (this.lines().length ? cents(this.price()) : null));
  /** Lo que vale todo; null si de algo no se sabe. */
  protected readonly worth = computed(() => {
    const values = this.lines().map((l) => each(l));
    return values.includes(null)
      ? null
      : this.lines().reduce((sum, l, i) => sum + values[i]! * l.quantity, 0);
  });

  constructor() {
    void this.load();
  }

  private async load(): Promise<void> {
    try {
      const itemIds = this.data.itemIds;
      const { currency } = await this.preferences.load();
      const [mine, quotes] = await Promise.all([
        this.data.known ??
          Promise.all(itemIds.map((itemId) => this.api.invoke(getMyItem, { itemId }))),
        // Sin precio se puede vender igual, escribiéndolo
        this.api.invoke(quoteItems, { itemIds, currency }).catch(() => []),
      ]);
      const by = new Map(quotes.map((q) => [q.itemId, q]));
      this.lines.set(
        mine
          .filter((u) => u.quantity > 0)
          .map((u) => {
            const used = Object.keys(u.languages).filter((c) => u.languages[c] > 0);
            const q = by.get(u.itemId);
            return {
              mine: u,
              quantity: 1,
              language: used.length === 1 ? used[0] : null,
              quote: q?.unitCents ?? null,
              languages: q?.languages ?? {},
            };
          }),
      );
    } catch (e) {
      this.error.set(problemKey(e));
    } finally {
      this.loading.set(false);
    }
  }

  protected fmt(amount: number): string {
    return money(amount, this.currency(), this.language.current());
  }

  /** Los idiomas de las copias que tiene. */
  protected codes(l: Line): string[] {
    return Object.keys(l.mine.languages).filter((c) => l.mine.languages[c] > 0);
  }

  protected change(line: Line, patch: Partial<Line>): void {
    this.lines.update((all) => all.map((l) => (l === line ? { ...l, ...patch } : l)));
  }

  protected async save(): Promise<void> {
    const paid = this.paid();
    if (paid === null || this.busy() || this.loading()) return;
    this.busy.set(true);
    this.error.set(null);
    const lines = this.lines();
    const { cents: parts } = splitPurchase(
      paid,
      lines.map((l) => ({ fixed: null, value: each(l), units: l.quantity })),
      'VALUE',
    );
    try {
      await this.api.invoke(sellFromMyCollection, {
        body: {
          soldOn: today(),
          currency: this.currency(),
          lines: lines.map((l, i) => ({
            itemId: l.mine.itemId,
            quantity: l.quantity,
            sellCents: parts[i]!,
            language: l.language ?? undefined,
          })),
        },
      });
      void this.mine.reload();
      this.ref.close({ amount: this.fmt(paid), percent: percentOf(paid, this.worth()) });
    } catch (e) {
      this.error.set(problemKey(e));
      this.busy.set(false);
    }
  }
}

function each(l: Line): number | null {
  return (l.language ? l.languages[l.language] : undefined) ?? l.quote;
}

/** undefined si se cierra sin vender. */
export function openSellDialog(
  dialog: MatDialog,
  itemIds: string[],
  known?: UserItemView[],
): Promise<Sold | undefined> {
  return firstValueFrom(
    dialog
      .open<SellDialog, { itemIds: string[]; known?: UserItemView[] }, Sold>(SellDialog, {
        data: { itemIds, known },
        width: '480px',
        maxWidth: '96vw',
      })
      .afterClosed(),
  );
}
