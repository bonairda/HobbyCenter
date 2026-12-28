import { SmallImage } from '../../shared/small-image';
import { EditionSelect } from '../../shared/editions';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { RouterLink } from '@angular/router';
import {
  MatAutocompleteModule,
  MatAutocompleteSelectedEvent,
} from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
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
import { uploadFile } from '../../api/fn/files-controller/upload-file';
import { ProductRequest } from '../../api/models/product-request';
import { NavigationService } from '../../core/navigation/navigation.service';
import { ItemSuggestionView } from '../../api/models/item-suggestion-view';
import { ProductView } from '../../api/models/product-view';
import { ShopPlanView } from '../../api/models/shop-plan-view';
import { InventoryImportView } from '../../api/models/inventory-import-view';
import { ShopView } from '../../api/models/shop-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { openLinkDialog } from '../ledger/link-dialog';
import { Dialogs } from '../../shared/dialogs';
import { EmptyState, SkeletonGrid } from '../../shared/states';

type Condition = 'SEALED' | 'MINT' | 'NEAR_MINT' | 'GOOD' | 'PLAYED' | 'POOR';

/** Precio en la moneda de la tienda. */
export function formatPrice(cents: number, currency: string, lang: string): string {
  return new Intl.NumberFormat(lang, { style: 'currency', currency }).format(cents / 100);
}

/** Fotos de un producto propio, como en los anuncios del mercado. */
const MAX_PHOTOS = 6;

/** Lo propio de un producto que no está en el catálogo (ADR-140). */
interface CustomDraft {
  title: string;
  hobby: string | null;
  section: string | null;
  description: string;
  photos: { id: string; url: string }[];
}

/**
 * Productos de la tienda (/shop/:slug/products, ADR-077): añadir items del catálogo con precio,
 * estado y existencias, editarlos en la lista, ocultarlos o quitarlos. Muestra el uso del plan.
 * Un producto propio (pack, lote, caja…; ADR-140) lleva su nombre, hobby, fotos y descripción.
 */
@Component({
  selector: 'hc-shop-products',
  imports: [
    SmallImage,
    EditionSelect,
    FormsModule,
    RouterLink,
    MatAutocompleteModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatSlideToggleModule,
    MatTooltipModule,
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
        <mat-button-toggle-group
          class="mode"
          [value]="mode()"
          (change)="setMode($event.value)"
          [attr.aria-label]="t('shop.products.kind')"
        >
          <mat-button-toggle value="item">{{ t('shop.products.fromCatalog') }}</mat-button-toggle>
          <mat-button-toggle value="custom">{{ t('shop.products.custom') }}</mat-button-toggle>
        </mat-button-toggle-group>
        @if (mode() === 'custom') {
          <form class="custom" #customForm="ngForm" (ngSubmit)="saveCustom(customForm)">
            <p class="muted small">
              {{ editing() ? t('shop.products.editingCustom') : t('shop.products.customHint') }}
            </p>
            <div class="row">
              <mat-form-field class="grow">
                <mat-label>{{ t('shop.products.name') }}</mat-label>
                <input matInput name="title" maxlength="120" [(ngModel)]="draft.title" required />
              </mat-form-field>
              <mat-form-field class="hobby">
                <mat-label>{{ t('shop.products.hobby') }}</mat-label>
                <mat-select
                  name="hobby"
                  [(ngModel)]="draft.hobby"
                  (ngModelChange)="draft.section = null"
                  required
                >
                  @for (h of hobbies(); track h.slug) {
                    <mat-option [value]="h.slug">{{ h.name }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
              @if (sectionsOf(draft.hobby); as sections) {
                @if (sections.length > 1) {
                  <mat-form-field class="hobby">
                    <mat-label>{{ t('shop.products.section') }}</mat-label>
                    <mat-select name="section" [(ngModel)]="draft.section" required>
                      @for (c of sections; track c.code) {
                        <mat-option [value]="c.code">{{ c.label }}</mat-option>
                      }
                    </mat-select>
                  </mat-form-field>
                }
              }
            </div>
            <mat-form-field class="full">
              <mat-label>{{ t('shop.products.description') }}</mat-label>
              <textarea
                matInput
                name="description"
                rows="3"
                maxlength="2000"
                [(ngModel)]="draft.description"
              ></textarea>
            </mat-form-field>
            <div class="photos">
              @for (ph of draft.photos; track ph.id; let i = $index) {
                <span class="photo">
                  <img [src]="ph.url" alt="" />
                  <button
                    mat-icon-button
                    type="button"
                    (click)="draft.photos.splice(i, 1)"
                    [attr.aria-label]="t('shop.products.removePhoto')"
                  >
                    <mat-icon>close</mat-icon>
                  </button>
                </span>
              }
              @if (draft.photos.length < maxPhotos) {
                <button
                  mat-stroked-button
                  type="button"
                  [disabled]="uploading()"
                  (click)="photoInput.click()"
                >
                  <mat-icon>add_a_photo</mat-icon>{{ t('shop.products.addPhoto') }}
                </button>
                <input
                  #photoInput
                  type="file"
                  accept="image/*"
                  hidden
                  (change)="uploadPhoto($event)"
                />
              }
            </div>
            <div class="row">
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
              <button mat-flat-button type="submit" [disabled]="!customReady() || saving()">
                <mat-icon>{{ editing() ? 'save' : 'add' }}</mat-icon>{{
                  editing() ? t('shop.products.save') : t('shop.products.add')
                }}
              </button>
              @if (editing()) {
                <button
                  mat-button
                  type="button"
                  (click)="customForm.resetForm(); setMode('custom')"
                >
                  {{ t('shop.products.cancelEdit') }}
                </button>
              }
            </div>
          </form>
        } @else {
          <form class="add" #addForm="ngForm" (ngSubmit)="add(addForm)">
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
                    <span class="found">
                      @if (s.coverUrl) {
                        <img [src]="s.coverUrl | smallImage" alt="" />
                      } @else {
                        <mat-icon>category</mat-icon>
                      }
                      <span>
                        {{ s.title }}
                        <small class="muted">{{ s.detail || s.contentTypeName }}</small>
                      </span>
                    </span>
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
            <button
              mat-flat-button
              type="submit"
              [disabled]="!picked() || price == null || saving()"
            >
              <mat-icon>add</mat-icon>{{ t('shop.products.add') }}
            </button>
          </form>
        }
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
                  <img [src]="p.item.coverUrl | smallImage" alt="" loading="lazy" />
                } @else {
                  <mat-icon>category</mat-icon>
                }
              </span>
              <div class="main">
                @if (p.item.hobby && p.item.id) {
                  <a [routerLink]="['/h', p.item.hobby, 'items', p.item.id]"
                    ><strong>{{ p.item.title }}</strong></a
                  >
                } @else {
                  <strong>{{ p.item.title }}</strong>
                }
                <span class="muted">{{ details(p, t) }}</span>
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
                  [aria-label]="t('shop.products.visible')"
                />
                @if (p.custom) {
                  <button
                    mat-icon-button
                    (click)="link(p)"
                    [attr.aria-label]="t('ledger.link.action') + ': ' + p.item.title"
                    [matTooltip]="t('ledger.link.action')"
                  >
                    <mat-icon>add_link</mat-icon>
                  </button>
                  <button
                    mat-icon-button
                    (click)="edit(p)"
                    [attr.aria-label]="t('shop.products.edit', { name: p.item.title })"
                  >
                    <mat-icon>edit</mat-icon>
                  </button>
                }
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
    .found {
      display: flex;
      align-items: center;
      gap: 10px;
      padding: 4px 0;
      line-height: 1.3;
      img {
        width: 32px;
        height: 44px;
        object-fit: contain;
      }
      small {
        display: block;
      }
    }
    .mode {
      margin-bottom: 12px;
    }
    .custom {
      margin-bottom: 24px;
      .row {
        display: flex;
        flex-wrap: wrap;
        gap: 12px;
        align-items: center;
      }
      .grow {
        flex: 1 1 260px;
      }
      .hobby {
        flex: 0 1 200px;
      }
      .full {
        width: 100%;
      }
    }
    .photos {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;
      margin-bottom: 12px;
    }
    .photo {
      position: relative;
      width: 72px;
      height: 72px;
      border-radius: var(--hc-radius-sm);
      overflow: hidden;
      background: var(--mat-sys-surface-container);
      img {
        width: 100%;
        height: 100%;
        object-fit: contain;
      }
      button {
        position: absolute;
        top: -4px;
        right: -4px;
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
        object-fit: contain;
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
  private readonly dialog = inject(MatDialog);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);
  private readonly lang = inject(LanguageService);
  private readonly navigation = inject(NavigationService);

  protected readonly conditions: Condition[] = [
    'SEALED',
    'MINT',
    'NEAR_MINT',
    'GOOD',
    'PLAYED',
    'POOR',
  ];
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
  protected readonly maxPhotos = MAX_PHOTOS;
  protected readonly mode = signal<'item' | 'custom'>('item');
  /** Producto propio que se está editando. */
  protected readonly editing = signal<ProductView | null>(null);
  protected readonly uploading = signal(false);
  protected readonly hobbies = this.navigation.hobbies;
  protected draft: CustomDraft = emptyDraft();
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

  protected add(form: NgForm): void {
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
        // Listo para el siguiente, sin el precio en rojo
        form.resetForm({ item: '', price: null, stock: 1, condition: this.condition });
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
          ...(p.custom
            ? this.customBody({
                title: p.item.title,
                hobby: p.item.hobby ?? null,
                section: p.section ?? null,
                description: p.description ?? '',
                photos: p.photoFileIds.map((id) => ({ id, url: '' })),
              })
            : { itemId: p.item.id }),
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

  /** Un producto propio que ya está en el catálogo, con su ficha (ADR-355). */
  protected async link(p: ProductView): Promise<void> {
    const s = this.shop();
    if (!s) return;
    const done = await openLinkDialog(this.dialog, {
      title: p.item.title,
      hobby: p.item.hobby,
      collection: false,
      save: async ({ itemId }) => {
        await this.api.invoke(updateShopProduct, {
          id: s.id,
          productId: p.id,
          body: {
            itemId,
            priceCents: p.priceCents,
            currency: p.currency,
            condition: (p.condition ?? undefined) as Condition | undefined,
            stock: p.stock,
            note: p.note,
            visible: p.visible,
          },
        });
        return { linked: 1 };
      },
    });
    if (!done) return;
    this.snack.open(this.i18n.translate('ledger.link.done', { count: 1 }), undefined, {
      duration: 4000,
    });
    if (this.editing()?.id === p.id) this.setMode('custom');
    this.reload();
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

  protected setMode(mode: 'item' | 'custom'): void {
    this.mode.set(mode);
    this.editing.set(null);
    this.draft = emptyDraft();
    this.price = null;
    this.stock = 1;
    this.condition = null;
  }

  /** Secciones del hobby elegido (ADR-124): si hay más de una, el producto es de una. */
  protected sectionsOf(hobby: string | null) {
    return this.hobbies().find((h) => h.slug === hobby)?.sections ?? [];
  }

  protected customReady(): boolean {
    const d = this.draft;
    return (
      !!d.title.trim() &&
      !!d.hobby &&
      this.price != null &&
      (this.sectionsOf(d.hobby).length < 2 || !!d.section)
    );
  }

  protected uploadPhoto(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file || this.draft.photos.length >= MAX_PHOTOS) return;
    this.uploading.set(true);
    this.api
      .invoke(uploadFile, { purpose: 'LISTING_PHOTO', body: { file } })
      .then((f) => this.draft.photos.push({ id: f.id, url: f.url }))
      .catch((e) => this.error(e))
      .finally(() => this.uploading.set(false));
  }

  /** Cargar un producto propio en el formulario para cambiar su texto, fotos o precio. */
  protected edit(p: ProductView): void {
    this.mode.set('custom');
    this.editing.set(p);
    this.draft = {
      title: p.item.title,
      hobby: p.item.hobby ?? null,
      section: p.section ?? null,
      description: p.description ?? '',
      photos: p.photoFileIds.map((id, i) => ({ id, url: p.photoUrls[i] })),
    };
    this.price = p.priceCents / 100;
    this.stock = p.stock;
    this.condition = (p.condition ?? null) as Condition | null;
  }

  /** «Producto propio · Edición · Estado · agotado · oculto», solo con lo que haya. */
  protected details(p: ProductView, t: (key: string) => string): string {
    return [
      p.custom ? t('shop.products.customLabel') : null,
      p.editionLabel,
      p.condition ? t('market.conditions.' + p.condition) : null,
      p.stock === 0 ? t('shop.products.soldOut') : null,
      p.visible ? null : t('shop.products.hiddenLabel'),
    ]
      .filter(Boolean)
      .join(' · ');
  }

  protected saveCustom(form: NgForm): void {
    const s = this.shop();
    if (!s || !this.customReady()) return;
    const editing = this.editing();
    const body: ProductRequest = {
      ...this.customBody(this.draft),
      priceCents: this.toCents(this.price!),
      stock: Math.max(0, Math.round(this.stock)),
      condition: this.condition ?? undefined,
      currency: editing?.currency,
      note: editing?.note,
      visible: editing?.visible ?? true,
    };
    this.saving.set(true);
    const call = editing
      ? this.api.invoke(updateShopProduct, { id: s.id, productId: editing.id, body })
      : this.api.invoke(createShopProduct, { id: s.id, body });
    call
      .then(() => {
        form.resetForm();
        this.setMode('custom');
        this.reload();
      })
      .catch((e) => this.error(e))
      .finally(() => this.saving.set(false));
  }

  private customBody(d: CustomDraft): Partial<ProductRequest> {
    return {
      title: d.title.trim(),
      hobby: d.hobby ?? undefined,
      section: d.section ?? undefined,
      description: d.description.trim() || undefined,
      photoFileIds: d.photos.map((p) => p.id),
    };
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

function emptyDraft(): CustomDraft {
  return { title: '', hobby: null, section: null, description: '', photos: [] };
}
