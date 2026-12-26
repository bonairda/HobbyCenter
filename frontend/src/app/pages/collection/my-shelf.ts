import { OutOf5 } from '../../shared/star-rating';
import { SavedCopies } from '../../core/network/saved-copies';
import { NO_LANGUAGE, cardLanguageName } from '../../shared/card-language';
import { keepList, keepSignals, pagesUpTo } from '../../core/navigation/back.service';
import { saveFile } from '../../shared/files';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { MyItems } from '../../core/collection/my-items.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { BulkBar } from '../../shared/bulk-bar';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { getMyCollectionValue } from '../../api/fn/collection-controller/get-my-collection-value';
import { CollectionValueView } from '../../api/models/collection-value-view';
import { EmptyState, SkeletonGrid, ViewToggle } from '../../shared/states';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatDialog } from '@angular/material/dialog';
import { soldKey, soldParams } from '../../shared/sold';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { exportMyItems } from '../../api/fn/collection-controller/export-my-items';
import { getActiveHobby } from '../../api/fn/public-config-controller/get-active-hobby';
import { getMyInventory } from '../../api/fn/collection-controller/get-my-inventory';
import { getMyItemStats } from '../../api/fn/collection-controller/get-my-item-stats';
import { countCardScans } from '../../api/fn/card-scans-controller/count-card-scans';
import { listMyItems } from '../../api/fn/collection-controller/list-my-items';
import { listTrackingStates } from '../../api/fn/collection-controller/list-tracking-states';
import { CollectionStatsView } from '../../api/models/collection-stats-view';
import { HobbyDetailView } from '../../api/models/hobby-detail-view';
import { TrackingStateView } from '../../api/models/tracking-state-view';
import { UserItemView } from '../../api/models/user-item-view';
import { AuthService } from '../../core/auth/auth.service';
import { LanguageService } from '../../core/i18n/language.service';
import { problemKey } from '../../core/errors/problem';
import { Dialogs } from '../../shared/dialogs';
import { renameMyLocation } from '../../api/fn/collection-controller/rename-my-location';
import { ItemCard } from '../../shared/item-card';
import { onPhone } from '../../shared/screen';
import { MatBadgeModule } from '@angular/material/badge';
import { MatMenuModule } from '@angular/material/menu';

type Shelf = 'collection' | 'wishlist';

/** Mi colección (/h/:hobby/collection) o mi wishlist (/h/:hobby/wishlist) en un hobby. */
@Component({
  selector: 'hc-my-shelf',
  imports: [
    OutOf5,
    BulkBar,
    MatCheckboxModule,
    EmptyState,
    SkeletonGrid,
    ViewToggle,
    RouterLink,
    MatBadgeModule,
    MatButtonModule,
    MatMenuModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    TranslocoDirective,
    ItemCard,
  ],
  template: `
    <ng-container *transloco="let t">
      <header class="head">
        <h1 class="page-title">
          {{ t('shelf.' + shelf() + '.title') }}{{ hobbyName() ? ' · ' + hobbyName() : '' }}
        </h1>
        @if (shelf() === 'collection' && phone()) {
          <button
            mat-icon-button
            type="button"
            [matMenuTriggerFor]="shelfMenu"
            [attr.aria-label]="t('shelf.options')"
          >
            <mat-icon>more_vert</mat-icon>
          </button>
          <mat-menu #shelfMenu="matMenu">
            <a mat-menu-item [routerLink]="['/h', hobby(), 'collection', 'import']">
              <mat-icon>upload_file</mat-icon>{{ t('shelf.import') }}
            </a>
            @if (auth.hasFeature('collection.export_csv')) {
              <button mat-menu-item type="button" (click)="export()">
                <mat-icon>download</mat-icon>{{ t('shelf.export') }}
              </button>
              <button mat-menu-item type="button" [disabled]="printing()" (click)="inventory()">
                <mat-icon>description</mat-icon>{{ t('inventory.button') }}
              </button>
            }
          </mat-menu>
        } @else if (shelf() === 'collection') {
          <span class="head-actions">
            <a mat-stroked-button [routerLink]="['/h', hobby(), 'collection', 'import']">
              <mat-icon>upload_file</mat-icon>{{ t('shelf.import') }}
            </a>
            @if (auth.hasFeature('collection.export_csv')) {
              <button mat-stroked-button (click)="export()">
                <mat-icon>download</mat-icon>{{ t('shelf.export') }}
              </button>
              <button mat-stroked-button [disabled]="printing()" (click)="inventory()">
                <mat-icon>description</mat-icon
                >{{ t(printing() ? 'inventory.making' : 'inventory.button') }}
              </button>
            }
          </span>
        }
      </header>

      @if (!bare() && stats(); as st) {
        <div class="stats">
          @if (shelf() === 'collection') {
            <div>
              <strong>{{ st.collectionCount }}</strong><span>{{ t('shelf.stats.items') }}</span>
            </div>
            <div>
              <strong>{{ st.totalQuantity }}</strong><span>{{ t('shelf.stats.units') }}</span>
            </div>
            @for (v of st.values; track v.currency) {
              <div>
                <strong>{{ money(v.amountCents, v.currency) }}</strong><span>{{
                  t('shelf.stats.value')
                }}</span>
              </div>
            }
            @if (value(); as v) {
              @if (v.valuedItems > 0) {
                <div class="estimated">
                  <strong>{{ money(v.valueCents, v.currency) }}</strong><span>{{
                    t('valuation.estimated', { count: v.valuedItems })
                  }}</span>
                </div>
              }
            }
            @if (st.trackedCount > 0) {
              <div>
                <strong>{{ st.trackedCount }}</strong><span>{{ t('shelf.stats.tracked') }}</span>
              </div>
            }
          } @else {
            <div>
              <strong>{{ st.wishlistCount }}</strong><span>{{ t('shelf.stats.items') }}</span>
            </div>
          }
        </div>
      }

      @if (shelf() === 'collection' && toReview(); as pending) {
        <p class="scanned">
          <mat-icon>document_scanner</mat-icon>
          <span>{{ t('scan.pending', { count: pending }) }}</span>
          <a mat-stroked-button [routerLink]="['/h', hobby(), 'scan', 'review']">{{
            t('scan.reviewThem')
          }}</a>
        </p>
      }
      <!-- Sin nada guardado no hay qué buscar ni ordenar (ADR-306) -->
      <div class="filters" [class.open]="filtersOpen()" [hidden]="bare()">
        <mat-form-field class="hc-search search" subscriptSizing="dynamic">
          <mat-label>{{ t('shelf.search' + shelf()) }}</mat-label>
          <mat-icon matPrefix>search</mat-icon>
          <input matInput [value]="q()" (input)="setQuery($any($event.target).value)" />
        </mat-form-field>
        @if (phone()) {
          <button
            mat-icon-button
            type="button"
            class="filters-toggle"
            [attr.aria-expanded]="filtersOpen()"
            [attr.aria-label]="t('shelf.filters', { count: activeFilters() })"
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
        @if (usedStates().length) {
          <mat-form-field subscriptSizing="dynamic">
            <mat-label>{{ t('itemActions.tracking') }}</mat-label>
            <mat-select [value]="status()" (selectionChange)="status.set($event.value); load(0)">
              <mat-option [value]="null">{{ t('catalog.any') }}</mat-option>
              @for (s of usedStates(); track s.code) {
                <mat-option [value]="s.code"
                  >{{ s.label }} ({{ stats()?.byStatus?.[s.code] ?? 0 }})</mat-option
                >
              }
            </mat-select>
          </mat-form-field>
        }
        @if (shelf() === 'collection') {
          <mat-form-field subscriptSizing="dynamic">
            <mat-label>{{ t('shelf.copies.label') }}</mat-label>
            <mat-select [value]="copies()" (selectionChange)="setCopies($event.value)">
              <mat-option value="ANY">{{ t('catalog.any') }}</mat-option>
              <mat-option value="REPEATED">{{ t('shelf.copies.repeated') }}</mat-option>
              <mat-option value="MORE">{{ t('shelf.copies.more') }}</mat-option>
              <mat-option value="LESS">{{ t('shelf.copies.less') }}</mat-option>
            </mat-select>
          </mat-form-field>
          @if (copies() === 'MORE' || copies() === 'LESS') {
            <mat-form-field subscriptSizing="dynamic" class="copies">
              <mat-label>{{ t('shelf.copies.number') }}</mat-label>
              <input
                matInput
                type="number"
                min="1"
                [value]="copiesNumber()"
                (input)="setCopiesNumber($any($event.target).valueAsNumber)"
              />
            </mat-form-field>
          }
        }
        @if (languageFilter().length) {
          <mat-form-field subscriptSizing="dynamic">
            <mat-label>{{ t('cardLanguage.label') }}</mat-label>
            <mat-select
              [value]="cardLanguage()"
              (selectionChange)="cardLanguage.set($event.value); load(0)"
            >
              <mat-option [value]="null">{{ t('catalog.any') }}</mat-option>
              @for (l of languageFilter(); track l.code) {
                <mat-option [value]="l.code"
                  >{{ l.name ?? t('cardLanguage.none') }} ({{ l.count }})</mat-option
                >
              }
            </mat-select>
          </mat-form-field>
        }
        @if (places().length) {
          <mat-form-field subscriptSizing="dynamic">
            <mat-label>{{ t('location.label') }}</mat-label>
            <mat-select [value]="place()" (selectionChange)="place.set($event.value); load(0)">
              <mat-option [value]="null">{{ t('catalog.any') }}</mat-option>
              @for (p of places(); track p.name) {
                <mat-option [value]="p.name">{{ p.name }} ({{ p.count }})</mat-option>
              }
              <mat-option value="NONE">{{ t('location.none') }}</mat-option>
            </mat-select>
          </mat-form-field>
          @if (place() && place() !== 'NONE') {
            <button
              mat-icon-button
              type="button"
              (click)="renamePlace()"
              [attr.aria-label]="t('location.rename', { name: place() })"
              [title]="t('location.rename', { name: place() })"
            >
              <mat-icon>edit</mat-icon>
            </button>
          }
        }
        <mat-form-field subscriptSizing="dynamic">
          <mat-label>{{ t('catalog.sort') }}</mat-label>
          <mat-select [value]="sort()" (selectionChange)="sort.set($event.value); load(0)">
            @if (shelf() === 'wishlist') {
              <mat-option value="priority">{{ t('shelf.sort.priority') }}</mat-option>
            }
            <mat-option value="updated">{{ t('shelf.sort.updated') }}</mat-option>
            <mat-option value="added">{{ t('shelf.sort.added') }}</mat-option>
            <mat-option value="title">{{ t('catalog.sortTitle') }}</mat-option>
            <mat-option value="rating">{{ t('shelf.sort.rating') }}</mat-option>
            @if (shelf() === 'collection') {
              <mat-option value="quantity">{{ t('shelf.sort.quantity') }}</mat-option>
            }
            @if (cards()) {
              <mat-option value="price">{{ t('catalog.sortPrice') }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
      </div>

      <div class="results-bar" [hidden]="bare()">
        @if (items().length) {
          <button
            mat-button
            type="button"
            (click)="toggleSelecting()"
            [attr.aria-pressed]="selecting()"
          >
            <mat-icon>{{ selecting() ? 'close' : 'checklist' }}</mat-icon>{{
              t(selecting() ? 'bulk.stop' : 'bulk.start')
            }}
          </button>
        }
        <hc-view-toggle storageKey="shelf" [(mode)]="view" />
      </div>
      @if (loading() && items().length === 0) {
        <hc-skeleton-grid [count]="6" [layout]="view()" />
      } @else if (!loading() && items().length === 0) {
        <hc-empty-state
          [icon]="shelf() === 'wishlist' ? 'favorite' : 'inventory_2'"
          [title]="t(filtered() ? 'catalog.emptyTitle' : 'shelf.' + shelf() + '.emptyTitle')"
          [text]="t(filtered() ? 'catalog.empty' : 'shelf.' + shelf() + '.empty')"
        >
          <a mat-flat-button [routerLink]="['/h', hobby(), 'catalog']">{{
            t('shelf.goToCatalog')
          }}</a>
          @if (shelf() === 'collection') {
            <a mat-stroked-button [routerLink]="['/h', hobby(), 'collection', 'import']"
              ><mat-icon>cloud_download</mat-icon>{{ t('importHub.bring') }}</a
            >
          }
          @if (navigation.hobbyHas(hobby(), '/scan')) {
            <a mat-stroked-button [routerLink]="['/h', hobby(), 'scan']"
              ><mat-icon>qr_code_scanner</mat-icon>{{ t('scan.title') }}</a
            >
          }
        </hc-empty-state>
      }
      <div class="grid" [class.list]="view() === 'list'">
        @for (u of items(); track u.itemId) {
          @if (u.item) {
            <div class="cell" [class.picked]="picked().has(u.itemId)">
              @if (selecting()) {
                <mat-checkbox
                  class="pick"
                  [checked]="picked().has(u.itemId)"
                  (change)="toggle(u.itemId)"
                  [aria-label]="t('bulk.pick', { title: u.item.title })"
                />
                <!-- Seleccionando, tocar la carta la marca: no abre su ficha -->
                <button
                  type="button"
                  class="pick-all-over"
                  tabindex="-1"
                  aria-hidden="true"
                  (click)="toggle(u.itemId)"
                ></button>
              }
              <hc-item-card
                [item]="u.item"
                [layout]="view()"
                [hideOwned]="shelf() === 'collection'"
              >
                <span class="badges">
                  @for (l of languagesOf(u); track l.code) {
                    <span class="badge" [title]="l.name">{{ l.label }}</span>
                  }
                  @if (shelf() === 'wishlist' && u.wishlistPriority) {
                    <span class="badge">{{
                      t('itemActions.priorities.' + u.wishlistPriority)
                    }}</span>
                  }
                  @if (mine.tracking()[u.itemId]; as status) {
                    <span class="badge">{{ stateLabel(status) }}</span>
                  }
                  @if (u.personalRating) {
                    <span class="badge">★ {{ u.personalRating | outOf5: language.current() }}</span>
                  }
                  @if (u.location) {
                    <span class="badge" [title]="t('location.label')">{{ u.location }}</span>
                  }
                  @if (u.forTrade) {
                    <span class="badge">{{ t('itemActions.forTrade') }}</span>
                  }
                  @if (u.forSale) {
                    <span class="badge">{{ t('fairSale.badge') }}</span>
                  }
                </span>
              </hc-item-card>
            </div>
          }
        }
      </div>
      @if (selecting()) {
        <hc-bulk-bar
          [selected]="pickedIds()"
          [shelf]="shelf()"
          [states]="states()"
          [languages]="bulkLanguages()"
          [places]="placeNames()"
          (all)="pickAll()"
          (clear)="clearPicked()"
          (done)="afterBulk()"
          (sell)="sellPicked()"
          [market]="!!hobbyDetail()?.hobby?.modules?.includes('MARKETPLACE')"
          (advertise)="advertisePicked()"
        />
      }
      @if (items().length < total()) {
        <div class="more">
          <button mat-stroked-button (click)="load(page + 1)">{{ t('catalog.more') }}</button>
        </div>
      }
    </ng-container>
  `,
  styles: `
    [hidden] {
      display: none !important;
    }
    .scanned {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;
      margin: 0 0 16px;
      padding: 8px 12px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
      span {
        flex: 1 1 200px;
      }
    }
    .head-actions {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
    .head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 12px;
      flex-wrap: wrap;
    }
    .stats {
      display: flex;
      gap: 24px;
      flex-wrap: wrap;
      margin: 0 0 16px;
      div {
        display: flex;
        flex-direction: column;
      }
      strong {
        font: var(--mat-sys-headline-small);
      }
      span {
        font: var(--mat-sys-body-small);
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .filters {
      display: flex;
      gap: 12px;
      flex-wrap: wrap;
      margin-bottom: 16px;
    }
    /* Móvil (ADR-222): cifras en una línea y filtros recogidos, para ver lo tuyo al entrar */
    @media (max-width: 599.98px) {
      .head {
        flex-wrap: nowrap;
      }
      .stats {
        gap: 2px 14px;
        margin-bottom: 12px;
        div {
          flex-direction: row;
          align-items: baseline;
          gap: 4px;
        }
        strong {
          font: var(--mat-sys-title-small);
        }
      }
      .filters {
        align-items: center;
        margin-bottom: 8px;
      }
      .filters:not(.open) > mat-form-field:not(.search) {
        display: none;
      }
      .results-bar {
        justify-content: space-between;
      }
    }
    .copies {
      width: 110px;
    }
    .search {
      flex: 1;
      min-width: 200px;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(var(--hc-card-min, 170px), 1fr));
      gap: 16px;
      &.list {
        grid-template-columns: 1fr;
        gap: 8px;
      }
    }
    .results-bar {
      display: flex;
      justify-content: flex-end;
      align-items: center;
      gap: 8px;
      margin-bottom: 12px;
    }
    .cell {
      position: relative;
      border-radius: var(--hc-radius);
    }
    .cell.picked {
      outline: 3px solid var(--mat-sys-primary);
      outline-offset: 2px;
    }
    .pick {
      position: absolute;
      top: 4px;
      left: 4px;
      z-index: 2;
      background: var(--mat-sys-surface);
      border-radius: var(--hc-radius-sm);
    }
    .pick-all-over {
      position: absolute;
      inset: 0;
      z-index: 1;
      border: 0;
      padding: 0;
      background: none;
      cursor: pointer;
    }
    .badges {
      display: flex;
      flex-wrap: wrap;
      gap: 4px;
      margin-top: 6px;
    }
    .badge {
      font: var(--mat-sys-label-small);
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
    .more {
      display: flex;
      justify-content: center;
      margin: 24px 0;
    }
  `,
})
export class MyShelf {
  /** Filtros orgánicos: solo los estados que tengo en este hobby (y el elegido). */
  protected readonly usedStates = computed(() =>
    this.states().filter(
      (st) => (this.stats()?.byStatus?.[st.code] ?? 0) > 0 || st.code === this.status(),
    ),
  );

  private readonly api = inject(Api);
  private readonly saved = inject(SavedCopies);
  protected readonly navigation = inject(NavigationService);
  private readonly language = inject(LanguageService);
  private readonly snack = inject(MatSnackBar);
  private readonly dialogs = inject(Dialogs);
  private readonly dialog = inject(MatDialog);
  private readonly transloco = inject(TranslocoService);
  protected readonly auth = inject(AuthService);

  private readonly sections = inject(HobbySections);
  protected readonly mine = inject(MyItems);
  /** Cartas escaneadas por revisar (ADR-214). */
  protected readonly toReview = signal(0);
  readonly hobby = input.required<string>();
  /** Sección elegida del hobby (p. ej. un juego de cartas, ADR-124). */
  private readonly section = computed(() => this.sections.current(this.hobby())?.code);
  /** De la ruta (data.shelf). */
  readonly shelf = input<Shelf>('collection');

  protected readonly hobbyDetail = signal<HobbyDetailView | null>(null);
  protected readonly hobbyName = computed(
    () => this.sections.current(this.hobby())?.label ?? this.hobbyDetail()?.hobby.name ?? '',
  );
  protected readonly stats = signal<CollectionStatsView | null>(null);
  protected readonly value = signal<CollectionValueView | null>(null);
  protected readonly states = signal<TrackingStateView[]>([]);
  protected readonly items = signal<UserItemView[]>([]);
  protected readonly total = signal(0);
  protected readonly loading = signal(false);
  protected readonly printing = signal(false);
  protected readonly view = signal<'grid' | 'list'>('grid');
  protected readonly q = signal('');
  protected readonly status = signal<string | null>(null);
  protected readonly sort = signal('updated');
  /** Por copias (ADR-183): repetidas, más de N o menos de N. */
  protected readonly copies = signal<'ANY' | 'REPEATED' | 'MORE' | 'LESS'>('ANY');
  protected readonly copiesNumber = signal(2);
  /** Idioma de la carta (ADR-189). */
  protected readonly cardLanguage = signal<string | null>(null);
  /** Solo las cartas traen cuentas por idioma. */
  protected readonly cards = computed(() => Object.keys(this.stats()?.byLanguage ?? {}).length > 0);
  /** Los idiomas que tengo (y el elegido), y al final las que no lo tienen apuntado. */
  protected readonly languageFilter = computed(() => {
    const counts = this.stats()?.byLanguage ?? {};
    const chosen = this.cardLanguage();
    return [...new Set([...Object.keys(counts), ...(chosen ? [chosen] : [])])]
      .map((code) => ({
        code,
        name: code === NO_LANGUAGE ? null : cardLanguageName(code, this.language.current()),
        count: counts[code] ?? 0,
      }))
      .sort((a, b) => Number(!a.name) - Number(!b.name) || b.count - a.count);
  });
  /** Dónde lo guardo (ADR-249). */
  protected readonly place = signal<string | null>(null);
  protected readonly places = computed(() =>
    this.shelf() === 'collection'
      ? Object.entries(this.stats()?.byLocation ?? {})
          .map(([name, count]) => ({ name, count }))
          .sort((a, b) => a.name.localeCompare(b.name, undefined, { numeric: true }))
      : [],
  );
  protected readonly placeNames = computed(() => this.places().map((p) => p.name));
  protected readonly bulkLanguages = computed(() =>
    (this.items().find((u) => u.languageOptions.length)?.languageOptions ?? []).map((code) => ({
      code,
      name: cardLanguageName(code, this.language.current()),
    })),
  );
  /** En el móvil los filtros van recogidos tras un botón (ADR-222). */
  protected readonly phone = onPhone();
  protected readonly filtersOpen = signal(false);
  protected readonly activeFilters = computed(
    () =>
      [this.status(), this.copies() !== 'ANY', this.cardLanguage(), this.place()].filter(Boolean)
        .length,
  );
  protected readonly filtered = computed(
    () =>
      !!this.q().trim() ||
      !!this.status() ||
      this.copies() !== 'ANY' ||
      !!this.cardLanguage() ||
      !!this.place(),
  );
  protected readonly bare = computed(() => {
    const s = this.stats();
    const count = this.shelf() === 'collection' ? s?.collectionCount : s?.wishlistCount;
    return count === 0 && !this.items().length && !this.filtered();
  });
  protected page = 0;
  private debounce: ReturnType<typeof setTimeout> | undefined;
  /** Edición en bloque (ADR-105). */
  protected readonly selecting = signal(false);
  protected readonly picked = signal<Set<string>>(new Set());
  protected readonly pickedIds = computed(() => [...this.picked()]);

  constructor() {
    let restored = keepSignals('shelf', {
      q: this.q,
      status: this.status,
      cardLanguage: this.cardLanguage,
      place: this.place,
      copies: this.copies,
      copiesNumber: this.copiesNumber,
      sort: this.sort,
      view: this.view,
    });
    let restoredPage = 0;
    keepList(
      'shelf',
      { items: this.items, total: this.total, stats: this.stats },
      { read: () => this.page, restore: (p) => (restoredPage = p) },
    );
    effect(() => {
      const slug = this.hobby();
      const shelf = this.shelf();
      const section = this.section();
      this.language.current();
      untracked(() => {
        if (!restored) {
          this.sort.set(shelf === 'wishlist' ? 'priority' : 'updated');
          this.status.set(null);
          this.copies.set('ANY');
          this.cardLanguage.set(null);
          this.place.set(null);
        }
        restored = false;
        const here = () => this.hobby() === slug && this.section() === section;
        this.saved
          .load(getActiveHobby, { slug }, (d) => here() && this.hobbyDetail.set(d))
          .catch(() => undefined);
        this.saved
          .load(getMyItemStats, { hobby: slug, section }, (s) => here() && this.stats.set(s))
          .catch(() => undefined);
        if (this.shelf() === 'collection') {
          // Valor estimado con los precios del mercado y las tiendas (ADR-100)
          this.saved
            .load(
              getMyCollectionValue,
              { hobby: slug, section },
              (v) => here() && this.value.set(v),
            )
            .catch(() => this.value.set(null));
          this.api
            .invoke(countCardScans, { hobby: slug, section })
            .then((c) => this.toReview.set(c.count))
            .catch(() => this.toReview.set(0));
        }
        this.api
          .invoke(listTrackingStates, { slug })
          .then((s) => this.states.set(s))
          .catch(() => this.states.set([]));
        this.load(restoredPage, true);
        restoredPage = 0;
      });
    });
  }

  protected toggleSelecting(): void {
    this.selecting.set(!this.selecting());
    this.picked.set(new Set());
  }

  protected toggle(itemId: string): void {
    const next = new Set(this.picked());
    if (next.has(itemId)) next.delete(itemId);
    else next.add(itemId);
    this.picked.set(next);
  }

  protected clearPicked(): void {
    this.picked.set(new Set());
  }

  protected pickAll(): void {
    this.picked.set(new Set(this.items().map((u) => u.itemId)));
  }

  /** Las marcadas, vendidas juntas (ADR-295). */
  protected async sellPicked(): Promise<void> {
    const ids = this.pickedIds();
    const known = this.items().filter((u) => ids.includes(u.itemId));
    const { openSellDialog } = await import('../ledger/sell-dialog');
    const sold = await openSellDialog(
      this.dialog,
      ids,
      known.length === ids.length ? known : undefined,
    );
    if (!sold) return;
    this.snack.open(this.transloco.translate(soldKey(sold), soldParams(sold)), undefined, {
      duration: 5000,
    });
    this.afterBulk();
  }

  /** Las marcadas, al mercado (ADR-338). */
  protected async advertisePicked(): Promise<void> {
    const ids = this.pickedIds();
    const known = this.items().filter((u) => ids.includes(u.itemId));
    const { openListMany } = await import('../marketplace/list-many-dialog');
    const count = await openListMany(
      this.dialog,
      ids,
      known.length === ids.length ? known : undefined,
    );
    if (!count) return;
    this.snack.open(this.transloco.translate('listMany.done', { count }), undefined, {
      duration: 5000,
    });
    this.clearPicked();
  }

  protected afterBulk(): void {
    this.picked.set(new Set());
    this.load(0);
    this.api
      .invoke(getMyItemStats, { hobby: this.hobby(), section: this.section() })
      .then((s) => this.stats.set(s));
  }

  protected async renamePlace(): Promise<void> {
    const from = this.place()!;
    const to = await this.dialogs.prompt({
      title: this.transloco.translate('location.rename', { name: from }),
      label: this.transloco.translate('location.label'),
      value: from,
      maxLength: 60,
    });
    if (!to || to === from) return;
    try {
      await this.api.invoke(renameMyLocation, { body: { from, to } });
      this.place.set(to);
      this.afterBulk();
    } catch (e) {
      this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 });
    }
  }

  protected stateLabel(code: string): string {
    return this.states().find((s) => s.code === code)?.label ?? code;
  }

  /** «ES» o, con varias copias, «ES ×2». */
  protected languagesOf(u: UserItemView): { code: string; name: string; label: string }[] {
    return Object.entries(u.languages).map(([code, n]) => ({
      code,
      name: cardLanguageName(code, this.language.current()),
      label: u.quantity > 1 ? `${code} ×${n}` : code,
    }));
  }

  protected money(cents: number, currency: string): string {
    return (cents / 100).toLocaleString(this.language.current(), { style: 'currency', currency });
  }

  protected setQuery(value: string): void {
    this.q.set(value);
    clearTimeout(this.debounce);
    this.debounce = setTimeout(() => this.load(0), 300);
  }

  protected setCopies(value: 'ANY' | 'REPEATED' | 'MORE' | 'LESS'): void {
    this.copies.set(value);
    this.load(0);
  }

  protected setCopiesNumber(value: number): void {
    if (!Number.isInteger(value) || value < 1) return;
    this.copiesNumber.set(value);
    clearTimeout(this.debounce);
    this.debounce = setTimeout(() => this.load(0), 300);
  }

  /** «Más de 2» son 3 o más, y «menos de 2», 1 como mucho. */
  private quantityRange(): { minQuantity?: number; maxQuantity?: number } {
    switch (this.copies()) {
      case 'REPEATED':
        return { minQuantity: 2 };
      case 'MORE':
        return { minQuantity: this.copiesNumber() + 1 };
      case 'LESS':
        return { maxQuantity: this.copiesNumber() - 1 };
      default:
        return {};
    }
  }

  /** La última carga pedida: una anterior que llegue tarde no se pinta. */
  private asked = 0;

  /** @param all también las páginas anteriores (al volver atrás) */
  protected load(page: number, all = page === 0): void {
    this.loading.set(true);
    const collection = this.shelf() === 'collection';
    const params = (n: number) => ({
      hobby: this.hobby(),
      section: this.section(),
      inCollection: collection ? true : undefined,
      inWishlist: collection ? undefined : true,
      status: this.status() ?? undefined,
      q: this.q().trim() || undefined,
      ...(collection ? this.quantityRange() : {}),
      language: collection ? (this.cardLanguage() ?? undefined) : undefined,
      location: collection ? (this.place() ?? undefined) : undefined,
      sort: this.sort(),
      page: n,
      size: 24,
    });
    const get = (n: number) => this.api.invoke(listMyItems, params(n));
    const asked = ++this.asked;
    if (page === 0) {
      this.saved
        .load(listMyItems, params(0), (p) => {
          // Lo de ahora no quita las páginas que se hayan cargado ni lo filtrado después
          if (asked !== this.asked) return;
          this.page = 0;
          this.items.set(p.content);
          this.total.set(p.totalElements);
        })
        .catch(() => undefined)
        .finally(() => asked === this.asked && this.loading.set(false));
      return;
    }
    (all ? pagesUpTo(page, get) : get(page))
      .then((p) => {
        this.page = page;
        this.items.set(all ? p.content : [...this.items(), ...p.content]);
        this.total.set(p.totalElements);
      })
      .finally(() => this.loading.set(false));
  }

  /** El inventario en PDF, con fotos y valor (ADR-339). */
  protected async inventory(): Promise<void> {
    if (this.printing()) return;
    this.printing.set(true);
    try {
      const [data, { inventoryPdf }] = await Promise.all([
        this.api.invoke(getMyInventory, { hobby: this.hobby(), section: this.section() }),
        import('./inventory-pdf'),
      ]);
      const me = this.auth.me();
      const pdf = await inventoryPdf(data, {
        hobby: this.hobbyName(),
        person: me?.username ?? '',
        lang: this.language.current(),
        say: (key, params) => this.transloco.translate(key, params),
      });
      await saveFile(pdf, `hobbycenter-${this.hobby()}.pdf`);
    } catch (e) {
      this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 });
    } finally {
      this.printing.set(false);
    }
  }

  protected export(): void {
    this.api
      .invoke(exportMyItems, { hobby: this.hobby(), section: this.section() })
      .then((csv) => {
        void saveFile(
          new Blob([csv as string], { type: 'text/csv;charset=utf-8' }),
          `hobbycenter-${this.hobby()}.csv`,
        );
      })
      .catch((e) =>
        this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 }),
      );
  }
}
