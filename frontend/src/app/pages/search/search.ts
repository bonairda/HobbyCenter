import { keepList, pagesUpTo } from '../../core/navigation/back.service';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { HobbyChips, hobbyFilter } from '../../shared/hobby-filter';
import { Api } from '../../api/api';
import { searchEverything } from '../../api/fn/global-search-controller/search-everything';
import { countItemsByHobby } from '../../api/fn/items-controller/count-items-by-hobby';
import { HobbyCount } from '../../api/models/hobby-count';
import { searchItems } from '../../api/fn/items-controller/search-items';
import { ItemCardView } from '../../api/models/item-card-view';
import { SearchGroupView } from '../../api/models/search-group-view';
import { LanguageService } from '../../core/i18n/language.service';
import { PickOne } from '../../shared/pick-one';
import { onPhone } from '../../shared/screen';
import { ItemCard } from '../../shared/item-card';
import { SEARCH_ICONS, SEARCH_TYPES, SearchHitRow, SearchType } from '../../shared/search-hit';
import { SearchElsewhere } from './search-elsewhere';
import { AuthService } from '../../core/auth/auth.service';
import { EmptyState, SkeletonGrid } from '../../shared/states';

/**
 * Búsqueda global (/search?q=&type=&hobby=, ADR-081): en «Todo», los mejores resultados de cada tipo
 * (items, personas, tiendas, comunidades y temas del foro); cada pestaña muestra más de ese tipo.
 * Los items se ven en tarjetas, con paginación.
 */
@Component({
  selector: 'hc-search',
  imports: [
    HobbyChips,
    MatButtonModule,
    PickOne,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
    ItemCard,
    SearchHitRow,
    SearchElsewhere,
    EmptyState,
    SkeletonGrid,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('search.title') }}</h1>
      <form (submit)="$event.preventDefault(); submit(box.value)">
        <mat-form-field class="hc-search box">
          <mat-label>{{ t('search.everywhere') }}</mat-label>
          <mat-icon matPrefix>search</mat-icon>
          <input #box matInput [value]="q() ?? ''" autofocus />
        </mat-form-field>
      </form>

      @if (q()) {
        <hc-pick-one
          class="tabs"
          [label]="t('search.filter')"
          [choices]="choices()"
          [value]="type() ?? ''"
          [emptyLabel]="t('search.types.ALL')"
          (picked)="setType($event || null)"
        />
      }

      @if (q() && withItems()) {
        <hc-hobby-chips [filter]="filter" />
      }

      @if (loading() && !groups().length && !items().length) {
        <hc-skeleton-grid [count]="6" layout="list" />
      } @else if (type() === 'ITEM') {
        @if (total() === 0 && !loading()) {
          <hc-empty-state
            icon="search_off"
            [title]="t('search.emptyTitle', { q: q() })"
            [text]="t('search.emptyText')"
          />
        } @else {
          <p class="count">{{ t('catalog.count', { count: total() }) }}</p>
          <div class="grid">
            @for (item of items(); track item.id) {
              <hc-item-card [item]="item" />
            }
          </div>
          @if (items().length < total()) {
            <div class="more">
              <button mat-stroked-button (click)="fetchItems(true)" [disabled]="loading()">
                {{ t('catalog.more') }}
              </button>
            </div>
          }
        }
      } @else if (q()) {
        @if (!type() && items().length) {
          <section class="group">
            <header>
              <h2>
                <mat-icon>{{ icon('ITEM') }}</mat-icon>{{ t('search.types.ITEM') }}
              </h2>
              @if (total() > items().length) {
                <button mat-button (click)="setType('ITEM')">
                  {{ t('search.seeAllN', { count: total() }) }}
                </button>
              }
            </header>
            <div class="grid">
              @for (item of items(); track item.id) {
                <hc-item-card [item]="item" />
              }
            </div>
          </section>
        }
        @for (g of groups(); track g.type) {
          <section class="group">
            <header>
              <h2>
                <mat-icon>{{ icon(g.type) }}</mat-icon>{{ t('search.types.' + g.type) }}
              </h2>
              @if (!type()) {
                <button mat-button (click)="setType(g.type)">{{ t('search.seeAll') }}</button>
              }
            </header>
            <div class="hits">
              @for (h of g.hits; track h.id) {
                <hc-search-hit [hit]="h" [type]="g.type" />
              }
            </div>
          </section>
        } @empty {
          @if (!loading() && !items().length) {
            <hc-empty-state
              icon="search_off"
              [title]="t('search.emptyTitle', { q: q() })"
              [text]="t('search.emptyTextAll')"
            />
          }
        }
      } @else {
        <p class="muted">{{ t('search.hint') }}</p>
      }
      @if (nothing()) {
        <hc-search-elsewhere [q]="q()!.trim()" />
      }
    </ng-container>
  `,
  styles: `
    .box {
      width: 100%;
      max-width: 640px;
    }
    .tabs {
      display: block;
      margin-bottom: 12px;
    }
    .count,
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(var(--hc-card-min, 180px), 1fr));
      gap: 16px;
    }
    @media (max-width: 599.98px) {
      .grid {
        grid-template-columns: repeat(2, minmax(0, 1fr));
        gap: 12px;
      }
    }
    .more {
      display: flex;
      justify-content: center;
      margin: 24px 0;
    }
    .group {
      margin-bottom: 16px;
      header {
        display: flex;
        align-items: center;
        justify-content: space-between;
      }
      h2 {
        display: flex;
        align-items: center;
        gap: 8px;
        font: var(--mat-sys-title-medium);
        margin: 8px 0;
        mat-icon {
          color: var(--mat-sys-primary);
        }
      }
    }
    .hits {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
      gap: 4px;
    }
  `,
})
export class Search {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);
  private readonly router = inject(Router);
  private readonly language = inject(LanguageService);
  readonly q = input<string | undefined>();
  /** Pestaña: un tipo concreto o, sin él, «Todo». */
  readonly type = input<SearchType | undefined>();
  protected readonly icons = SEARCH_ICONS;
  protected readonly choices = computed(() => {
    this.language.current();
    return [
      { code: '', label: '' },
      ...SEARCH_TYPES.map((k) => ({
        code: k as string,
        label: this.transloco.translate('search.types.' + k),
        icon: SEARCH_ICONS[k],
      })),
    ];
  });
  protected readonly groups = signal<SearchGroupView[]>([]);
  protected readonly items = signal<ItemCardView[]>([]);
  protected readonly total = signal(0);
  protected readonly loading = signal(false);
  private readonly phone = onPhone();
  private page = 0;
  private readonly counts = signal<HobbyCount[] | null>(null);
  /** Los items, de un hobby cada vez: el del mejor resultado, si no se elige otro (ADR-192). */
  protected readonly filter = hobbyFilter({ remember: null, counts: this.counts });
  /** Las personas, tiendas, comunidades y temas no se reparten por hobby. */
  protected readonly withItems = computed(() => !this.type() || this.type() === 'ITEM');

  private readonly auth = inject(AuthService);
  /** Nada de nada: se ofrece buscarlo en las fuentes o proponerlo. */
  protected readonly nothing = computed(
    () =>
      (this.q()?.trim().length ?? 0) > 1 &&
      this.withItems() &&
      !this.loading() &&
      !this.total() &&
      !this.groups().length &&
      this.auth.hasFeature('content.propose'),
  );

  /** Páginas vistas antes de irse (al volver atrás). */
  private restorePage = 0;
  private restoring = false;

  constructor() {
    this.restoring = keepList(
      'search',
      { items: this.items, total: this.total, groups: this.groups },
      { read: () => this.page, restore: (p) => (this.page = this.restorePage = p) },
    );
    effect(() => {
      const q = this.q()?.trim();
      this.counts.set(null);
      if (!q) return;
      this.api
        .invoke(countItemsByHobby, { q })
        .catch(() => [])
        .then((c) => q === this.q()?.trim() && this.counts.set(c));
    });
    effect(() => {
      const q = this.q()?.trim();
      this.type();
      this.filter.hobby();
      this.language.current();
      // Con items hay que saber antes de qué hobby
      if (q && this.withItems() && !this.filter.ready()) this.loading.set(true);
      else untracked(() => this.load());
    });
  }

  protected icon(type: string): string {
    return this.icons[type as SearchType] ?? 'search';
  }

  protected submit(value: string): void {
    this.router.navigate(['/search'], {
      queryParams: { q: value.trim() || null, type: this.type() ?? null },
    });
  }

  protected setType(type: string | null): void {
    this.router.navigate(['/search'], {
      queryParams: { q: this.q(), type, hobby: this.filter.hobby() },
    });
  }

  private load(): void {
    const q = this.q()?.trim();
    // Lo recuperado al volver atrás se queda a la vista mientras se pone al día
    if (!this.restoring) {
      this.groups.set([]);
      this.items.set([]);
      this.total.set(0);
    }
    this.restoring = false;
    if (!q) return;
    if (this.type() === 'ITEM') {
      this.fetchItems(false);
      return;
    }
    this.loading.set(true);
    const type = this.type();
    const hobby = this.filter.hobby() ?? undefined;
    const fresh = () =>
      q === this.q()?.trim() &&
      type === this.type() &&
      hobby === (this.filter.hobby() ?? undefined);
    // En «Todo», los items con su portada (ADR-257) y lo demás en filas
    void Promise.all([
      this.api
        .invoke(searchEverything, {
          q,
          types: type ? [type] : SEARCH_TYPES.filter((k) => k !== 'ITEM'),
          hobby,
          limit: type ? 30 : 6,
        })
        .then((r) => fresh() && this.groups.set(r.groups))
        .catch(() => fresh() && this.groups.set([])),
      !type &&
        this.api
          .invoke(searchItems, { q, hobby, size: this.phone() ? 6 : 12 })
          .then((p) => {
            if (!fresh()) return;
            this.items.set(p.content);
            this.total.set(p.totalElements);
          })
          .catch(() => fresh() && this.items.set([])),
    ]).finally(() => fresh() && this.loading.set(false));
  }

  protected fetchItems(append: boolean): void {
    const q = this.q()?.trim();
    if (!q) return;
    this.page = append ? this.page + 1 : this.restorePage;
    this.restorePage = 0;
    this.loading.set(true);
    const hobby = this.filter.hobby() ?? undefined;
    const get = (page: number) => this.api.invoke(searchItems, { q, hobby, page, size: 24 });
    (append ? get(this.page) : pagesUpTo(this.page, get))
      .then((page) => {
        this.items.set(append ? [...this.items(), ...page.content] : page.content);
        this.total.set(page.totalElements);
      })
      .catch(() => this.items.set([]))
      .finally(() => this.loading.set(false));
  }
}
