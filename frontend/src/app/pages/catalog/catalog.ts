import { MatMenuModule } from '@angular/material/menu';
import { MatBadgeModule } from '@angular/material/badge';
import { autocompleteItems } from '../../api/fn/items-controller/autocomplete-items';
import { ItemSuggestionView } from '../../api/models/item-suggestion-view';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { skip } from 'rxjs';
import { keepList, keepSignals, pagesUpTo } from '../../core/navigation/back.service';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { EmptyState, SkeletonGrid, ViewToggle } from '../../shared/states';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatChipListboxChange, MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { countItemsByType } from '../../api/fn/items-controller/count-items-by-type';
import { getActiveHobby } from '../../api/fn/public-config-controller/get-active-hobby';
import { getPublishedSchema } from '../../api/fn/public-config-controller/get-published-schema';
import { listHobbyCategories } from '../../api/fn/public-config-controller/list-hobby-categories';
import { searchItemFacets } from '../../api/fn/items-controller/search-item-facets';
import { searchItems } from '../../api/fn/items-controller/search-items';
import { AttributeView } from '../../api/models/attribute-view';
import { CategoryView } from '../../api/models/category-view';
import { HobbyDetailView } from '../../api/models/hobby-detail-view';
import { ItemCardView } from '../../api/models/item-card-view';
import { AuthService } from '../../core/auth/auth.service';
import { LanguageService } from '../../core/i18n/language.service';
import { ExternalImport } from '../../shared/external-import';
import {
  Bounds,
  Facets,
  FilterValue,
  Filters,
  ItemFilters,
  isFilterable,
  usableFilters,
} from '../../shared/item-filters';
import { ItemCard } from '../../shared/item-card';
import { ReleaseWhen, validWhen, whenRange } from '../../shared/release-when';
import { Loading } from '../../shared/loading';

const PAGE_SIZE = 24;

/**
 * Catálogo de un hobby (/h/:hobby/catalog[/:type]). Los filtros laterales se generan
 * de los atributos `filterable` del schema publicado del tipo elegido, con el número de
 * items de cada opción (facetas). Búsqueda, categoría, orden y filtros van en la URL
 * (`?q=&category=&sort=&when=&attr=clave:v1|v2`), así que se pueden compartir y volver atrás.
 */
@Component({
  selector: 'hc-catalog',
  imports: [
    Loading,
    MatMenuModule,
    MatBadgeModule,
    EmptyState,
    SkeletonGrid,
    ViewToggle,
    RouterLink,
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatProgressBarModule,
    TranslocoDirective,
    ItemCard,
    ExternalImport,
    ItemFilters,
    ReleaseWhen,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (notFound()) {
        <h1>{{ t('notFound.title') }}</h1>
      } @else if (hobbyDetail(); as d) {
        <header class="head">
          <h1 class="page-title">
            {{ t('catalog.title', { hobby: section()?.label ?? d.hobby.name }) }}
          </h1>
          @if (navigation.hobbyHas(hobby(), '/scan')) {
            <!-- En el móvil, en el botón grande de abajo -->
            <a mat-stroked-button class="scan" [routerLink]="['/h', hobby(), 'scan']">
              <mat-icon>qr_code_scanner</mat-icon>{{ t('scan.title') }}
            </a>
          }
          @if (auth.hasFeature('content.propose')) {
            <button
              mat-icon-button
              type="button"
              [matMenuTriggerFor]="options"
              [attr.aria-label]="t('catalog.options')"
            >
              <mat-icon>more_vert</mat-icon>
            </button>
            <mat-menu #options="matMenu">
              <a
                mat-menu-item
                [routerLink]="['/h', hobby(), 'items', 'new']"
                [queryParams]="{ type: section() ? searchType() : type() }"
              >
                <mat-icon>post_add</mat-icon>{{ t('catalog.propose') }}
              </a>
            </mat-menu>
          }
        </header>

        <!-- Con sección, el tipo ya está elegido (ADR-195), salvo que tenga más: cartas y precintado (ADR-332) -->
        @if (sectionTypes(d.contentTypes); as types) {
          <mat-chip-listbox
            class="types"
            [attr.aria-label]="t('catalog.typeFilter')"
            [value]="searchType()"
            (change)="pickSectionType($event)"
            hideSingleSelectionIndicator
          >
            @for (ct of types; track ct.code) {
              <mat-chip-option [value]="ct.code">{{ ct.name }}</mat-chip-option>
            }
          </mat-chip-listbox>
        }
        @if (!section() && withItems(d.contentTypes).length > 1) {
          <mat-chip-listbox
            class="types"
            [attr.aria-label]="t('catalog.typeFilter')"
            [value]="type() ?? ''"
            (change)="selectType($event.value)"
            hideSingleSelectionIndicator
          >
            <mat-chip-option value="">{{ t('catalog.allTypes') }}</mat-chip-option>
            @for (ct of withItems(d.contentTypes); track ct.code) {
              <mat-chip-option [value]="ct.code">{{ ct.name }}</mat-chip-option>
            }
          </mat-chip-listbox>
        }

        <div class="bar">
          <mat-form-field class="search" subscriptSizing="dynamic">
            <mat-label>{{ t('catalog.search') }}</mat-label>
            <mat-icon matPrefix>search</mat-icon>
            <input matInput [value]="q()" (input)="setQuery($any($event.target).value)" />
          </mat-form-field>
          <!-- En el móvil los filtros se despliegan, con su botón junto al buscador como en la colección -->
          @if (filterable().length || categories().length) {
            <button
              mat-icon-button
              type="button"
              class="filters-toggle"
              [attr.aria-expanded]="filtersOpen()"
              [attr.aria-label]="
                t('catalog.filters') + (activeFilters() ? ' (' + activeFilters() + ')' : '')
              "
              (click)="filtersOpen.set(!filtersOpen())"
            >
              <mat-icon
                aria-hidden="true"
                [matBadge]="activeFilters()"
                [matBadgeHidden]="!activeFilters()"
                matBadgeSize="small"
                >tune</mat-icon
              >
            </button>
          }
          <mat-form-field class="sort" subscriptSizing="dynamic">
            <mat-label>{{ t('catalog.sort') }}</mat-label>
            <mat-select [value]="sort()" (selectionChange)="sort.set($event.value); reload()">
              <mat-option value="">{{
                t(q() ? 'catalog.sortRelevance' : 'catalog.sortPopular')
              }}</mat-option>
              <mat-option value="title">{{ t('catalog.sortTitle') }}</mat-option>
              <mat-option value="releaseDate,desc">{{ t('catalog.sortNewest') }}</mat-option>
              @if (hasPrices()) {
                <mat-option value="price,desc">{{ t('catalog.sortPrice') }}</mat-option>
                <mat-option value="price,asc">{{ t('catalog.sortPriceAsc') }}</mat-option>
              }
              <mat-option value="createdAt,desc">{{ t('catalog.sortAdded') }}</mat-option>
              @if (d.hobby.modules.includes('REVIEWS')) {
                <mat-option value="rating,desc">{{ t('catalog.sortRating') }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          @if (dated()) {
            <hc-release-when [when]="when()" (changed)="when.set($event); reload()" />
          }
        </div>

        <div class="layout">
          <aside class="filters" [class.open]="filtersOpen()">
            @if (categories().length) {
              <mat-form-field class="full">
                <mat-label>{{ t('catalog.category') }}</mat-label>
                <mat-select
                  [value]="category()"
                  (selectionChange)="category.set($event.value); reload()"
                >
                  <mat-option [value]="null">{{ t('catalog.any') }}</mat-option>
                  @for (c of categories(); track c.id) {
                    <mat-option [value]="c.slug"
                      >{{ c.parentId ? '— ' : '' }}{{ c.name }}</mat-option
                    >
                  }
                </mat-select>
              </mat-form-field>
            }

            <!-- En «Todos», los del tipo que más hay: al usar uno se pasa a él (ADR-231) -->
            @if (borrowedType(); as other) {
              <p class="hint">{{ t('catalog.filtersOf', { type: other }) }}</p>
            }
            <hc-item-filters
              [attributes]="filterable()"
              [filters]="filters()"
              [facets]="facets()"
              [bounds]="bounds()"
              [(all)]="allFilters"
              (changed)="setFilter($event.key, $event.value, $event.typing)"
            />
            @if (hasFilters()) {
              <button mat-button (click)="clearFilters()">
                <mat-icon>filter_alt_off</mat-icon>{{ t('catalog.clear') }}
              </button>
            }
          </aside>

          <section class="results">
            <div class="results-bar">
              <span class="count">{{ t('catalog.count', { count: total() }) }}</span>
              <hc-view-toggle storageKey="catalog" [(mode)]="view" />
            </div>
            @if (loading() && items().length === 0) {
              <hc-skeleton-grid [count]="8" [layout]="view()" />
            } @else if (!loading() && items().length === 0) {
              <hc-empty-state
                icon="search_off"
                [title]="t('catalog.emptyTitle')"
                [text]="t('catalog.empty')"
              />
              @if (suggestions().length) {
                <div class="suggestions">
                  <h2>{{ t('catalog.didYouMean') }}</h2>
                  @for (s of suggestions(); track s.id) {
                    <a mat-stroked-button [routerLink]="['/h', s.hobby, 'items', s.id]"
                      >{{ s.title }}{{ s.detail ? ' · ' + s.detail : '' }}</a
                    >
                  }
                </div>
              }
            }
            <div class="grid" [class.list]="view() === 'list'">
              @for (item of items(); track item.id) {
                <hc-item-card [item]="item" [layout]="view()" />
              }
            </div>
            @if (items().length < total()) {
              <div class="more">
                <button mat-stroked-button (click)="loadMore()" [disabled]="loading()">
                  {{ t('catalog.more') }}
                </button>
              </div>
            }
            @if (auth.hasFeature('content.propose') || auth.hasPermission('integration.manage')) {
              <hc-external-import [hobby]="hobby()" [initialQuery]="q()" />
            }
          </section>
        </div>
      } @else {
        <hc-loading />
      }
    </ng-container>
  `,
  styles: `
    /* Título a la izquierda y sus acciones juntas a la derecha */
    .head {
      display: flex;
      align-items: center;
      gap: 8px 12px;
      flex-wrap: wrap;
      margin-bottom: 16px;
      .page-title {
        margin: 0 auto 0 0;
      }
    }
    .types {
      margin: -8px 0 16px;
    }
    @media (max-width: 599.98px) {
      .head {
        margin-bottom: 8px;
        flex-wrap: nowrap;
      }
      .scan {
        display: none;
      }
      .types {
        margin: 0 0 12px;
      }
      .bar {
        gap: 10px;
        margin-bottom: 12px;
      }
    }
    .layout {
      display: grid;
      grid-template-columns: 260px minmax(0, 1fr);
      gap: 24px;
      align-items: start;
    }
    @media (max-width: 767.98px) {
      .layout {
        grid-template-columns: minmax(0, 1fr);
      }
    }
    /* Sin filtros para este hobby: sin columna vacía a la izquierda */
    .filters:not(:has(*)) {
      display: none;
    }
    .layout:not(:has(.filters *)) {
      grid-template-columns: minmax(0, 1fr);
    }
    .full {
      width: 100%;
    }
    .hint {
      margin: 0 0 12px;
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .filters-toggle {
      display: none;
    }
    @media (max-width: 767.98px) {
      .bar .filters-toggle {
        display: inline-flex;
      }
      .filters:not(.open) {
        display: none;
      }
      /* Desplegados, en un panel propio: antes se mezclaban con las tarjetas (ADR-170) */
      .filters.open {
        padding: 16px 16px 8px;
        border-radius: var(--hc-radius);
        background: var(--mat-sys-surface-container-low);
        border: 1px solid var(--mat-sys-outline-variant);
      }
    }
    .bar {
      display: flex;
      align-items: center;
      margin-bottom: 16px;
      gap: 12px;
      flex-wrap: wrap;
      .search {
        flex: 1 1 280px;
      }
    }
    .count {
      color: var(--mat-sys-on-surface-variant);
    }
    .sort {
      width: 200px;
    }
    @media (max-width: 599px) {
      .bar .sort {
        flex: 1 1 160px;
        width: auto;
      }
      /* Dos tarjetas por fila en el móvil: una sola ocupaba toda la pantalla */
      .grid:not(.list) {
        grid-template-columns: repeat(2, minmax(0, 1fr));
        gap: 12px;
      }
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(var(--hc-card-min, 180px), 1fr));
      gap: 16px;
      &.list {
        grid-template-columns: 1fr;
        gap: 8px;
      }
    }
    .results-bar {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 12px;
      margin-bottom: 12px;
      .count {
        color: var(--mat-sys-on-surface-variant);
        font: var(--mat-sys-label-large);
      }
    }
    .suggestions {
      display: flex;
      flex-wrap: wrap;
      justify-content: center;
      gap: 8px;
      margin-bottom: 24px;
      h2 {
        flex: 1 0 100%;
        text-align: center;
        font: var(--mat-sys-title-medium);
        margin: 0 0 4px;
      }
    }
    .more {
      display: flex;
      justify-content: center;
      margin: 24px 0;
    }
  `,
})
export class Catalog {
  protected readonly navigation = inject(NavigationService);
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly language = inject(LanguageService);
  protected readonly auth = inject(AuthService);
  private readonly sections = inject(HobbySections);

  readonly hobby = input.required<string>();
  /** Código del tipo de contenido (segmento opcional de la ruta). */
  readonly type = input<string | undefined>();

  protected readonly hobbyDetail = signal<HobbyDetailView | null>(null);
  protected readonly notFound = signal(false);
  protected readonly categories = signal<CategoryView[]>([]);
  protected readonly attributes = signal<AttributeView[]>([]);
  /** Sección elegida del hobby (p. ej. un juego de cartas, ADR-124): manda sobre su filtro. */
  protected readonly section = computed(() => this.sections.current(this.hobby()), {
    // El menú se refresca con objetos nuevos: si es la misma, la lista no empieza de cero
    equal: (a, b) => a?.code === b?.code,
  });
  /** Tipo con el que se busca: el de la ruta, el de la sección o el único con items (así salen ya sus filtros). */
  protected readonly searchType = computed(() => {
    const s = this.section();
    if (!s) return this.type() ?? this.onlyType();
    return s.otherTypes.find((t) => t === this.type()) ?? s.contentType;
  });
  private readonly onlyType = computed(() => {
    const used = Object.entries(this.typeCounts() ?? {}).filter(([, n]) => n > 0);
    return used.length === 1 ? used[0][0] : undefined;
  });
  protected readonly filterable = computed(() =>
    this.attributes().filter((a) => isFilterable(a) && a.key !== this.section()?.attribute),
  );

  /** Tipo del que salen los filtros: con varios y sin elegir, el que más items tiene. */
  private readonly filterType = computed(() => {
    const chosen = this.searchType();
    if (chosen) return chosen;
    const used = Object.entries(this.typeCounts() ?? {}).filter(([, n]) => n > 0);
    return used.sort((a, b) => b[1] - a[1])[0]?.[0];
  });
  /** Nombre del tipo al que se pasa al filtrar desde «Todos»; null si ya se está en él. */
  protected readonly borrowedType = computed(() =>
    this.searchType() || !this.usable().length
      ? null
      : (this.hobbyDetail()?.contentTypes.find((t) => t.code === this.filterType())?.name ?? null),
  );
  private readonly usable = computed(() =>
    usableFilters(this.filterable(), this.filters(), this.facets(), this.bounds()),
  );
  protected readonly allFilters = signal(false);

  protected readonly q = signal('');
  protected readonly category = signal<string | null>(null);
  protected readonly filters = signal<Filters>({});
  protected readonly sort = signal('');
  /** Cuándo salió: con «Más populares», lo más popular de ese año o mes (ADR-242). */
  protected readonly when = signal('');
  /** Se ofrece si aquí hay fechas o años (One Piece, por ejemplo, no tiene). */
  protected readonly dated = computed(
    () =>
      !!this.when() ||
      this.items().some((i) => !!i.releaseDate) ||
      this.attributes().some((a) => a.key === 'year'),
  );
  /** En el móvil, si se ven los filtros. */
  protected readonly filtersOpen = signal(false);
  protected readonly activeFilters = computed(
    () => this.attrParams().length + (this.category() ? 1 : 0),
  );
  protected readonly hasFilters = computed(
    () =>
      !!this.q() || !!this.category() || !!this.when() || Object.keys(this.attrParams()).length > 0,
  );

  protected readonly items = signal<ItemCardView[]>([]);
  /** Parecidos a lo escrito, cuando no sale nada (ADR-186). */
  protected readonly suggestions = signal<ItemSuggestionView[]>([]);
  /** Este tipo tiene precio de mercado: se puede ordenar por él. */
  protected readonly hasPrices = computed(() =>
    this.attributes().some((a) => a.key === 'marketPrice'),
  );
  protected readonly total = signal(0);
  protected readonly loading = signal(false);
  protected readonly view = signal<'grid' | 'list'>('grid');
  /** Recuento por atributo y valor para la búsqueda actual (solo con un tipo elegido). */
  protected readonly facets = signal<Facets>({});
  /** Entre qué valores están las cifras de la búsqueda actual. */
  protected readonly bounds = signal<Bounds>({});
  private readonly typeCounts = signal<Record<string, number> | null>(null);
  /** Ya se sabe qué tipos tienen items (o no se ha podido saber). */
  private readonly countsReady = signal(false);
  /**
   * Ya se puede buscar. Con el tipo sabido no se espera a los recuentos: si esto mirase solo si han
   * llegado, al llegar se buscaría todo otra vez (ADR-286).
   */
  private readonly ready = computed(() => !!this.searchType() || this.countsReady());
  private page = 0;
  /** Lo último que puso esta pantalla en la URL: si llega otra cosa, la ha pedido el buscador de arriba. */
  private syncedQuery = '';
  private debounce: ReturnType<typeof setTimeout> | undefined;
  private requestId = 0;

  /** «Cargar más» pulsados antes de irse: al volver se piden de nuevo (los filtros van en la URL). */
  private restorePage = 0;
  /** Se está poniendo al día una lista recuperada: si falla, se queda como estaba. */
  private restoring = false;

  constructor() {
    keepSignals('catalog', { open: this.filtersOpen, all: this.allFilters });
    let restored = keepList(
      'catalog',
      {
        items: this.items,
        total: this.total,
        attributes: this.attributes,
        facets: this.facets,
        bounds: this.bounds,
        typeCounts: this.typeCounts,
        hobby: this.hobbyDetail,
      },
      { read: () => this.page, restore: (p) => (this.page = this.restorePage = p) },
    );
    // El buscador de arriba, con el catálogo ya abierto, solo cambia `q` en la URL (ADR-183)
    this.route.queryParamMap.pipe(skip(1), takeUntilDestroyed()).subscribe((params) => {
      const q = params.get('q') ?? '';
      if (q === this.syncedQuery) return;
      this.syncedQuery = q;
      this.q.set(q);
      this.reload();
    });
    effect(() => {
      const slug = this.hobby();
      this.language.current();
      untracked(() => this.loadHobby(slug));
    });
    effect(() => {
      const slug = this.hobby();
      const type = this.searchType();
      const ready = this.ready();
      this.language.current();
      this.section();
      untracked(() => {
        // Sin saber aún si hay un solo tipo, buscar borraría de la URL los filtros de ese tipo
        if (!ready) {
          this.loading.set(true);
          return;
        }
        // El estado inicial sale de la URL (enlace compartido, volver atrás)
        const params = this.route.snapshot.queryParamMap;
        this.q.set(params.get('q') ?? '');
        this.syncedQuery = this.q();
        this.category.set(params.get('category'));
        this.sort.set(params.get('sort') ?? '');
        this.when.set(validWhen(params.get('when')));
        const attr = params.getAll('attr');
        this.filters.set(restored ? this.parseAttr(attr) : {});
        if (!restored) {
          this.attributes.set([]);
          this.facets.set({});
          this.bounds.set({});
        }
        this.restoring = restored;
        restored = false;
        const from = this.filterType();
        if (!from) {
          this.reload();
          return;
        }
        this.api
          .invoke(getPublishedSchema, { slug, code: from })
          .then((s) => {
            this.attributes.set(s.attributes);
            this.filters.set(type ? this.parseAttr(attr) : {});
          })
          .catch(() => this.attributes.set([]))
          .finally(() => this.reload());
      });
    });
  }

  /** Los tipos de la sección; null si solo tiene uno. */
  protected sectionTypes<T extends { code: string }>(types: T[]): T[] | null {
    const s = this.section();
    if (!s?.otherTypes.length) return null;
    return types.filter((t) => t.code === s.contentType || s.otherTypes.includes(t.code));
  }

  /** Tipos con items (los vacíos no se ofrecen, salvo el elegido); sin recuentos, todos. */
  protected withItems<T extends { code: string }>(types: T[]): T[] {
    const counts = this.typeCounts();
    if (!counts) return types;
    return types.filter((t) => (counts[t.code] ?? 0) > 0 || t.code === this.type());
  }

  private loadHobby(slug: string): void {
    if (this.hobbyDetail()?.hobby.slug !== slug) this.typeCounts.set(null);
    this.countsReady.set(this.typeCounts() !== null);
    this.notFound.set(false);
    this.api
      .invoke(countItemsByType, { hobby: slug })
      .then((c) => this.typeCounts.set(c))
      .catch(() => this.typeCounts.set(null))
      .finally(() => {
        if (this.hobby() === slug) this.countsReady.set(true);
      });
    this.api
      .invoke(getActiveHobby, { slug })
      .then((d) => this.hobbyDetail.set(d))
      .catch(() => this.notFound.set(true));
    this.api
      .invoke(listHobbyCategories, { slug })
      .then((c) => this.categories.set(c))
      .catch(() => this.categories.set([]));
  }

  protected selectType(code: string): void {
    this.router.navigate(
      code ? ['/h', this.hobby(), 'catalog', code] : ['/h', this.hobby(), 'catalog'],
    );
  }

  /** Aquí no hay «Todos»: volver a tocar el elegido lo deja como está. */
  protected pickSectionType(e: MatChipListboxChange): void {
    if (e.value) this.selectType(e.value === this.section()?.contentType ? '' : e.value);
    else e.source.value = this.searchType();
  }

  protected setQuery(value: string): void {
    this.q.set(value);
    this.reloadSoon();
  }

  protected setFilter(key: string, value: FilterValue, debounced = false): void {
    this.filters.update((f) => ({ ...f, [key]: value }));
    const type = this.filterType();
    if (!this.searchType() && type) {
      // Los filtros son de un tipo: se pasa a él con lo que se acaba de elegir
      this.router.navigate(['/h', this.hobby(), 'catalog', type], {
        queryParams: { ...this.urlParams(), attr: this.attrParams() },
      });
      return;
    }
    if (debounced) {
      this.reloadSoon();
    } else {
      this.reload();
    }
  }

  protected clearFilters(): void {
    this.q.set('');
    this.category.set(null);
    this.when.set('');
    this.filters.set({});
    this.reload();
  }

  /** Convierte los `attr` de la URL en filtros, según el tipo de cada atributo. */
  private parseAttr(raw: string[]): { [key: string]: FilterValue } {
    const out: { [key: string]: FilterValue } = {};
    for (const entry of raw) {
      const sep = entry.indexOf(':');
      if (sep <= 0) continue;
      const key = entry.slice(0, sep);
      const value = entry.slice(sep + 1);
      const attr = this.filterable().find((a) => a.key === key);
      if (!attr) continue;
      if (attr.type === 'ENUM' || attr.type === 'MULTI_ENUM' || attr.type === 'BOOLEAN') {
        out[key] = { values: value.split('|').filter((v) => v) };
      } else if (attr.type === 'STRING' || attr.type === 'TEXT') {
        out[key] = { text: value };
      } else if (value.includes('..')) {
        const [min, max] = value.split('..');
        const unscale = (v: string) =>
          v && attr.type === 'MONEY' ? String(Number(v) / 100) : v || undefined;
        out[key] = { min: unscale(min), max: unscale(max) };
      }
    }
    return out;
  }

  /** Parámetros `attr` (ver GET /items): `clave:v1|v2` o `clave:min..max`. */
  private attrParams(): string[] {
    const params: string[] = [];
    for (const attr of this.filterable()) {
      const f = this.filters()[attr.key];
      if (!f) continue;
      if (f.values?.length) {
        params.push(`${attr.key}:${f.values.join('|')}`);
      } else if (f.text?.trim()) {
        params.push(`${attr.key}:${f.text.trim()}`);
      } else if (f.min || f.max) {
        const scale = (v?: string) =>
          v && attr.type === 'MONEY' ? String(Math.round(Number(v) * 100)) : (v ?? '');
        params.push(`${attr.key}:${scale(f.min)}..${scale(f.max)}`);
      }
    }
    return params;
  }

  private reloadSoon(): void {
    clearTimeout(this.debounce);
    this.debounce = setTimeout(() => this.reload(), 300);
  }

  protected reload(): void {
    this.page = this.restorePage;
    this.restorePage = 0;
    this.syncUrl();
    this.fetch(false);
    this.fetchFacets();
  }

  /** Los filtros más el de la sección elegida (que no va en la URL: se ve en la barra del hobby). */
  private apiAttr(): string[] | undefined {
    const section = this.section();
    const attr = this.attrParams();
    if (section) attr.push(`${section.attribute}:${section.code}`);
    return attr.length ? attr : undefined;
  }

  /** Refleja búsqueda, categoría, orden y filtros en la URL sin añadir entradas al historial. */
  private syncUrl(): void {
    const attr = this.searchType() ? this.attrParams() : [];
    this.syncedQuery = this.q().trim();
    this.router.navigate([], {
      relativeTo: this.route,
      replaceUrl: true,
      queryParams: { ...this.urlParams(), attr: attr.length ? attr : null },
    });
  }

  private urlParams() {
    return {
      q: this.q().trim() || null,
      category: this.category() || null,
      sort: this.sort() || null,
      when: this.when() || null,
    };
  }

  private facetsTurn = 0;
  private fetchFacets(): void {
    const turn = ++this.facetsTurn;
    const type = this.filterType();
    if (!type || this.filterable().length === 0) {
      this.facets.set({});
      this.bounds.set({});
      return;
    }
    this.api
      .invoke(searchItemFacets, {
        hobby: this.hobby(),
        type,
        q: this.q().trim() || undefined,
        category: this.category() ?? undefined,
        attr: this.apiAttr(),
        ...whenRange(this.when()),
      })
      .then((list) => {
        const map: Record<string, Record<string, number>> = {};
        const bounds: Record<string, { min: number; max: number }> = {};
        for (const f of list) {
          if (typeof f.min === 'number' && typeof f.max === 'number') {
            bounds[f.key] = { min: f.min, max: f.max };
            continue;
          }
          map[f.key] = Object.fromEntries(f.values.map((v) => [v.value, v.count]));
        }
        // Los de la búsqueda anterior pueden tardar más que los de esta
        if (turn !== this.facetsTurn) return;
        this.facets.set(map);
        this.bounds.set(bounds);
      })
      .catch(() => turn === this.facetsTurn && this.facets.set({}));
  }

  protected loadMore(): void {
    this.page++;
    this.fetch(true);
  }

  /** Sin resultados: lo que más se parece a lo que se ha escrito. */
  private suggest(request: number): void {
    this.suggestions.set([]);
    const q = this.q().trim();
    if (this.total() > 0 || q.length < 3) return;
    this.api
      .invoke(autocompleteItems, {
        q,
        hobby: this.hobby(),
        section: this.section()?.code,
        limit: 6,
      })
      .then((list) => {
        if (request === this.requestId) this.suggestions.set(list);
      })
      .catch(() => undefined);
  }

  private fetch(append: boolean): void {
    const id = ++this.requestId;
    this.loading.set(true);
    const get = (page: number) =>
      this.api.invoke(searchItems, {
        hobby: this.hobby(),
        type: this.searchType() || undefined,
        q: this.q().trim() || undefined,
        category: this.category() ?? undefined,
        attr: this.apiAttr(),
        sort: this.sort() || undefined,
        ...whenRange(this.when()),
        page,
        size: PAGE_SIZE,
      });
    (append ? get(this.page) : pagesUpTo(this.page, get))
      .then((page) => {
        if (id !== this.requestId) return;
        this.items.set(append ? [...this.items(), ...page.content] : page.content);
        this.total.set(page.totalElements);
        this.suggest(id);
      })
      .catch(() => {
        // Al volver sin conexión se queda lo que ya había
        if (id === this.requestId && !append && !this.restoring) {
          this.items.set([]);
          this.total.set(0);
        }
      })
      .finally(() => {
        if (id !== this.requestId) return;
        this.loading.set(false);
        this.restoring = false;
      });
  }
}
