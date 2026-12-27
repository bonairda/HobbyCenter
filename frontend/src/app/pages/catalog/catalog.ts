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
import { FacetOption, FacetSelect, openOptions } from '../../shared/facet-select';
import { ItemCard } from '../../shared/item-card';
import { ReleaseWhen, validWhen, whenRange } from '../../shared/release-when';
import { Loading } from '../../shared/loading';

/** Valor de un filtro: opciones elegidas, texto o rango. */
interface FilterValue {
  values?: string[];
  text?: string;
  min?: string;
  max?: string;
}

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
    FacetSelect,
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
            @for (attr of shownFilters(); track attr.key) {
              @let f = filters()[attr.key] ?? {};
              @if (attr.type === 'ENUM' || attr.type === 'MULTI_ENUM') {
                @let options = optionsOf(attr);
                @if (options.length > CHIPS) {
                  <!-- Lista larga (ediciones, ilustradores…): se busca escribiendo (ADR-139) -->
                  <hc-facet-select
                    [label]="attr.label"
                    [options]="options"
                    [selected]="f.values ?? []"
                    (selectedChange)="setFilter(attr.key, { values: $event })"
                  />
                } @else if (options.length) {
                  <div class="filter">
                    <span class="hc-filter-title" [class.on]="!!f.values?.length">{{
                      attr.label
                    }}</span>
                    <mat-chip-listbox
                      multiple
                      [attr.aria-label]="attr.label"
                      [value]="f.values ?? []"
                      (change)="setFilter(attr.key, { values: $event.value })"
                    >
                      @for (o of options; track o.value) {
                        <mat-chip-option [value]="o.value" [class.zero]="o.count === 0">
                          {{ o.label }}
                          @if (o.count !== null) {
                            <span class="facet">{{ o.count }}</span>
                          }
                        </mat-chip-option>
                      }
                    </mat-chip-listbox>
                  </div>
                }
              }
              @switch (attr.type) {
                @case ('ENUM') {}
                @case ('MULTI_ENUM') {}
                @case ('BOOLEAN') {
                  <mat-form-field class="full">
                    <mat-label>{{ attr.label }}</mat-label>
                    <mat-select
                      [value]="f.values?.[0] ?? null"
                      (selectionChange)="
                        setFilter(attr.key, { values: $event.value ? [$event.value] : [] })
                      "
                    >
                      <mat-option [value]="null">{{ t('catalog.any') }}</mat-option>
                      @if (facetCount(attr.key, 'true') !== 0) {
                        <mat-option value="true"
                          >{{ t('common.yes') }}{{ facetSuffix(attr.key, 'true') }}</mat-option
                        >
                      }
                      @if (facetCount(attr.key, 'false') !== 0) {
                        <mat-option value="false"
                          >{{ t('common.no') }}{{ facetSuffix(attr.key, 'false') }}</mat-option
                        >
                      }
                    </mat-select>
                  </mat-form-field>
                }
                @case ('STRING') {
                  <mat-form-field class="full">
                    <mat-label>{{ attr.label }}</mat-label>
                    <input
                      matInput
                      [value]="f.text ?? ''"
                      (input)="setFilter(attr.key, { text: $any($event.target).value }, true)"
                    />
                  </mat-form-field>
                }
                @case ('TEXT') {
                  <mat-form-field class="full">
                    <mat-label>{{ attr.label }}</mat-label>
                    <input
                      matInput
                      [value]="f.text ?? ''"
                      (input)="setFilter(attr.key, { text: $any($event.target).value }, true)"
                    />
                  </mat-form-field>
                }
                @case ('URL') {}
                @case ('ITEM_REF') {}
                @default {
                  <div class="filter">
                    <span class="hc-filter-title" [class.on]="!!(f.min || f.max)"
                      >{{ attr.label }}{{ attr.type === 'MONEY' ? ' (€)' : '' }}</span
                    >
                    <div class="range">
                      <mat-form-field>
                        <mat-label>{{ t('catalog.min') }}</mat-label>
                        <input
                          matInput
                          [type]="attr.type === 'DATE' ? 'date' : 'number'"
                          [value]="f.min ?? ''"
                          [placeholder]="boundOf(attr, 'min')"
                          (change)="
                            setFilter(attr.key, { min: $any($event.target).value, max: f.max })
                          "
                        />
                      </mat-form-field>
                      <mat-form-field>
                        <mat-label>{{ t('catalog.max') }}</mat-label>
                        <input
                          matInput
                          [type]="attr.type === 'DATE' ? 'date' : 'number'"
                          [value]="f.max ?? ''"
                          [placeholder]="boundOf(attr, 'max')"
                          (change)="
                            setFilter(attr.key, { min: f.min, max: $any($event.target).value })
                          "
                        />
                      </mat-form-field>
                    </div>
                  </div>
                }
              }
            }
            @if (collapsible()) {
              <button
                mat-button
                class="more-filters"
                [attr.aria-expanded]="allFilters()"
                (click)="allFilters.set(!allFilters())"
              >
                <mat-icon>{{ allFilters() ? 'expand_less' : 'expand_more' }}</mat-icon>{{
                  allFilters()
                    ? t('catalog.fewerFilters')
                    : t('catalog.moreFilters', { count: hiddenFilters() })
                }}
              </button>
            }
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
      .filter mat-chip-listbox {
        --mat-chip-container-height: 32px;
      }
    }
    .filter {
      margin-bottom: 20px;
    }
    .range {
      display: flex;
      gap: 8px;
      mat-form-field {
        flex: 1;
        min-width: 0;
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
    .facet {
      margin-left: 6px;
      font: var(--mat-sys-label-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .zero {
      opacity: 0.55;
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
    this.attributes().filter(
      (a) =>
        a.filterable &&
        a.type !== 'URL' &&
        a.type !== 'ITEM_REF' &&
        a.key !== this.section()?.attribute,
    ),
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
  /** Los que sirven con lo que se está viendo: sin ningún valor, el filtro no se enseña. */
  protected readonly usable = computed(() => {
    const facets = this.facets();
    const filters = this.filters();
    return this.filterable().filter((a) => {
      const f = filters[a.key];
      if (f?.values?.length || f?.text || f?.min || f?.max) return true;
      if (a.type === 'ENUM' || a.type === 'MULTI_ENUM') return this.optionsOf(a).length > 0;
      if (a.type === 'INTEGER' || a.type === 'DECIMAL' || a.type === 'MONEY') {
        const b = this.bounds()[a.key];
        // Con un solo valor posible no hay nada que elegir; sin facetas todavía no se sabe
        return !Object.keys(facets).length || (!!b && b.min !== b.max);
      }
      return true;
    });
  });
  /** Filtros que se ven sin desplegar el resto (y los que estén puestos). */
  private readonly FIRST = 7;
  /** Por uno o dos no compensa plegar. */
  protected readonly collapsible = computed(() => this.usable().length > this.FIRST + 2);
  protected readonly allFilters = signal(false);
  protected readonly shownFilters = computed(() => {
    const all = this.usable();
    if (this.allFilters() || !this.collapsible()) return all;
    const used = new Set(this.attrParams().map((p) => p.slice(0, p.indexOf(':'))));
    return all.filter((a, i) => i < this.FIRST || used.has(a.key));
  });
  protected readonly hiddenFilters = computed(
    () => this.usable().length - this.shownFilters().length,
  );

  protected readonly q = signal('');
  protected readonly category = signal<string | null>(null);
  protected readonly filters = signal<{ [key: string]: FilterValue }>({});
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
  private readonly facets = signal<Record<string, Record<string, number>>>({});
  /** Entre qué valores están las cifras de la búsqueda actual. */
  private readonly bounds = signal<Record<string, { min: number; max: number }>>({});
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

  /** Más opciones que esto y el filtro pasa a ser un campo donde se escribe (ADR-139). */
  protected readonly CHIPS = 12;

  /**
   * Filtros orgánicos: solo las opciones que tiene algún item de la búsqueda actual (y las ya
   * elegidas, para poder quitarlas). Sin facetas (sin tipo elegido) se muestran todas. Una
   * lista abierta (sin opciones en el schema) toma sus valores de las facetas: los años
   * de mayor a menor, las demás cifras de menor a mayor y el resto por orden alfabético.
   */
  protected optionsOf(attr: AttributeView): FacetOption[] {
    const selected = this.filters()[attr.key]?.values ?? [];
    const facet = this.facets()[attr.key];
    if (!attr.options.length) return facet ? openOptions(facet, selected, attr.key === 'year') : [];
    return attr.options
      .map((o) => ({ value: o.value, label: o.label, count: this.facetCount(attr.key, o.value) }))
      .filter((o) => !facet || (o.count ?? 0) > 0 || selected.includes(o.value));
  }

  /** Items con ese valor según la búsqueda actual (null si no hay facetas). */
  protected facetCount(key: string, value: string): number | null {
    const f = this.facets()[key];
    return f ? (f[value] ?? 0) : null;
  }

  protected facetSuffix(key: string, value: string): string {
    const n = this.facetCount(key, value);
    return n === null ? '' : ` (${n})`;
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

  /** Lo menor o mayor que hay, como pista en el campo vacío. */
  protected boundOf(attr: AttributeView, side: 'min' | 'max'): string {
    const b = this.bounds()[attr.key]?.[side];
    if (b === undefined) return '';
    const value = attr.type === 'MONEY' ? b / 100 : b;
    return String(side === 'min' ? Math.floor(value) : Math.ceil(value));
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
