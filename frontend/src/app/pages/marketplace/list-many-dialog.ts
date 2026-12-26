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
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';
import { Api } from '../../api/api';
import { getMyItem } from '../../api/fn/collection-controller/get-my-item';
import { quoteItems } from '../../api/fn/ledger-controller/quote-items';
import { createListings } from '../../api/fn/marketplace-controller/create-listings';
import { UserItemView } from '../../api/models/user-item-view';
import { RecordPreferences } from '../../core/collection/record-preferences.service';
import { KNOWN_PROBLEMS, problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { CoverPlaceholder } from '../../shared/cover-placeholder';
import { money } from '../../shared/money';
import { SmallImage } from '../../shared/small-image';
import { QUICK_PERCENTS } from '../ledger/deal';
import { cents } from '../ledger/day';

/** Los que admite el servidor en cada envío. */
const BATCH = 50;

interface Line {
  mine: UserItemView;
  quantity: number;
  /** Lo que vale una, en céntimos. */
  value: number | null;
  /** Lo que se pide por una, en la moneda. */
  price: number | null;
  /** Escrito a mano: el porcentaje común ya no lo cambia. */
  own: boolean;
  error?: string;
}

interface Data {
  itemIds: string[];
  known?: UserItemView[];
}

/**
 * Anunciar en el mercado varias cosas de la colección a la vez (ADR-338): un porcentaje de lo que valen
 * pone todos los precios, y cada uno se puede cambiar. Lo que no se pueda anunciar se queda con su motivo.
 */
@Component({
  selector: 'hc-list-many-dialog',
  imports: [
    CoverPlaceholder,
    FormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    SmallImage,
    TranslocoDirective,
  ],
  template: `
    <form *transloco="let t" (submit)="$event.preventDefault(); save()">
      <h2 mat-dialog-title>
        {{ t('listMany.title', { count: lines().length || data.itemIds.length }) }}
      </h2>
      <mat-dialog-content>
        @if (loading()) {
          <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
        } @else {
          <div class="percents" role="group" [attr.aria-label]="t('deal.percentOf')">
            <span>{{ t('listMany.percent') }}</span>
            @for (p of percents; track p) {
              <button
                type="button"
                class="hc-pill"
                [attr.aria-pressed]="percent() === p"
                (click)="ask(p)"
              >
                {{ p }} %
              </button>
            }
          </div>
          <ul>
            @for (l of lines(); track l.mine.itemId; let i = $index) {
              <li>
                <span class="cover">
                  @if (l.mine.item?.coverUrl; as src) {
                    <img [src]="src | smallImage" alt="" />
                  } @else {
                    <hc-cover-placeholder icon="sell" [title]="l.mine.item?.title ?? ''" />
                  }
                </span>
                <div class="what">
                  <strong>{{ l.mine.item?.title }}</strong>
                  @if (l.mine.item?.detail) {
                    <small>{{ l.mine.item?.detail }}</small>
                  }
                  <small>{{
                    l.value === null
                      ? t('listMany.noValue')
                      : t('deal.worth', { amount: fmt(l.value) })
                  }}</small>
                  @if (l.error; as e) {
                    <small class="bad" role="alert">{{ t(e) }}</small>
                  }
                </div>
                <mat-form-field class="price" subscriptSizing="dynamic">
                  <mat-label>{{
                    t(l.quantity > 1 ? 'market.priceEach' : 'market.price')
                  }}</mat-label>
                  <input
                    matInput
                    type="number"
                    min="0"
                    step="0.01"
                    inputmode="decimal"
                    [name]="'price' + i"
                    [ngModel]="l.price"
                    (ngModelChange)="change(l, { price: $event, own: true })"
                    [attr.aria-label]="t('listMany.priceOf', { title: l.mine.item?.title })"
                  />
                  <span matTextSuffix>{{ currency() }}</span>
                </mat-form-field>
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
                      [attr.aria-label]="t('listMany.more', { title: l.mine.item?.title })"
                    >
                      <mat-icon>add</mat-icon>
                    </button>
                  </div>
                }
                <button
                  mat-icon-button
                  type="button"
                  (click)="drop(l)"
                  [attr.aria-label]="t('listMany.drop', { title: l.mine.item?.title })"
                >
                  <mat-icon>close</mat-icon>
                </button>
              </li>
            }
          </ul>
          <div class="how">
            <mat-checkbox name="inPerson" [(ngModel)]="inPerson">{{
              t('market.shippingOptions.IN_PERSON')
            }}</mat-checkbox>
            <mat-checkbox name="shipping" [(ngModel)]="shipping">{{
              t('market.shippingOptions.SHIPPING')
            }}</mat-checkbox>
          </div>
          <mat-form-field class="place" subscriptSizing="dynamic">
            <mat-label>{{ t('market.location') }}</mat-label>
            <input matInput name="location" maxlength="100" [(ngModel)]="location" />
          </mat-form-field>
          @if (done(); as n) {
            <p role="status">{{ t('listMany.done', { count: n }) }}</p>
          }
        }
        @if (error(); as e) {
          <p class="bad" role="alert">{{ t(e) }}</p>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" (click)="close()">
          {{ t(done() ? 'common.close' : 'common.cancel') }}
        </button>
        <button
          mat-flat-button
          type="submit"
          [disabled]="!ready() || busy() || (!inPerson() && !shipping())"
        >
          <mat-icon>storefront</mat-icon>{{ t('listMany.publish', { count: lines().length }) }}
        </button>
      </mat-dialog-actions>
    </form>
  `,
  styles: `
    .percents {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 6px;
      > span {
        flex: 1 1 auto;
        color: var(--mat-sys-on-surface-variant);
      }
    }
    @media (max-width: 479.98px) {
      .percents > span {
        flex-basis: 100%;
      }
    }
    ul {
      list-style: none;
      margin: 8px 0 12px;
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
      flex: 1 1 150px;
      min-width: 0;
      overflow-wrap: anywhere;
    }
    .price {
      flex: 0 1 130px;
    }
    .n {
      display: flex;
      align-items: center;
      font-variant-numeric: tabular-nums;
    }
    .how {
      display: flex;
      flex-wrap: wrap;
      gap: 0 16px;
      margin-bottom: 8px;
    }
    .place {
      width: 100%;
    }
    small {
      color: var(--mat-sys-on-surface-variant);
    }
    .bad {
      color: light-dark(#b3261e, #ffb4ab);
    }
  `,
})
export class ListManyDialog {
  protected readonly data = inject<Data>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<ListManyDialog, number>);
  private readonly api = inject(Api);
  private readonly preferences = inject(RecordPreferences);
  private readonly language = inject(LanguageService);
  protected readonly percents = QUICK_PERCENTS;
  protected readonly percent = signal(100);
  protected readonly currency = computed(() => this.preferences.value().currency);
  protected readonly lines = signal<Line[]>([]);
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly done = signal(0);
  protected readonly error = signal<string | null>(null);
  protected readonly inPerson = signal(true);
  protected readonly shipping = signal(true);
  protected readonly location = signal('');
  protected readonly ready = computed(
    () => this.lines().length > 0 && this.lines().every((l) => (cents(l.price) ?? 0) > 0),
  );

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
        // Sin saber lo que valen, los precios se escriben
        this.api.invoke(quoteItems, { itemIds, currency }).catch(() => []),
      ]);
      const by = new Map(quotes.map((q) => [q.itemId, q]));
      this.lines.set(
        mine
          .filter((u) => u.inCollection && u.quantity > 0)
          .map((u) => {
            const q = by.get(u.itemId);
            const used = Object.keys(u.languages).filter((c) => u.languages[c] > 0);
            const value =
              (used.length === 1 ? q?.languages?.[used[0]] : undefined) ?? q?.unitCents ?? null;
            return { mine: u, quantity: 1, value, price: this.at(value), own: false };
          }),
      );
    } catch (e) {
      this.error.set(problemKey(e));
    } finally {
      this.loading.set(false);
    }
  }

  private at(value: number | null): number | null {
    return value ? Math.max(1, Math.round((value * this.percent()) / 100)) / 100 : null;
  }

  protected fmt(amount: number): string {
    return money(amount, this.currency(), this.language.current());
  }

  protected ask(percent: number): void {
    this.percent.set(percent);
    this.lines.update((all) =>
      all.map((l) => (l.own || l.value === null ? l : { ...l, price: this.at(l.value) })),
    );
  }

  protected change(line: Line, patch: Partial<Line>): void {
    this.lines.update((all) => all.map((l) => (l === line ? { ...l, ...patch } : l)));
  }

  protected drop(line: Line): void {
    this.lines.update((all) => all.filter((l) => l !== line));
  }

  protected close(): void {
    this.ref.close(this.done() || undefined);
  }

  protected async save(): Promise<void> {
    if (!this.ready() || this.busy()) return;
    this.busy.set(true);
    this.error.set(null);
    const shipping = [
      ...(this.inPerson() ? ['IN_PERSON'] : []),
      ...(this.shipping() ? ['SHIPPING'] : []),
    ];
    const all = this.lines();
    try {
      for (let i = 0; i < all.length; i += BATCH) {
        const result = await this.api.invoke(createListings, {
          body: {
            listings: all.slice(i, i + BATCH).map((l) => ({
              itemId: l.mine.itemId,
              type: 'SALE',
              priceCents: cents(l.price)!,
              currency: this.currency(),
              condition: l.mine.condition ?? undefined,
              quantity: l.quantity,
              shipping,
              location: this.location().trim() || undefined,
              editionId: l.mine.editionId ?? undefined,
            })),
          },
        });
        this.done.update((n) => n + result.created.length);
        const failed = new Map(result.failures.map((f) => [f.itemId, f.error]));
        this.lines.update((now) =>
          now
            .filter((l) => !result.created.includes(l.mine.itemId))
            .map((l) => {
              const code = failed.get(l.mine.itemId);
              if (!code) return l;
              return { ...l, error: 'errors.' + (KNOWN_PROBLEMS.has(code) ? code : 'generic') };
            }),
        );
      }
      if (!this.lines().length) this.close();
    } catch (e) {
      this.error.set(problemKey(e));
    } finally {
      this.busy.set(false);
    }
  }
}

/** Cuántos se han anunciado; undefined si ninguno. */
export function openListMany(
  dialog: MatDialog,
  itemIds: string[],
  known?: UserItemView[],
): Promise<number | undefined> {
  return firstValueFrom(
    dialog
      .open<ListManyDialog, Data, number>(ListManyDialog, {
        data: { itemIds, known },
        width: '640px',
        maxWidth: '96vw',
        disableClose: true,
      })
      .afterClosed(),
  );
}
