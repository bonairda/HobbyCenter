import { keepList, pagesUpTo } from '../../core/navigation/back.service';
import { Component, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listMyProposals } from '../../api/fn/items-controller/list-my-proposals';
import { ItemCardView } from '../../api/models/item-card-view';
import { ItemCard } from '../../shared/item-card';

/** Items propuestos por el usuario y su estado de revisión (/proposals). */
import { SkeletonGrid, EmptyState } from '../../shared/states';
@Component({
  selector: 'hc-my-proposals',
  imports: [SkeletonGrid, EmptyState, MatButtonModule, TranslocoDirective, ItemCard],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('proposals.title') }}</h1>
      <p class="lead">{{ t('proposals.lead') }}</p>
      @if (!loaded()) {
        <hc-skeleton-grid [count]="6" />
      } @else if (items().length === 0) {
        <hc-empty-state
          icon="add_circle"
          [title]="t('proposals.empty')"
          [text]="t('proposals.emptyText')"
        />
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
    .more {
      display: flex;
      justify-content: center;
      margin: 24px 0;
    }
  `,
})
export class MyProposals implements OnInit {
  private readonly api = inject(Api);
  protected readonly items = signal<ItemCardView[]>([]);
  protected readonly total = signal(0);
  protected readonly loaded = signal(false);
  protected page = 0;

  constructor() {
    keepList(
      'proposals',
      { items: this.items, total: this.total, loaded: this.loaded },
      { read: () => this.page, restore: (p) => (this.page = p) },
    );
  }

  ngOnInit(): void {
    this.load(this.page, true);
  }

  protected load(page: number, all = page === 0): void {
    const get = (n: number) => this.api.invoke(listMyProposals, { page: n, size: 24 });
    (all ? pagesUpTo(page, get) : get(page)).then((p) => {
      this.page = page;
      this.items.set(all ? p.content : [...this.items(), ...p.content]);
      this.total.set(p.totalElements);
      this.loaded.set(true);
    });
  }
}
