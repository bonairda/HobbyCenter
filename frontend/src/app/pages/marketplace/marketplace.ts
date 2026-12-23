import { keepOnBack } from '../../core/navigation/back.service';
import { EmptyState } from '../../shared/states';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';
import { hobbyFilter } from '../../shared/hobby-filter';
import { Api } from '../../api/api';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { MyItems } from '../../core/collection/my-items.service';
import { searchListingFacets } from '../../api/fn/marketplace-controller/search-listing-facets';
import { searchListings } from '../../api/fn/marketplace-controller/search-listings';
import { MarketFacetsView } from '../../api/models/market-facets-view';
import { PageResponseListingSummaryView } from '../../api/models/page-response-listing-summary-view';
import { AuthService } from '../../core/auth/auth.service';
import { LanguageService } from '../../core/i18n/language.service';
import { money, rating } from './market-utils';
import { MarketMenu, MarketPlace } from './market-menu';
import { SellPick } from './sell-pick';
import { ShopMarket } from '../shop/shop-extras';

const PAGE = 24;

/** Euros (o la unidad de la moneda) escritos por el usuario → céntimos; vacío o inválido → sin filtro. */
function cents(value: number | null): number | undefined {
  return value === null || !Number.isFinite(Number(value)) || Number(value) < 0
    ? undefined
    : Math.round(Number(value) * 100);
}

/**
 * Mercado (/marketplace y /h/:hobby/marketplace, ADR-053): anuncios activos con búsqueda,
 * venta o intercambio, orden y filtros de precio, condición, ubicación y entrega.
 * ?item= y ?seller= filtran por item o vendedor.
 */
@Component({
  selector: 'hc-marketplace',
  imports: [
    MarketMenu,
    SellPick,
    ShopMarket,
    EmptyState,
    MatChipsModule,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <header class="head">
        <div>
          <h1 class="page-title">{{ t('market.title') }}</h1>
          <p class="muted">{{ t('market.lead') }}</p>
        </div>
        @if (auth.isAuthenticated()) {
          <div class="actions">
            <a mat-flat-button routerLink="/marketplace/sell"
              ><mat-icon>add_business</mat-icon>{{ t('market.sellCta') }}</a
            >
            <a mat-stroked-button routerLink="/marketplace/me"
              ><mat-icon>sell</mat-icon>{{ t('market.mine') }}</a
            >
          </div>
        }
      </header>
      @if (seller()) {
        <p class="notice info">
          {{ t('market.bySeller', { username: seller() }) }} ·
          <a routerLink="/marketplace">{{ t('market.clearFilter') }}</a>
        </p>
      }
      @if (item()) {
        <p class="notice info">
          {{ t('market.byItem') }} · <a routerLink="/marketplace">{{ t('market.clearFilter') }}</a>
        </p>
      }
      @if (!place() && !item() && filter.hobby()) {
        <hc-market-menu
          [hobbies]="filter.hobbies()"
          [parts]="facets()?.parts ?? []"
          [hobby]="filter.hobby()"
          [section]="section()"
          [type]="contentType"
          (picked)="pick($event)"
        />
      }
      <form class="filters" (submit)="$event.preventDefault(); load(0)">
        <mat-form-field subscriptSizing="dynamic" class="hc-search grow">
          <mat-label>{{ t('market.search') }}</mat-label>
          <input matInput name="q" [(ngModel)]="q" />
          <mat-icon matSuffix>search</mat-icon>
        </mat-form-field>
        @if (type || (count('types', 'SALE') && count('types', 'TRADE'))) {
          <mat-button-toggle-group
            name="type"
            [(ngModel)]="type"
            (change)="load(0)"
            [attr.aria-label]="t('market.type')"
          >
            <mat-button-toggle value="">{{ t('market.all') }}</mat-button-toggle>
            @for (k of ['SALE', 'TRADE']; track k) {
              @if (count('types', k) > 0 || type === k) {
                <mat-button-toggle [value]="k"
                  >{{ t('market.types.' + k) }} ({{ count('types', k) }})</mat-button-toggle
                >
              }
            }
          </mat-button-toggle-group>
        }
        <mat-form-field subscriptSizing="dynamic" class="sort">
          <mat-label>{{ t('market.sort.label') }}</mat-label>
          <mat-select name="sort" [(ngModel)]="sort" (selectionChange)="load(0)">
            @for (s of sorts; track s) {
              <mat-option [value]="s">{{ t('market.sort.' + s) }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <button
          mat-button
          type="button"
          (click)="showFilters.set(!showFilters())"
          [attr.aria-expanded]="showFilters()"
        >
          <mat-icon>tune</mat-icon>{{ t('market.filters') }}
          @if (activeFilters()) {
            ({{ activeFilters() }})
          }
        </button>
        @if (showFilters()) {
          <div class="more">
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('market.minPrice') }}</mat-label>
              <input
                matInput
                type="number"
                min="0"
                step="any"
                name="minPrice"
                [(ngModel)]="minPrice"
              />
            </mat-form-field>
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('market.maxPrice') }}</mat-label>
              <input
                matInput
                type="number"
                min="0"
                step="any"
                name="maxPrice"
                [(ngModel)]="maxPrice"
              />
            </mat-form-field>
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('market.condition') }}</mat-label>
              <mat-select name="condition" [(ngModel)]="condition">
                <mat-option value="">{{ t('market.any') }}</mat-option>
                @for (c of conditions; track c) {
                  @if (count('conditions', c) > 0 || condition === c) {
                    <mat-option [value]="c"
                      >{{ t('market.conditions.' + c) }} ({{ count('conditions', c) }})</mat-option
                    >
                  }
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('market.shipping') }}</mat-label>
              <mat-select name="shipping" [(ngModel)]="shipping">
                <mat-option value="">{{ t('market.any') }}</mat-option>
                @for (s of ['SHIPPING', 'IN_PERSON']; track s) {
                  @if (count('shipping', s) > 0 || shipping === s) {
                    <mat-option [value]="s"
                      >{{ t('market.shippingOptions.' + s) }} ({{
                        count('shipping', s)
                      }})</mat-option
                    >
                  }
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('market.location') }}</mat-label>
              <input matInput name="location" maxlength="100" [(ngModel)]="location" />
            </mat-form-field>
            <div class="more-actions">
              <button mat-flat-button type="submit">{{ t('market.apply') }}</button>
              <button mat-button type="button" (click)="clearFilters()">
                {{ t('market.clearFilters') }}
              </button>
            </div>
          </div>
        }
      </form>

      <!-- Filtros orgánicos: solo las categorías (y hobbies) con anuncios, con su número -->
      @if (facets(); as fc) {
        <!-- Fuera de un hobby, el tipo ya se elige en el submenú, salvo donde ese es el del juego -->
        @if ((place() || section()) && (typeKeys().length > 1 || contentType)) {
          <mat-chip-listbox
            class="cats"
            [value]="contentType"
            (change)="contentType = $event.value ?? ''; load(0)"
            [attr.aria-label]="t('market.byCategory')"
          >
            @for (c of typeKeys(); track c) {
              <mat-chip-option [value]="c"
                >{{ fc.contentTypeNames[c] || c }} · {{ fc.contentTypes[c] }}</mat-chip-option
              >
            }
          </mat-chip-listbox>
        }
      }

      @if (!seller() && !item() && type !== 'TRADE') {
        <hc-shop-market [hobby]="here()" [section]="section()" [q]="appliedQ()" />
      }
      @if (data(); as d) {
        <div class="grid">
          @for (l of d.content; track l.id) {
            <a class="card" [routerLink]="['/marketplace', l.id]">
              @if (mine.collection().has(l.item.id)) {
                <span class="hc-mark owned" [attr.aria-label]="t('items.inCollection')"
                  ><mat-icon>check</mat-icon></span
                >
              } @else if (mine.wishlist().has(l.item.id)) {
                <span class="hc-mark wished" [attr.aria-label]="t('items.inWishlist')"
                  ><mat-icon>favorite</mat-icon></span
                >
              }
              @if (l.photoUrl) {
                <img [src]="l.photoUrl" alt="" loading="lazy" />
              } @else {
                <span class="nophoto"><mat-icon>image</mat-icon></span>
              }
              <div class="body">
                <strong class="title">{{ l.item.title }}</strong>
                @if (l.item.detail && !l.editionLabel) {
                  <span class="muted small">{{ l.item.detail }}</span>
                }
                <span class="price card-price">
                  @if (l.priceCents !== null && l.priceCents !== undefined) {
                    {{ price(l.priceCents, l.currency) }}
                  }
                  @if (l.type !== 'SALE') {
                    <span class="chip"
                      ><mat-icon inline>swap_horiz</mat-icon>{{ t('market.types.TRADE') }}</span
                    >
                  }
                </span>
                <span class="muted small">
                  @if (l.editionLabel) {
                    {{ l.editionLabel }} ·
                  }
                  @if (l.condition) {
                    {{ t('market.conditions.' + l.condition) }} ·
                  }
                  @if (l.quantity > 1) {
                    {{ t('market.unitsN', { count: l.quantity }) }} ·
                  }
                  {{ l.location || t('market.noLocation') }}
                </span>
                <span class="muted small"
                  >&#64;{{ l.seller.username }}
                  {{ stars(l.seller.rating, l.seller.ratingCount) }}</span
                >
              </div>
            </a>
          } @empty {
            <hc-empty-state
              icon="storefront"
              [title]="t('market.emptyTitle')"
              [text]="t(filtered() ? 'market.empty' : 'market.emptyFirst')"
            >
              @if (auth.isAuthenticated()) {
                <a mat-flat-button routerLink="/marketplace/sell">{{
                  t('market.sellSomething')
                }}</a>
              }
            </hc-empty-state>
          }
        </div>
        <!-- Sin anuncios y sin filtros: lo que se podría poner a la venta (ADR-257) -->
        @if (
          !d.content.length &&
          !filtered() &&
          !seller() &&
          !item() &&
          here() &&
          auth.isAuthenticated()
        ) {
          <hc-sell-pick [limit]="6" [hobby]="here()" />
        }
        @if (d.totalPages > 1) {
          <div class="pager">
            <button mat-button [disabled]="d.page === 0" (click)="load(d.page - 1)">
              {{ t('community.previous') }}
            </button>
            <span>{{ d.page + 1 }} / {{ d.totalPages }}</span>
            <button mat-button [disabled]="d.page + 1 >= d.totalPages" (click)="load(d.page + 1)">
              {{ t('community.next') }}
            </button>
          </div>
        }
      }
      <p class="muted small disclaimer">
        <mat-icon inline>info</mat-icon> {{ t('market.disclaimer') }}
      </p>
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      gap: 12px;
      flex-wrap: wrap;
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: 10px;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .cats {
      display: block;
      margin: 0 0 12px;
    }
    .filters {
      display: flex;
      flex-wrap: wrap;
      gap: 12px;
      align-items: center;
      margin: 12px 0 16px;
    }
    .grow {
      flex: 1 1 240px;
    }
    .sort {
      width: 190px;
    }
    .more {
      flex-basis: 100%;
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(var(--hc-card-min, 170px), 1fr));
      gap: 12px;
      align-items: center;
      padding: 12px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
    }
    @media (max-width: 599.98px) {
      .more {
        grid-template-columns: repeat(2, minmax(0, 1fr));
        gap: 10px;
      }
      .grid {
        grid-template-columns: repeat(2, minmax(0, 1fr));
        gap: 12px;
      }
    }
    .more-actions {
      grid-column: 1 / -1;
      display: flex;
      gap: 8px;
      flex-wrap: wrap;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
      gap: 16px;
    }
    .card {
      position: relative;
      display: flex;
      flex-direction: column;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      overflow: hidden;
      color: inherit;
      text-decoration: none;
      img,
      .nophoto {
        width: 100%;
        aspect-ratio: 4 / 3;
        object-fit: contain;
        background: var(--mat-sys-surface-container);
        display: grid;
        place-items: center;
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .body {
      display: flex;
      flex-direction: column;
      gap: 2px;
      padding: 10px 12px 12px;
    }
    .title {
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .price {
      font: var(--mat-sys-title-medium);
      display: flex;
      gap: 8px;
      align-items: center;
      flex-wrap: wrap;
    }
    .chip {
      font: var(--mat-sys-label-small);
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
    .pager {
      display: flex;
      align-items: center;
      gap: 12px;
      margin: 16px 0;
    }
    .disclaimer {
      margin-top: 24px;
    }
  `,
})
export class Marketplace {
  private readonly api = inject(Api);
  protected readonly mine = inject(MyItems);
  protected readonly auth = inject(AuthService);
  private readonly language = inject(LanguageService);
  private readonly sections = inject(HobbySections);
  /** El hobby en el que se está; el elegido fuera (`?hobby=`) lo lleva el filtro, que sigue a la vista. */
  protected readonly place = toSignal(
    inject(ActivatedRoute).paramMap.pipe(map((p) => p.get('hobby') ?? undefined)),
  );
  /** Sección elegida del hobby (p. ej. un juego de cartas, ADR-124). */
  protected readonly section = computed(() => {
    const place = this.place();
    if (place) return this.sections.current(place)?.code;
    return this.item() ? undefined : this.filter.section();
  });
  readonly item = input<string>();
  readonly seller = input<string>();
  protected readonly data = signal<PageResponseListingSummaryView | null>(null);
  protected readonly showFilters = signal(false);
  protected readonly activeFilters = signal(0);
  protected readonly sorts = ['RECENT', 'PRICE_ASC', 'PRICE_DESC'];
  protected readonly conditions = ['MINT', 'NEAR_MINT', 'GOOD', 'PLAYED', 'POOR'];
  protected q = '';
  /** Texto buscado al cargar (para las tiendas, sin buscar a cada tecla). */
  protected readonly appliedQ = signal<string | undefined>(undefined);
  protected type = '';
  protected sort = 'RECENT';
  protected minPrice: number | null = null;
  protected maxPrice: number | null = null;
  protected condition = '';
  protected shipping = '';
  /** Categoría (tipo de contenido) elegida en los chips. */
  protected contentType = '';
  protected readonly facets = signal<MarketFacetsView | null>(null);
  protected readonly typeKeys = computed(() => Object.keys(this.facets()?.contentTypes ?? {}));
  private readonly facetsFailed = signal(false);
  /** Fuera de un hobby se elige cuál mirar (ADR-192); los anuncios de un item ya son de uno. */
  protected readonly filter = hobbyFilter({
    remember: 'mine',
    counts: computed(() => {
      const hobbies = this.facets()?.hobbies;
      if (!hobbies) return this.facetsFailed() ? [] : null;
      // Los que van por secciones, contados por sección
      const parts = (this.facets()?.parts ?? []).filter((p) => p.section);
      return [
        ...parts.map((p) => ({ hobby: p.hobby, section: p.code, count: p.count })),
        ...Object.entries(hobbies)
          .filter(([hobby]) => !this.sections.of(hobby).length)
          .map(([hobby, count]) => ({ hobby, count })),
      ];
    }),
    all: true,
    sections: true,
  });
  protected readonly here = computed(
    () =>
      this.place() ||
      (this.item() || !this.filter.ready() ? undefined : this.filter.hobby()) ||
      undefined,
  );
  /** Tipo elegido a la vez que otro hobby: se pone al llegar a él. */
  private nextType = '';
  protected location = '';

  constructor() {
    let page = 0;
    keepOnBack(
      'market',
      () => ({
        q: this.q,
        type: this.type,
        sort: this.sort,
        minPrice: this.minPrice,
        maxPrice: this.maxPrice,
        condition: this.condition,
        shipping: this.shipping,
        contentType: this.contentType,
        location: this.location,
        page: this.data()?.page ?? 0,
      }),
      ({ page: last, ...filters }) => {
        page = last;
        Object.assign(this, filters);
      },
    );
    let before: string | undefined;
    effect(() => {
      const here = this.here();
      this.item();
      this.seller();
      this.section();
      untracked(() => {
        // Aún no se sabe qué hobby: primero, en cuáles hay anuncios
        if (!here && !this.item()) return this.loadFacets();
        if (before && before !== here) this.contentType = this.nextType;
        this.nextType = '';
        before = here;
        this.load(page);
        page = 0;
      });
    });
  }

  /** Lo elegido en el menú: el hobby y la sección van en la dirección; el tipo, con los filtros. */
  protected pick(to: MarketPlace): void {
    if (to.hobby === this.filter.hobby()) {
      if (to.section) this.filter.pickSection(to.section);
      else if (this.contentType !== (to.type ?? '')) {
        this.contentType = to.type ?? '';
        this.load(0);
      }
      return;
    }
    this.nextType = to.type ?? '';
    this.filter.pick(to.hobby, to.section);
  }

  protected load(page: number): void {
    this.activeFilters.set(
      [this.minPrice, this.maxPrice, this.condition, this.shipping, this.location.trim()].filter(
        (v) => v !== null && v !== '',
      ).length,
    );
    this.appliedQ.set(this.q.trim() || undefined);
    this.loadFacets();
    this.api
      .invoke(searchListings, {
        contentType: this.contentType || undefined,
        section: this.section(),
        hobby: this.here(),
        item: this.item() || undefined,
        seller: this.seller() || undefined,
        type: this.type || undefined,
        q: this.q.trim() || undefined,
        sort: this.sort === 'RECENT' ? undefined : this.sort,
        minPrice: cents(this.minPrice),
        maxPrice: cents(this.maxPrice),
        condition: this.condition || undefined,
        shipping: this.shipping || undefined,
        location: this.location.trim() || undefined,
        page,
        size: PAGE,
      })
      .then((d) => this.data.set(d))
      .catch(() =>
        this.data.set({ content: [], page: 0, size: PAGE, totalElements: 0, totalPages: 0 }),
      );
  }

  private loadFacets(): void {
    const filters = {
      hobby: this.here(),
      seller: this.seller() || undefined,
      type: this.type || undefined,
      q: this.q.trim() || undefined,
      minPrice: cents(this.minPrice),
      maxPrice: cents(this.maxPrice),
      condition: this.condition || undefined,
      shipping: this.shipping || undefined,
      location: this.location.trim() || undefined,
      contentType: this.contentType || undefined,
      section: this.section(),
    };
    this.api
      .invoke(searchListingFacets, filters)
      .then((f) => this.facets.set(f))
      .catch(() => {
        this.facets.set(null);
        this.facetsFailed.set(true);
      });
  }

  /** Se busca o se filtra algo: vacío no quiere decir que no haya anuncios. */
  protected filtered(): boolean {
    return !!(this.appliedQ() || this.type || this.contentType || this.activeFilters());
  }

  /** Anuncios con esa opción según la búsqueda actual. */
  protected count(dim: 'types' | 'conditions' | 'shipping', key: string): number {
    return this.facets()?.[dim]?.[key] ?? 0;
  }

  protected clearFilters(): void {
    this.contentType = '';
    this.minPrice = null;
    this.maxPrice = null;
    this.condition = '';
    this.shipping = '';
    this.location = '';
    this.load(0);
  }

  protected price(cents: number, currency: string): string {
    return money(cents, currency, this.language.current());
  }

  protected stars(value: number | null | undefined, count: number): string {
    return rating(value, count, this.language.current());
  }
}
