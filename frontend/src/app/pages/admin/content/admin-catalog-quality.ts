import { keepSignals } from '../../../core/navigation/back.service';
import { pageTop } from '../../../shared/page-top';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { NgTemplateOutlet, PercentPipe } from '@angular/common';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorIntl, MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { LanguageService } from '../../../core/i18n/language.service';
import { PaginatorIntl } from '../../../core/i18n/paginator-intl';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTabsModule } from '@angular/material/tabs';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { HobbyChips, hobbyFilter } from '../../../shared/hobby-filter';
import { Api } from '../../../api/api';
import { dismissDuplicateItems } from '../../../api/fn/catalog-quality-controller/dismiss-duplicate-items';
import { listDuplicateItems } from '../../../api/fn/catalog-quality-controller/list-duplicate-items';
import { countIncompleteItems } from '../../../api/fn/catalog-quality-controller/count-incomplete-items';
import { IncompleteCountsView } from '../../../api/models/incomplete-counts-view';
import { listIncompleteItems } from '../../../api/fn/catalog-quality-controller/list-incomplete-items';
import { countDuplicatesByHobby } from '../../../api/fn/catalog-quality-controller/count-duplicates-by-hobby';
import { countIncompleteByHobby } from '../../../api/fn/catalog-quality-controller/count-incomplete-by-hobby';
import { listItemProposers } from '../../../api/fn/reports-controller/list-item-proposers';
import { PendingCountView } from '../../../api/models/pending-count-view';
import { mergeItem } from '../../../api/fn/admin-items-controller/merge-item';
import { DuplicatePairView } from '../../../api/models/duplicate-pair-view';
import { IncompleteItemView } from '../../../api/models/incomplete-item-view';
import { ItemCardView } from '../../../api/models/item-card-view';
import { problemKey } from '../../../core/errors/problem';
import { Dialogs } from '../../../shared/dialogs';
import { distinction } from '../../../shared/distinction';
import { EmptyState, SkeletonGrid } from '../../../shared/states';

type Missing = 'COVER' | 'ATTRIBUTES' | 'RELEASE_DATE' | 'DESCRIPTION';
type Priority = 'HIGH' | 'MEDIUM' | 'LOW';
type Tab = 'incomplete' | 'duplicates';

/**
 * Calidad del catálogo (/admin/catalog-quality?tab=&hobby=&section=, ADR-082): items publicados a los
 * que les falta portada, descripción o atributos obligatorios, y posibles duplicados del mismo
 * tipo para fusionarlos o marcarlos como distintos. El hobby y la pestaña viven en la URL.
 */
@Component({
  selector: 'hc-admin-catalog-quality',
  imports: [
    HobbyChips,
    NgTemplateOutlet,
    PercentPipe,
    RouterLink,
    MatButtonModule,
    MatChipsModule,
    MatIconModule,
    MatPaginatorModule,
    MatTabsModule,
    TranslocoDirective,
    EmptyState,
    SkeletonGrid,
  ],
  providers: [{ provide: MatPaginatorIntl, useClass: PaginatorIntl }],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.quality.title') }}</h1>
      <p class="lead">{{ t('admin.quality.lead') }}</p>

      <hc-hobby-chips [filter]="filter" />

      <div class="filters">
        @if (tab() !== 'duplicates') {
          <div class="by">
            <span>{{ t('admin.quality.priorityFilter') }}</span>
            <mat-chip-listbox
              [attr.aria-label]="t('admin.quality.priorityFilter')"
              [value]="priority()"
              (change)="priority.set($event.value ?? null); loadIncomplete(0)"
            >
              @for (p of priorities; track p.value) {
                <mat-chip-option [value]="p.value"
                  >{{ t('admin.quality.priority.' + p.value) }} ({{
                    counts()?.[p.count] ?? 0
                  }})</mat-chip-option
                >
              }
            </mat-chip-listbox>
          </div>
          <div class="by">
            <span>{{ t('admin.quality.missingFilter') }}</span>
            <mat-chip-listbox
              [attr.aria-label]="t('admin.quality.missingFilter')"
              [value]="missing()"
              (change)="missing.set($event.value ?? null); loadIncomplete(0)"
            >
              @for (m of missingKinds; track m.value) {
                <mat-chip-option [value]="m.value"
                  >{{ t('admin.quality.missing.' + m.value) }} ({{
                    counts()?.[m.count] ?? 0
                  }})</mat-chip-option
                >
              }
            </mat-chip-listbox>
          </div>
        }
      </div>

      <mat-tab-group
        [selectedIndex]="tab() === 'duplicates' ? 1 : 0"
        (selectedIndexChange)="go({ tab: $event === 1 ? 'duplicates' : null })"
        mat-stretch-tabs="false"
      >
        <mat-tab [label]="t('admin.quality.incompleteTab')">
          @if (loading() && !incomplete().length) {
            <hc-skeleton-grid [count]="4" layout="list" />
          } @else if (!incomplete().length) {
            <hc-empty-state icon="task_alt" [title]="t('admin.quality.noIncomplete')" />
          } @else {
            <p class="count">{{ t('admin.quality.incompleteCount', { count: total() }) }}</p>
            <ul class="rows">
              @for (r of incomplete(); track r.item.id) {
                <li>
                  <span class="cover">
                    @if (r.item.coverUrl) {
                      <img [src]="r.item.coverUrl" alt="" loading="lazy" />
                    } @else {
                      <mat-icon>hide_image</mat-icon>
                    }
                  </span>
                  <div class="info">
                    <a [routerLink]="['/h', r.item.hobby, 'items', r.item.id]">{{
                      r.item.title
                    }}</a>
                    <small>{{ r.item.contentTypeName }}</small>
                    <div class="tags">
                      <span class="tag" [class]="r.priority.toLowerCase()">{{
                        t('admin.quality.priority.' + r.priority)
                      }}</span>
                      @if (r.missingCover) {
                        <span class="tag">{{ t('admin.quality.missing.COVER') }}</span>
                      }
                      @for (a of r.missingAttributes; track a) {
                        <span class="tag">{{ t('admin.quality.without', { name: a }) }}</span>
                      }
                      @if (r.missingReleaseDate) {
                        <span class="tag">{{ t('admin.quality.missing.RELEASE_DATE') }}</span>
                      }
                      @if (r.missingDescription) {
                        <span class="tag">{{ t('admin.quality.missing.DESCRIPTION') }}</span>
                      }
                    </div>
                  </div>
                  <a
                    mat-stroked-button
                    [routerLink]="['/h', r.item.hobby, 'items', r.item.id, 'edit']"
                  >
                    <mat-icon>edit</mat-icon>{{ t('admin.quality.complete') }}
                  </a>
                </li>
              }
            </ul>
            <mat-paginator
              [length]="total()"
              [pageIndex]="page()"
              [pageSize]="pageSize"
              [hidePageSize]="true"
              (page)="onPage($event)"
            />
          }
        </mat-tab>

        <mat-tab [label]="t('admin.quality.duplicatesTab')">
          @if (loading() && !pairs().length) {
            <hc-skeleton-grid [count]="3" layout="list" />
          } @else if (!pairs().length) {
            <hc-empty-state
              [icon]="pending() ? 'hourglass_top' : 'task_alt'"
              [title]="t(pending() ? 'admin.quality.comparing' : 'admin.quality.noDuplicates')"
            />
            <ng-container *ngTemplateOutlet="comparing"></ng-container>
          } @else {
            <p class="count">
              <strong>{{ t('admin.quality.duplicatesCount', { count: pairsTotal() }) }}</strong>
              {{ t('admin.quality.duplicatesLead') }}
            </p>
            <ng-container *ngTemplateOutlet="comparing"></ng-container>
            @for (p of pairs(); track p.item.id + p.other.id) {
              <section class="pair" [attr.aria-label]="p.item.title + ' / ' + p.other.title">
                <div class="side">
                  <ng-container
                    *ngTemplateOutlet="side; context: { $implicit: p.item }"
                  ></ng-container>
                  <button mat-button (click)="merge(p.other, p.item)">
                    <mat-icon>call_merge</mat-icon>{{ t('admin.quality.keepThis') }}
                  </button>
                </div>
                <div class="middle">
                  <span class="score">{{
                    p.similarity | percent: undefined : language.current()
                  }}</span>
                  <!-- Por qué se proponen (ADR-235) -->
                  <p class="why">
                    @if (p.same.length) {
                      <span
                        ><mat-icon inline>check</mat-icon
                        >{{ t('admin.quality.same', { what: p.same.join(', ') }) }}</span
                      >
                    }
                    @if (p.different.length) {
                      <span
                        ><mat-icon inline>close</mat-icon
                        >{{ t('admin.quality.different', { what: p.different.join(', ') }) }}</span
                      >
                    }
                  </p>
                  <button mat-stroked-button (click)="dismiss(p)">
                    {{ t('admin.quality.notSame') }}
                  </button>
                </div>
                <div class="side">
                  <ng-container
                    *ngTemplateOutlet="side; context: { $implicit: p.other }"
                  ></ng-container>
                  <button mat-button (click)="merge(p.item, p.other)">
                    <mat-icon>call_merge</mat-icon>{{ t('admin.quality.keepThis') }}
                  </button>
                </div>
              </section>
            }
            @if (pairs().length < pairsTotal()) {
              <div class="more">
                <button mat-stroked-button (click)="loadDuplicates(true)" [disabled]="loading()">
                  {{ t('catalog.more') }} ({{ pairs().length }}/{{ pairsTotal() }})
                </button>
              </div>
            }
          }
        </mat-tab>
      </mat-tab-group>

      <ng-template #comparing>
        @if (pending()) {
          <p class="comparing" role="status">
            <mat-icon inline>hourglass_top</mat-icon>
            {{ t('admin.quality.pending', { count: pending() }) }}
            <button mat-button type="button" (click)="loadDuplicates(false)" [disabled]="loading()">
              {{ t('common.refresh') }}
            </button>
          </p>
        }
      </ng-template>

      <ng-template #side let-item>
        <span class="cover big">
          @if (item.coverUrl) {
            <img [src]="item.coverUrl" alt="" loading="lazy" />
          } @else {
            <mat-icon>image</mat-icon>
          }
        </span>
        <a class="name" [routerLink]="['/h', item.hobby, 'items', item.id]" target="_blank">{{
          item.title
        }}</a>
        <small>
          {{ item.contentTypeName }}{{ distinction(item) ? ' · ' + distinction(item) : '' }}
          @if (authors()[item.id]; as who) {
            · {{ t('admin.pending.by') }} &#64;{{ who }}
          }
        </small>
      </ng-template>
    </ng-container>
  `,
  styles: `
    .lead,
    .count {
      color: var(--mat-sys-on-surface-variant);
    }
    .filters {
      display: flex;
      flex-wrap: wrap;
      gap: 12px 16px;
      align-items: center;
      margin-bottom: 8px;
    }
    .count {
      margin: 16px 0 8px;
    }
    .comparing {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 4px 8px;
      color: var(--mat-sys-on-surface-variant);
    }
    .rows {
      list-style: none;
      margin: 0;
      padding: 0;
      li {
        display: flex;
        align-items: center;
        gap: 12px;
        padding: 10px 0;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
      }
    }
    .cover {
      flex: none;
      width: 42px;
      height: 56px;
      border-radius: var(--hc-radius-sm);
      overflow: hidden;
      display: grid;
      place-items: center;
      background: var(--mat-sys-surface-container);
      color: var(--mat-sys-on-surface-variant);
      img {
        width: 100%;
        height: 100%;
        object-fit: contain;
      }
      &.big {
        width: 96px;
        height: 128px;
      }
    }
    .info {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
      gap: 2px;
      small {
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .tags {
      display: flex;
      flex-wrap: wrap;
      gap: 4px;
    }
    .tag {
      font: var(--mat-sys-label-small);
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-surface-container-highest);
      color: var(--mat-sys-on-surface-variant);
    }
    .tag.high {
      background: var(--mat-sys-error-container);
      color: var(--mat-sys-on-error-container);
    }
    .tag.medium {
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
    }
    .by {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 4px 8px;
      span {
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .pair {
      display: grid;
      grid-template-columns: 1fr auto 1fr;
      gap: 12px;
      align-items: center;
      padding: 16px;
      margin-bottom: 12px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
    }
    .side {
      display: flex;
      flex-direction: column;
      align-items: center;
      text-align: center;
      gap: 4px;
      small {
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .name {
      font: var(--mat-sys-title-small);
    }
    .middle {
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 8px;
    }
    .score {
      font: var(--mat-sys-headline-small);
      color: var(--mat-sys-tertiary);
    }
    .why {
      display: grid;
      gap: 4px;
      margin: 0;
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .more {
      display: flex;
      justify-content: center;
      margin: 16px 0;
    }
    @media (max-width: 599px) {
      .pair {
        grid-template-columns: 1fr;
      }
    }
  `,
})
export class AdminCatalogQuality {
  protected readonly distinction = distinction;
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);

  readonly tab = input<Tab | undefined>();
  /** Hobby (y juego, en las cartas): siempre uno (ADR-192). */
  protected readonly language = inject(LanguageService);
  private readonly tallies = signal<Partial<Record<Tab, PendingCountView[]>>>({});
  protected readonly filter = hobbyFilter({
    remember: 'admin',
    counts: computed(() => this.tallies()[this.tab() ?? 'incomplete'] ?? null),
    all: true,
    sections: true,
  });
  protected readonly authors = signal<Record<string, string>>({});

  protected readonly missingKinds: { value: Missing; count: keyof IncompleteCountsView }[] = [
    { value: 'COVER', count: 'cover' },
    { value: 'ATTRIBUTES', count: 'attributes' },
    { value: 'RELEASE_DATE', count: 'releaseDate' },
    { value: 'DESCRIPTION', count: 'description' },
  ];
  /** Alta: portada o datos obligatorios; media: fecha; baja: solo la descripción (ADR-150). */
  protected readonly priorities: { value: Priority; count: keyof IncompleteCountsView }[] = [
    { value: 'HIGH', count: 'high' },
    { value: 'MEDIUM', count: 'medium' },
    { value: 'LOW', count: 'low' },
  ];
  protected readonly counts = signal<IncompleteCountsView | null>(null);
  protected readonly priority = signal<Priority | null>(null);
  protected readonly pageSize = 24;
  protected readonly missing = signal<Missing | null>(null);
  protected readonly incomplete = signal<IncompleteItemView[]>([]);
  protected readonly total = signal(0);
  protected readonly page = signal(0);
  protected readonly pairs = signal<DuplicatePairView[]>([]);
  protected readonly pairsTotal = signal(0);
  /** Items que aún no se han comparado con los demás (se hace en segundo plano). */
  protected readonly pending = signal(0);
  protected readonly loading = signal(false);

  constructor() {
    effect(() => {
      const tab = this.tab() ?? 'incomplete';
      if (!untracked(this.tallies)[tab]) untracked(() => this.recount(tab));
    });
    keepSignals('quality', { missing: this.missing, priority: this.priority, page: this.page });
    let restored = this.page();
    effect(() => {
      const tab = this.tab();
      this.filter.section();
      if (!this.filter.hobby()) return;
      untracked(() =>
        tab === 'duplicates' ? this.loadDuplicates(false) : this.loadIncomplete(restored),
      );
      restored = 0;
    });
  }

  private recount(tab: Tab): void {
    const set = (list: PendingCountView[]) => this.tallies.update((m) => ({ ...m, [tab]: list }));
    this.api
      .invoke(tab === 'duplicates' ? countDuplicatesByHobby : countIncompleteByHobby)
      .then(set)
      .catch(() => set([]));
  }

  protected go(params: { tab?: Tab | null }): void {
    void this.router.navigate([], { queryParams: params, queryParamsHandling: 'merge' });
  }

  protected onPage(e: PageEvent): void {
    this.loadIncomplete(e.pageIndex, true);
  }

  private scope(): { hobby: string; section?: string } {
    return { hobby: this.filter.hobby() ?? '', section: this.filter.section() };
  }

  loadIncomplete(page: number, turning = false): void {
    const scope = this.scope();
    this.loading.set(true);
    this.page.set(page);
    this.api
      .invoke(countIncompleteItems, scope)
      .then((c) => this.counts.set(c))
      .catch(() => this.counts.set(null));
    this.api
      .invoke(listIncompleteItems, {
        ...scope,
        missing: this.missing() ?? undefined,
        priority: this.priority() ?? undefined,
        page,
        size: this.pageSize,
      })
      .then((p) => {
        this.incomplete.set(p.content);
        this.total.set(p.totalElements);
        if (turning) pageTop();
      })
      .catch((e) => this.error(e))
      .finally(() => this.loading.set(false));
  }

  loadDuplicates(append: boolean): void {
    const scope = this.scope();
    if (!append) this.pairs.set([]);
    this.loading.set(true);
    this.api
      .invoke(listDuplicateItems, {
        ...scope,
        limit: 20,
        offset: append ? this.pairs().length : 0,
      })
      .then((d) => {
        // Se ha elegido otro hobby mientras llegaba
        if (scope.hobby !== this.filter.hobby() || scope.section !== this.filter.section()) return;
        this.pairs.set(append ? [...this.pairs(), ...d.pairs] : d.pairs);
        this.pairsTotal.set(append && !d.pairs.length ? this.pairs().length : d.total);
        this.pending.set(d.pending);
        const ids = d.pairs.flatMap((p) => [p.item.id, p.other.id]);
        if (ids.length)
          this.api
            .invoke(listItemProposers, { ids })
            .then((list) =>
              this.authors.update((m) => ({
                ...m,
                ...Object.fromEntries(list.map((a) => [a.itemId, a.username])),
              })),
            )
            .catch(() => undefined);
      })
      .catch((e) => this.error(e))
      .finally(() => this.loading.set(false));
  }

  /** Quita parejas ya resueltas sin volver a pedir la lista. */
  private drop(solved: (p: DuplicatePairView) => boolean): void {
    const left = this.pairs().filter((p) => !solved(p));
    this.pairsTotal.update((n) => n - (this.pairs().length - left.length));
    this.pairs.set(left);
    this.recount('duplicates');
    if (!left.length && this.pairsTotal() > 0) this.loadDuplicates(false);
  }

  /** Fusiona {@code from} en {@code into}: se queda {@code into}. */
  protected async merge(from: ItemCardView, into: ItemCardView): Promise<void> {
    const ok = await this.dialogs.confirm(
      this.i18n.translate('moderation.mergeConfirm', { title: from.title, target: into.title }),
    );
    if (!ok) return;
    this.api
      .invoke(mergeItem, { id: from.id, body: { targetId: into.id } })
      .then(() => {
        this.snack.open(this.i18n.translate('moderation.merged'), undefined, { duration: 3000 });
        this.drop((p) => p.item.id === from.id || p.other.id === from.id);
      })
      .catch((e) => this.error(e));
  }

  protected dismiss(pair: DuplicatePairView): void {
    this.api
      .invoke(dismissDuplicateItems, { body: { itemId: pair.item.id, otherId: pair.other.id } })
      .then(() => this.drop((p) => p === pair))
      .catch((e) => this.error(e));
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
