import { SmallImage } from '../../shared/small-image';
import { MatDialog } from '@angular/material/dialog';
import { openBuyDialog } from '../../shared/shop-buy';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { createReservation } from '../../api/fn/reservations-controller/create-reservation';
import { listItemShopOffers } from '../../api/fn/products-controller/list-item-shop-offers';
import { listPublicPlans } from '../../api/fn/entitlements-controller/list-public-plans';
import { listShopCatalog } from '../../api/fn/products-controller/list-shop-catalog';
import { listShopOffers } from '../../api/fn/products-controller/list-shop-offers';
import { startCheckout } from '../../api/fn/billing-controller/start-checkout';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MarketShopOfferView } from '../../api/models/market-shop-offer-view';
import { PublicPlanView } from '../../api/models/public-plan-view';
import { ProductView } from '../../api/models/product-view';
import { ShopOfferView } from '../../api/models/shop-offer-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { formatPrice } from './shop-products';
import { openProductDialog } from './shop-product-dialog';
import { ActivatedRoute } from '@angular/router';

/** «En tiendas»: quién vende el item, en su ficha (ADR-077). */
@Component({
  selector: 'hc-shop-offers',
  imports: [
    SmallImage,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    @if (offers().length) {
      <section class="offers" *transloco="let t" aria-labelledby="offers-title">
        <h2 id="offers-title">{{ t('shop.offers.title') }}</h2>
        <ul>
          @for (o of offers(); track o.productId) {
            <li [class.featured]="o.featured">
              <a class="shop" [routerLink]="['/s', o.shopSlug]">
                <span class="logo" aria-hidden="true">
                  @if (o.logoUrl) {
                    <img [src]="o.logoUrl | smallImage" alt="" />
                  } @else {
                    <mat-icon>storefront</mat-icon>
                  }
                </span>
                <span class="names">
                  <strong>
                    {{ o.shopName }}
                    @if (o.verified) {
                      <mat-icon class="verified" [attr.aria-label]="t('shop.verified')"
                        >verified</mat-icon
                      >
                    }
                  </strong>
                  <small>
                    {{ o.city }}
                    @if (o.condition) {
                      · {{ t('market.conditions.' + o.condition) }}
                    }
                    · {{ t('shop.products.stockN', { count: o.stock }) }}
                  </small>
                </span>
              </a>
              @if (o.featured) {
                <span class="badge">{{ t('shop.offers.featured') }}</span>
              }
              <strong class="price card-price">{{ price(o) }}</strong>
              @if (auth.isAuthenticated()) {
                <span class="buttons">
                  <button mat-flat-button type="button" (click)="buy(o)">
                    <mat-icon>shopping_cart</mat-icon>{{ t('shopBuy.buy') }}
                  </button>
                  <button
                    mat-stroked-button
                    type="button"
                    (click)="toggle(o)"
                    [attr.aria-expanded]="open() === o.productId"
                  >
                    <mat-icon>bookmark_add</mat-icon>{{ t('reservations.reserve') }}
                  </button>
                </span>
              }
              @if (open() === o.productId) {
                <form class="reserve" (ngSubmit)="reserve(o)">
                  <mat-form-field class="qty" subscriptSizing="dynamic">
                    <mat-label>{{ t('reservations.quantity') }}</mat-label>
                    <mat-select name="qty" [(ngModel)]="quantity">
                      @for (n of quantities(o); track n) {
                        <mat-option [value]="n">{{ n }}</mat-option>
                      }
                    </mat-select>
                  </mat-form-field>
                  <mat-form-field class="note" subscriptSizing="dynamic">
                    <mat-label>{{ t('reservations.note') }}</mat-label>
                    <input matInput name="note" [(ngModel)]="note" maxlength="500" />
                  </mat-form-field>
                  <button mat-flat-button type="submit" [disabled]="busy()">
                    {{ t('reservations.send') }}
                  </button>
                  <p class="hint">{{ t('reservations.reserveHint') }}</p>
                </form>
              }
            </li>
          }
        </ul>
      </section>
    }
  `,
  styles: `
    .offers {
      margin: 24px 0;
    }
    h2 {
      font: var(--mat-sys-title-large);
      margin: 0 0 8px;
    }
    ul {
      list-style: none;
      padding: 0;
      margin: 0;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      overflow: hidden;
    }
    li {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 12px;
      padding: 10px 14px;
      & + li {
        border-top: 1px solid var(--mat-sys-outline-variant);
      }
      &.featured {
        background: var(--mat-sys-surface-container-low);
      }
    }
    .shop {
      flex: 1;
      min-width: 0;
      display: flex;
      align-items: center;
      gap: 12px;
      color: inherit;
      text-decoration: none;
    }
    .logo {
      width: 40px;
      height: 40px;
      flex: none;
      border-radius: var(--hc-radius);
      overflow: hidden;
      display: grid;
      place-items: center;
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
      img {
        width: 100%;
        height: 100%;
        object-fit: cover;
      }
    }
    .names {
      display: flex;
      flex-direction: column;
      strong {
        display: inline-flex;
        align-items: center;
        gap: 4px;
      }
      small {
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .buttons {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
    .verified {
      font-size: 16px;
      width: 16px;
      height: 16px;
      color: var(--mat-sys-primary);
      font-variation-settings: 'FILL' 1;
    }
    .badge {
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      font: var(--mat-sys-label-small);
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
    }
    .price {
      font: var(--mat-sys-title-medium);
    }
    .reserve {
      flex-basis: 100%;
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      align-items: center;
      .qty {
        width: 100px;
      }
      .note {
        flex: 1 1 220px;
      }
      .hint {
        flex-basis: 100%;
        margin: 0;
        font: var(--mat-sys-body-small);
        color: var(--mat-sys-on-surface-variant);
      }
    }
  `,
})
export class ShopOffers {
  readonly itemId = input.required<string>();
  /** Título del item (para el diálogo de compra). */
  readonly title = input('');
  private readonly api = inject(Api);
  private readonly lang = inject(LanguageService);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly auth = inject(AuthService);
  protected readonly offers = signal<ShopOfferView[]>([]);
  protected readonly open = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected quantity = 1;
  protected note = '';

  private readonly dialog = inject(MatDialog);

  protected async buy(o: ShopOfferView): Promise<void> {
    const order = await openBuyDialog(this.dialog, {
      shopId: o.shopId,
      shopName: o.shopName,
      productId: o.productId,
      title: this.title(),
      priceCents: o.priceCents,
      currency: o.currency,
      stock: o.stock,
    });
    if (order) void this.router.navigate(['/reservations', order.id]);
  }

  protected toggle(o: ShopOfferView): void {
    this.quantity = 1;
    this.note = '';
    this.open.set(this.open() === o.productId ? null : o.productId);
  }

  protected quantities(o: ShopOfferView): number[] {
    return Array.from({ length: Math.min(o.stock, 20) }, (_, i) => i + 1);
  }

  protected reserve(o: ShopOfferView): void {
    this.busy.set(true);
    this.api
      .invoke(createReservation, {
        id: o.shopId,
        productId: o.productId,
        body: { quantity: this.quantity, message: this.note.trim() || undefined },
      })
      .then((r) => {
        this.open.set(null);
        this.snack
          .open(
            this.i18n.translate('reservations.sent', { shop: o.shopName }),
            this.i18n.translate('reservations.view'),
            {
              duration: 6000,
            },
          )
          .onAction()
          .subscribe(() => void this.router.navigate(['/reservations', r.id]));
      })
      .catch((e) =>
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 }),
      )
      .finally(() => this.busy.set(false));
  }

  constructor() {
    effect(() => {
      const id = this.itemId();
      untracked(() =>
        this.api
          .invoke(listItemShopOffers, { id })
          .then((o) => this.offers.set(o))
          .catch(() => this.offers.set([])),
      );
    });
  }

  protected price(o: ShopOfferView): string {
    return formatPrice(o.priceCents, o.currency, this.lang.current());
  }
}

/** Productos a la venta en la página pública de una tienda. */
@Component({
  selector: 'hc-shop-catalog',
  imports: [RouterLink, NgTemplateOutlet, MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @if (products().length) {
        <h2>{{ t('shop.products.forSale') }}</h2>
        <div class="grid">
          @for (p of products(); track p.id) {
            <div class="card">
              <ng-template #body>
                <span class="cover">
                  @if (p.item.coverUrl) {
                    <img [src]="p.item.coverUrl" alt="" loading="lazy" />
                  } @else {
                    <mat-icon>{{ p.custom ? 'inventory_2' : 'category' }}</mat-icon>
                  }
                </span>
                <strong class="title">{{ p.item.title }}</strong>
                <span class="meta">
                  <strong>{{ price(p) }}</strong>
                  @if (p.condition) {
                    · {{ t('market.conditions.' + p.condition) }}
                  }
                  ·
                  {{
                    p.stock > 0
                      ? t('shop.products.stockN', { count: p.stock })
                      : t('shop.products.soldOut')
                  }}
                </span>
              </ng-template>
              @if (p.custom) {
                <button type="button" class="link" (click)="details(p)">
                  <ng-container [ngTemplateOutlet]="body" />
                </button>
              } @else {
                <a
                  class="link"
                  [routerLink]="p.item.hobby ? ['/h', p.item.hobby, 'items', p.item.id] : null"
                >
                  <ng-container [ngTemplateOutlet]="body" />
                </a>
              }
              @if (auth.isAuthenticated() && !own() && p.stock > 0) {
                <button
                  mat-flat-button
                  type="button"
                  (click)="buy(p)"
                  [attr.aria-label]="t('shopBuy.buyItem', { title: p.item.title })"
                >
                  <mat-icon>shopping_cart</mat-icon>{{ t('shopBuy.buy') }}
                </button>
              }
            </div>
          }
        </div>
      }
    </ng-container>
  `,
  styles: `
    h2 {
      font: var(--mat-sys-title-large);
      margin: 24px 0 12px;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
      gap: 16px;
    }
    .card {
      display: flex;
      flex-direction: column;
      gap: 8px;
    }
    .link {
      display: flex;
      flex-direction: column;
      gap: 4px;
      color: inherit;
      text-decoration: none;
    }
    /* El botón, siempre al pie: los nombres largos no lo descolocan */
    .card > button {
      margin-top: auto;
    }
    button.link {
      padding: 0;
      border: 0;
      background: none;
      font: inherit;
      text-align: start;
      cursor: pointer;
    }
    .cover {
      aspect-ratio: 3 / 4;
      border-radius: var(--hc-radius);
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
    .title {
      font: var(--mat-sys-title-small);
    }
    .meta {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class ShopCatalog {
  readonly slug = input.required<string>();
  readonly shopId = input.required<string>();
  readonly shopName = input.required<string>();
  /** Quien mira es de la tienda: no se compra a sí misma. */
  readonly own = input(false);
  protected readonly auth = inject(AuthService);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);

  /** Ficha de un producto propio (ADR-140), con su botón de comprar. */
  protected async details(p: ProductView): Promise<void> {
    if (
      await openProductDialog(
        this.dialog,
        p,
        this.auth.isAuthenticated() && !this.own() && p.stock > 0,
      )
    ) {
      await this.buy(p);
    }
  }

  protected async buy(p: ProductView): Promise<void> {
    const order = await openBuyDialog(this.dialog, {
      shopId: this.shopId(),
      shopName: this.shopName(),
      productId: p.id,
      title: p.item.title,
      priceCents: p.priceCents,
      currency: p.currency,
      stock: p.stock,
    });
    if (order) void this.router.navigate(['/reservations', order.id]);
  }
  private readonly api = inject(Api);
  private readonly lang = inject(LanguageService);
  private readonly route = inject(ActivatedRoute);
  protected readonly products = signal<ProductView[]>([]);

  constructor() {
    effect(() => {
      const slug = this.slug();
      untracked(() =>
        this.api
          .invoke(listShopCatalog, { slug })
          .then((p) => {
            this.products.set(p);
            // Desde el mercado se llega a un producto propio con ?product=
            const wanted = this.route.snapshot.queryParamMap.get('product');
            const found = p.find((x) => x.id === wanted && x.custom);
            if (found) void this.details(found);
          })
          .catch(() => this.products.set([])),
      );
    });
  }

  protected price(p: ProductView): string {
    return formatPrice(p.priceCents, p.currency, this.lang.current());
  }
}

/** «Tienda Pro» (/shops/pro): qué incluye y suscribirse (ADR-077). */
@Component({
  selector: 'hc-shop-pro',
  imports: [RouterLink, MatButtonModule, MatButtonToggleModule, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('shop.pro.title') }}</h1>
      <p class="lead">{{ t('shop.pro.lead') }}</p>
      @if (checkout() === 'cancelled') {
        <p class="notice info">{{ t('shop.pro.cancelled') }}</p>
      }
      <div class="compare">
        <section class="plan">
          <h2>{{ t('shop.pro.free') }}</h2>
          <p class="price">0 €</p>
          <ul>
            @for (k of freeList; track k) {
              <li><mat-icon>check</mat-icon>{{ t('shop.pro.features.' + k) }}</li>
            }
          </ul>
        </section>
        <section class="plan pro">
          <h2>{{ t('shop.pro.name') }}</h2>
          @if (plan(); as p) {
            <p class="price">
              {{
                interval() === 'year'
                  ? money(p.priceYearlyCents, p.currency)
                  : money(p.priceMonthlyCents, p.currency)
              }}
              <small
                >/ {{ t(interval() === 'year' ? 'shop.pro.perYear' : 'shop.pro.perMonth') }}</small
              >
            </p>
          }
          <ul>
            @for (k of proList; track k) {
              <li><mat-icon>check</mat-icon>{{ t('shop.pro.features.' + k) }}</li>
            }
          </ul>
          @if (isPro()) {
            <p class="notice info">{{ t('shop.pro.already') }}</p>
            <a mat-stroked-button routerLink="/settings/subscription">{{ t('shop.pro.manage') }}</a>
          } @else if (auth.isAuthenticated()) {
            <mat-button-toggle-group
              [value]="interval()"
              (change)="interval.set($event.value)"
              hideSingleSelectionIndicator
            >
              <mat-button-toggle value="month">{{ t('shop.pro.monthly') }}</mat-button-toggle>
              <mat-button-toggle value="year">{{ t('shop.pro.yearly') }}</mat-button-toggle>
            </mat-button-toggle-group>
            <button mat-flat-button (click)="subscribe()" [disabled]="busy()">
              <mat-icon>workspace_premium</mat-icon>{{ t('shop.pro.subscribe') }}
            </button>
            <p class="muted small">{{ t('shop.pro.includesPremium') }}</p>
          } @else {
            <a mat-flat-button routerLink="/login">{{ t('nav.login') }}</a>
          }
        </section>
      </div>
    </ng-container>
  `,
  styles: `
    .lead,
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .compare {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(260px, 1fr));
      gap: 16px;
      max-width: 860px;
    }
    .plan {
      display: flex;
      flex-direction: column;
      gap: 12px;
      padding: 20px;
      border-radius: var(--hc-radius);
      border: 1px solid var(--mat-sys-outline-variant);
      &.pro {
        border: 2px solid var(--mat-sys-primary);
        background: var(--mat-sys-surface-container-low);
      }
      h2 {
        margin: 0;
        font: var(--mat-sys-title-large);
      }
      ul {
        list-style: none;
        padding: 0;
        margin: 0;
        display: flex;
        flex-direction: column;
        gap: 6px;
      }
      li {
        display: flex;
        gap: 8px;
        align-items: center;
        mat-icon {
          color: var(--mat-sys-primary);
        }
      }
    }
    .price {
      font: var(--mat-sys-headline-small);
      margin: 0;
      small {
        font: var(--mat-sys-body-medium);
        color: var(--mat-sys-on-surface-variant);
      }
    }
  `,
})
export class ShopPro {
  /** ?checkout=cancelled al volver de Stripe sin pagar. */
  readonly checkout = input<string>();
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly lang = inject(LanguageService);
  protected readonly auth = inject(AuthService);
  protected readonly plan = signal<PublicPlanView | null>(null);
  protected readonly interval = signal<'month' | 'year'>('month');
  protected readonly busy = signal(false);
  protected readonly freeList = ['page', 'team', 'products20', 'offers'];
  protected readonly proList = ['unlimited', 'csv', 'events', 'featured', 'stats', 'premium'];

  constructor() {
    this.api
      .invoke(listPublicPlans)
      .then((plans) => this.plan.set(plans.find((p) => p.code === 'SHOP_PRO') ?? null))
      .catch(() => this.plan.set(null));
  }

  protected isPro(): boolean {
    // Por ventajas, nunca por el nombre del plan (ADR-006)
    return this.auth.hasFeature('shop.featured');
  }

  protected money(cents: number | undefined | null, currency: string | undefined | null): string {
    return cents == null ? '—' : formatPrice(cents, currency ?? 'EUR', this.lang.current());
  }

  protected subscribe(): void {
    this.busy.set(true);
    this.api
      .invoke(startCheckout, { body: { interval: this.interval(), plan: 'SHOP_PRO' } })
      .then((r) => (window.location.href = r.url))
      .catch((e) => {
        this.busy.set(false);
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
      });
  }
}

/** Productos de tiendas en el mercado (con los filtros de hobby y texto del mercado). */
@Component({
  selector: 'hc-shop-market',
  imports: [RouterLink, MatIconModule, TranslocoDirective],
  template: `
    @if (offers().length) {
      <section class="market" *transloco="let t" aria-labelledby="shop-market-title">
        <h2 id="shop-market-title"><mat-icon>storefront</mat-icon>{{ t('shop.market.title') }}</h2>
        <div class="row">
          @for (o of offers(); track o.productId) {
            <a
              class="card"
              [routerLink]="
                o.item.hobby && o.item.id
                  ? ['/h', o.item.hobby, 'items', o.item.id]
                  : ['/s', o.shopSlug]
              "
              [queryParams]="o.item.id ? null : { product: o.productId }"
            >
              <span class="cover">
                @if (o.item.coverUrl) {
                  <img [src]="o.item.coverUrl" alt="" loading="lazy" />
                } @else {
                  <mat-icon>category</mat-icon>
                }
              </span>
              <strong class="title">{{ o.item.title }}</strong>
              <span class="price card-price">{{ price(o) }}</span>
              <span class="shop">
                {{ o.shopName }}
                @if (o.verified) {
                  <mat-icon class="verified">verified</mat-icon>
                }
              </span>
            </a>
          }
        </div>
      </section>
    }
  `,
  styles: `
    .market {
      margin: 8px 0 24px;
    }
    h2 {
      display: flex;
      align-items: center;
      gap: 8px;
      font: var(--mat-sys-title-medium);
      margin: 0 0 8px;
    }
    .row {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(140px, 45%), 1fr));
      gap: 12px;
      max-height: 560px;
      overflow: hidden auto;
      padding-bottom: 4px;
    }
    .card {
      display: flex;
      flex-direction: column;
      gap: 2px;
      color: inherit;
      text-decoration: none;
    }
    .cover {
      aspect-ratio: 3 / 4;
      border-radius: var(--hc-radius);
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
    .title {
      font: var(--mat-sys-title-small);
      display: -webkit-box;
      -webkit-line-clamp: 2;
      -webkit-box-orient: vertical;
      overflow: hidden;
    }
    .price {
      font: var(--mat-sys-label-large);
    }
    .shop {
      display: inline-flex;
      align-items: center;
      gap: 2px;
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .verified {
      font-size: 14px;
      width: 14px;
      height: 14px;
      color: var(--mat-sys-primary);
      font-variation-settings: 'FILL' 1;
    }
  `,
})
export class ShopMarket {
  readonly hobby = input<string | undefined>();
  /** Sección del hobby (ADR-124). */
  readonly section = input<string | undefined>();
  readonly q = input<string | undefined>();
  private readonly api = inject(Api);
  private readonly lang = inject(LanguageService);
  protected readonly offers = signal<MarketShopOfferView[]>([]);
  private timer: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    effect(() => {
      const hobby = this.hobby() || undefined;
      const section = (hobby && this.section()) || undefined;
      const q = this.q()?.trim() || undefined;
      untracked(() => {
        clearTimeout(this.timer);
        this.timer = setTimeout(
          () =>
            this.api
              .invoke(listShopOffers, { hobby, section, q, size: 12 })
              .then((p) => this.offers.set(p.content))
              .catch(() => this.offers.set([])),
          250,
        );
      });
    });
  }

  protected price(o: MarketShopOfferView): string {
    return formatPrice(o.priceCents, o.currency, this.lang.current());
  }
}
