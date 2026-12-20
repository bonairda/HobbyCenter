import { keepList, pagesUpTo } from '../../core/navigation/back.service';
import { Component, effect, inject, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { TranslocoDirective } from '@jsverse/transloco';
import { HobbyChips, hobbyFilter } from '../../shared/hobby-filter';
import { Api } from '../../api/api';
import { countMyProposalsByHobby } from '../../api/fn/items-controller/count-my-proposals-by-hobby';
import { HobbyCount } from '../../api/models/hobby-count';
import { listMyProposals } from '../../api/fn/items-controller/list-my-proposals';
import { ItemCardView } from '../../api/models/item-card-view';
import { ItemCard } from '../../shared/item-card';
import { SkeletonGrid, EmptyState } from '../../shared/states';

/** Items propuestos por el usuario y su estado de revisión (/proposals). */
@Component({
  selector: 'hc-my-proposals',
  imports: [
    HobbyChips,
    SkeletonGrid,
    EmptyState,
    MatButtonModule,
    RouterLink,
    TranslocoDirective,
    ItemCard,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('proposals.title') }}</h1>
      <p class="lead">{{ t('proposals.lead') }}</p>
      <hc-hobby-chips [filter]="filter" />
      @if (!loaded()) {
        <hc-skeleton-grid [count]="6" />
      } @else if (items().length === 0) {
        <hc-empty-state
          icon="add_circle"
          [title]="t('proposals.empty')"
          [text]="t('proposals.emptyText')"
        >
          <a mat-flat-button routerLink="/add">{{ t('proposals.new') }}</a>
        </hc-empty-state>
      }
      <div class="grid">
        @for (item of items(); track item.id) {
          <hc-item-card [item]="item" [showStatus]="true" [quickTrack]="false" />
        }
      </div>
      @if (items().length < total()) {
        <div class="more">
          <button mat-stroked-button (click)="load(page + 1)">{{ t('catalog.more') }}</button>
        </div>
      }
    </ng-container>
  `,
  styles: `
    .lead {
      color: var(--mat-sys-on-surface-variant);
      margin: -8px 0 24px;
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
  `,
})
export class MyProposals {
  private readonly api = inject(Api);
  protected readonly items = signal<ItemCardView[]>([]);
  protected readonly total = signal(0);
  protected readonly loaded = signal(false);
  protected page = 0;
  private readonly counts = signal<HobbyCount[] | null>(null);
  /** Las de un hobby cada vez (ADR-192). */
  protected readonly filter = hobbyFilter({ remember: 'mine', counts: this.counts });

  constructor() {
    keepList(
      'proposals',
      { items: this.items, total: this.total, loaded: this.loaded },
      { read: () => this.page, restore: (p) => (this.page = p) },
    );
    let first = this.page;
    this.api
      .invoke(countMyProposalsByHobby)
      .then((c) => {
        this.counts.set(c);
        if (!c.length) this.loaded.set(true);
      })
      .catch(() => this.loaded.set(true));
    effect(() => {
      if (!this.filter.hobby()) return;
      untracked(() => this.load(first, true));
      first = 0;
    });
  }

  protected load(page: number, all = page === 0): void {
    const hobby = this.filter.hobby() ?? undefined;
    const get = (n: number) => this.api.invoke(listMyProposals, { hobby, page: n, size: 24 });
    (all ? pagesUpTo(page, get) : get(page)).then((p) => {
      // Se ha elegido otro hobby mientras llegaba
      if (hobby !== (this.filter.hobby() ?? undefined)) return;
      this.page = page;
      this.items.set(all ? p.content : [...this.items(), ...p.content]);
      this.total.set(p.totalElements);
      this.loaded.set(true);
    });
  }
}
