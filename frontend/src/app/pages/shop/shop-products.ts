import { EditionSelect } from '../../shared/editions';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import {
  MatAutocompleteModule,
  MatAutocompleteSelectedEvent,
} from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { autocompleteItems } from '../../api/fn/items-controller/autocomplete-items';
import { createShopProduct } from '../../api/fn/products-controller/create-shop-product';
import { deleteShopProduct } from '../../api/fn/products-controller/delete-shop-product';
import { getShop } from '../../api/fn/shops-controller/get-shop';
import { getShopPlan } from '../../api/fn/products-controller/get-shop-plan';
import { importShopInventory } from '../../api/fn/shop-extras-controller/import-shop-inventory';
import { listShopProducts } from '../../api/fn/products-controller/list-shop-products';
import { updateShopProduct } from '../../api/fn/products-controller/update-shop-product';
import { ItemSuggestionView } from '../../api/models/item-suggestion-view';
import { ProductView } from '../../api/models/product-view';
import { ShopPlanView } from '../../api/models/shop-plan-view';
import { InventoryImportView } from '../../api/models/inventory-import-view';
import { ShopView } from '../../api/models/shop-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { Dialogs } from '../../shared/dialogs';
import { EmptyState, SkeletonGrid } from '../../shared/states';

type Condition = 'MINT' | 'NEAR_MINT' | 'GOOD' | 'PLAYED' | 'POOR';

/** Precio en la moneda de la tienda. */
export function formatPrice(cents: number, currency: string, lang: string): string {
  return new Intl.NumberFormat(lang, { style: 'currency', currency }).format(cents / 100);
}

/**
 * Productos de la tienda (/shop/:slug/products, ADR-077): añadir items del catálogo con precio,
 * estado y existencias, editarlos en la lista, ocultarlos o quitarlos. Muestra el uso del plan.
 */
@Component({
  selector: 'hc-shop-products',
  imports: [
    EditionSelect,
    FormsModule,
    RouterLink,
    MatAutocompleteModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatSlideToggleModule,
    TranslocoDirective,
    EmptyState,
    SkeletonGrid,
  ],
  template: `
    <ng-container *transloco="let t">
      <header class="head">
        <div>
          <h1 class="page-title">{{ t('shop.products.title') }}</h1>
          @if (plan(); as p) {
            <p class="muted">
              @if (p.productLimit != null) {
                {{ t('shop.products.usage', { count: p.products, limit: p.productLimit }) }}
              } @else {
                {{ t('shop.products.unlimited', { count: p.products }) }}
              }
            </p>
          }
        </div>
        @if (plan() && !plan()!.pro) {
          <a mat-stroked-button routerLink="/shops/pro"
            ><mat-icon>workspace_premium</mat-icon>{{ t('shop.pro.cta') }}</a
          >
        }
      </header>

      @if (canEdit()) {
        <div class="import">
          @if (plan()?.features?.includes('shop.inventory.import')) {
            <button mat-stroked-button type="button" (click)="csvInput.click()">
              <mat-icon>upload_file</mat-icon>{{ t('shop.import.button') }}
            </button>
            <input
              #csvInput
              type="file"
              accept=".csv,text/csv,text/plain"
              hidden
              (change)="importCsv($event)"
            />
            <span class="muted small">{{ t('shop.import.hint') }}</span>
          } @else {
            <span class="muted small"
              ><mat-icon inline>workspace_premium</mat-icon> {{ t('shop.import.proOnly') }}</span
            >
          }
        </div>
        @if (report(); as r) {
          <div class="report" role="status">
            <strong>{{
              t('shop.import.result', { created: r.created, updated: r.updated })
            }}</strong>
            @if (r.errors.length) {
              <ul>
                @for (e of r.errors; track e.line) {
                  <li>
                    {{ t('shop.import.row', { line: e.line, value: e.value }) }} —
                    {{ t('shop.import.reasons.' + e.reason) }}
                  </li>
                }
              </ul>
            }
          </div>
        }
        <form class="add" (ngSubmit)="add()">
          <mat-form-field class="grow" subscriptSizing="dynamic">
            <mat-label>{{ t('shop.products.item') }}</mat-label>
            <mat-icon matPrefix>search</mat-icon>
            <input
              matInput
              name="item"
              [ngModel]="query"
              (ngModelChange)="search($event)"
              [matAutocomplete]="auto"
              autocomplete="off"
            />
            <mat-autocomplete
              #auto="matAutocomplete"
              (optionSelected)="pick($event)"
              [displayWith]="display"
            >
              @for (s of suggestions(); track s.id) {
                <mat-option [value]="s">
                  {{ s.title }} <small class="muted">· {{ s.contentTypeName }}</small>
                </mat-option>
              }
            </mat-autocomplete>
          </mat-form-field>
          <mat-form-field class="price" subscriptSizing="dynamic">
            <mat-label>{{ t('shop.products.price') }}</mat-label>
            <input
              matInput
              name="price"
              type="number"
              min="0"
              step="0.01"
              [(ngModel)]="price"
              required
            />
            <span matTextSuffix>€</span>
          </mat-form-field>
          <mat-form-field class="stock" subscriptSizing="dynamic">
            <mat-label>{{ t('shop.products.stock') }}</mat-label>
            <input matInput name="stock" type="number" min="0" [(ngModel)]="stock" required />
          </mat-form-field>
          <mat-form-field class="cond" subscriptSizing="dynamic">
            <mat-label>{{ t('shop.products.condition') }}</mat-label>
            <mat-select name="condition" [(ngModel)]="condition">
              <mat-option [value]="null">—</mat-option>
              @for (c of conditions; track c) {
                <mat-option [value]="c">{{ t('market.conditions.' + c) }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          @if (picked(); as item) {
            <hc-edition-select
              [itemId]="item.id"
              [value]="editionId"
              (changed)="editionId = $event"
            />
          }
          <button mat-flat-button type="submit" [disabled]="!picked() || price == null || saving()">
            <mat-icon>add</mat-icon>{{ t('shop.products.add') }}
          </button>
        </form>
      }

      @if (shop() && !shop()!.myRole) {
        <hc-empty-state icon="lock" [title]="t('shop.notMember')" />
      } @else if (loading()) {
        <hc-skeleton-grid [count]="4" layout="list" />
      } @else {
        <ul class="products">
          @for (p of products(); track p.id) {
            <li [class.hidden]="!p.visible || p.stock === 0">
              <span class="cover">
                @if (p.item.coverUrl) {
                  <img [src]="p.item.coverUrl" alt="" loading="lazy" />
                } @else {
                  <mat-icon>category</mat-icon>
                }
              </span>
              <div class="main">
                @if (p.item.hobby) {
                  <a [routerLink]="['/h', p.item.hobby, 'items', p.item.id]"
                    ><strong>{{ p.item.title }}</strong></a
                  >
                } @else {
                  <strong>{{ p.item.title }}</strong>
                }
                <span class="muted">
                  @if (p.editionLabel) {
                    {{ p.editionLabel }} ·
                  }
                  {{ p.condition ? t('market.conditions.' + p.condition) : '' }}
                  @if (p.stock === 0) {
                    · {{ t('shop.products.soldOut') }}
                  }
                  @if (!p.visible) {
                    · {{ t('shop.products.hiddenLabel') }}
                  }
                </span>
              </div>
              @if (canEdit()) {
                <mat-form-field class="price" subscriptSizing="dynamic">
                  <input
                    matInput
                    type="number"
                    min="0"
                    step="0.01"
                    [value]="p.priceCents / 100"
                    (change)="patch(p, { priceCents: toCents($any($event.target).value) })"
                    [attr.aria-label]="t('shop.products.price')"
                  />
                  <span matTextSuffix>€</span>
                </mat-form-field>
                <mat-form-field class="stock" subscriptSizing="dynamic">
                  <input
                    matInput
                    type="number"
                    min="0"
                    [value]="p.stock"
                    (change)="patch(p, { stock: +$any($event.target).value })"
                    [attr.aria-label]="t('shop.products.stock')"
                  />
                </mat-form-field>
                <mat-slide-toggle
                  [checked]="p.visible"
                  (change)="patch(p, { visible: $event.checked })"
                  [attr.aria-label]="t('shop.products.visible')"
                />
                <button
                  mat-icon-button
                  (click)="remove(p)"
                  [attr.aria-label]="t('shop.products.remove')"
                >
                  <mat-icon>delete</mat-icon>
                </button>
              } @else {
                <strong>{{ price_(p) }}</strong>
                <span class="muted">{{ t('shop.products.stockN', { count: p.stock }) }}</span>
              }
            </li>
          } @empty {
            <li class="empty-item">
              <hc-empty-state
                compact
                icon="inventory_2"
                [title]="t('shop.products.empty')"
                [text]="t('shop.products.emptyText')"
              />
            </li>
          }
        </ul>
      }
    </ng-container>
  `,
  styles: `
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .head {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      flex-wrap: wrap;
      gap: 12px;
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .import {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: 10px;
      margin: 8px 0 16px;
      .upload {
        cursor: pointer;
      }
    }
    .report {
      margin-bottom: 12px;
      padding: 12px 14px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      ul {
        margin: 6px 0 0;
        padding-left: 18px;
        max-height: 200px;
        overflow: auto;
      }
    }
    .add {
      display: flex;
      flex-wrap: wrap;
      gap: 12px;
      align-items: center;
      margin-bottom: 24px;
      .grow {
        flex: 1 1 280px;
      }
    }
    .price {
      width: 120px;
    }
    .stock {
      width: 110px;
    }
    .cond {
      width: 160px;
    }
    .products {
      list-style: none;
      padding: 0;
      margin: 0;
      li {
        display: flex;
        align-items: center;
        gap: 12px;
        padding: 8px 0;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
        &.hidden .main {
          opacity: 0.6;
        }
      }
    }
    .cover {
      width: 44px;
      height: 58px;
      flex: none;
      border-radius: var(--hc-radius-sm);
      overflow: hidden;
      display: grid;
      place-items: center;
      background: var(--mat-sys-surface-container);
      img {
        width: 100%;
        height: 100%;
        object-fit: cover;
      }
    }
    .main {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
      a {
        color: inherit;
      }
    }
    @media (max-width: 600px) {
      .products li {
        flex-wrap: wrap;
      }
    }
  `,
})
export class ShopProducts {
  readonly slug = input.required<string>();
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);
  private readonly lang = inject(LanguageService);

  protected readonly conditions: Condition[] = ['MINT', 'NEAR_MINT', 'GOOD', 'PLAYED', 'POOR'];
  protected readonly shop = signal<ShopView | null>(null);
  protected readonly plan = signal<ShopPlanView | null>(null);
  protected readonly products = signal<ProductView[]>([]);
  protected readonly loading = signal(true);
  protected readonly saving = signal(false);
  protected readonly suggestions = signal<ItemSuggestionView[]>([]);
  protected readonly report = signal<InventoryImportView | null>(null);
  protected readonly picked = signal<ItemSuggestionView | null>(null);
  protected readonly canEdit = computed(() => {
    const role = this.shop()?.myRole;
    return role === 'OWNER' || role === 'MANAGER';
  });
  protected query = '';
  protected price: number | null = null;
  protected stock = 1;
  protected condition: Condition | null = null;
  protected editionId: string | null = null;
  private timer: ReturnType<typeof setTimeout> | undefined;

  protected readonly display = (s: ItemSuggestionView | string | null) =>
    typeof s === 'string' ? s : (s?.title ?? '');

  constructor() {
    effect(() => {
      const slug = this.slug();
      untracked(() =>
        this.api
          .invoke(getShop, { slug })
          .then((s) => {
            this.shop.set(s);
            this.reload();
          })
          .catch((e) => this.error(e)),
      );
    });
  }

  private reload(): void {
    const s = this.shop();
    if (!s) return;
    this.api.invoke(getShopPlan, { id: s.id }).then((p) => this.plan.set(p));
    this.api
      .invoke(listShopProducts, { id: s.id })
      .then((p) => this.products.set(p))
      .catch((e) => this.error(e))
      .finally(() => this.loading.set(false));
  }

  /** Importar el inventario desde un CSV (Tienda Pro). */
  protected importCsv(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    const s = this.shop();
    if (!file || !s) return;
    file
      .text()
      .then((csv) => this.api.invoke(importShopInventory, { id: s.id, body: { csv } }))
      .then((r) => {
        this.report.set(r);
        this.reload();
      })
      .catch((e) => this.error(e));
  }

  protected search(value: string | ItemSuggestionView): void {
    if (typeof value !== 'string') return;
    this.query = value;
    this.picked.set(null);
    clearTimeout(this.timer);
    if (value.trim().length < 2) {
      this.suggestions.set([]);
      return;
    }
    this.timer = setTimeout(
      () =>
        this.api
          .invoke(autocompleteItems, { q: value.trim(), limit: 10 })
          .then((s) => this.suggestions.set(s))
          .catch(() => this.suggestions.set([])),
      200,
    );
  }

  protected pick(event: MatAutocompleteSelectedEvent): void {
    this.picked.set(event.option.value as ItemSuggestionView);
  }

  protected add(): void {
    const s = this.shop();
    const item = this.picked();
    if (!s || !item || this.price == null) return;
    this.saving.set(true);
    this.api
      .invoke(createShopProduct, {
        id: s.id,
        body: {
          itemId: item.id,
          priceCents: this.toCents(this.price),
          stock: Math.max(0, Math.round(this.stock)),
          condition: this.condition ?? undefined,
          editionId: this.editionId ?? undefined,
        },
      })
      .then(() => {
        this.query = '';
        this.editionId = null;
        this.picked.set(null);
        this.price = null;
        this.stock = 1;
        this.suggestions.set([]);
        this.reload();
      })
      .catch((e) => this.error(e))
      .finally(() => this.saving.set(false));
  }

  protected patch(
    p: ProductView,
    change: Partial<{ priceCents: number; stock: number; visible: boolean }>,
  ): void {
    const s = this.shop();
    if (!s) return;
    this.api
      .invoke(updateShopProduct, {
        id: s.id,
        productId: p.id,
        body: {
          itemId: p.item.id,
          priceCents: change.priceCents ?? p.priceCents,
          currency: p.currency,
          condition: (p.condition ?? undefined) as Condition | undefined,
          stock: change.stock ?? p.stock,
          note: p.note,
          visible: change.visible ?? p.visible,
          editionId: p.editionId ?? undefined,
        },
      })
      .then((next) =>
        this.products.update((list) => list.map((x) => (x.id === next.id ? next : x))),
      )
      .catch((e) => {
        this.error(e);
        this.reload();
      });
  }

  protected async remove(p: ProductView): Promise<void> {
    const s = this.shop();
    if (!s) return;
    if (
      !(await this.dialogs.confirm(
        this.i18n.translate('shop.products.removeConfirm', { name: p.item.title }),
        { danger: true },
      ))
    )
      return;
    this.api
      .invoke(deleteShopProduct, { id: s.id, productId: p.id })
      .then(() => this.reload())
      .catch((e) => this.error(e));
  }

  protected toCents(value: number | string): number {
    return Math.max(0, Math.round(Number(value) * 100));
  }

  protected price_(p: ProductView): string {
    return formatPrice(p.priceCents, p.currency, this.lang.current());
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
