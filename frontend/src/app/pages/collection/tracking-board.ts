import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CdkDragDrop, DragDropModule } from '@angular/cdk/drag-drop';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listMyItems } from '../../api/fn/collection-controller/list-my-items';
import { listTrackingStates } from '../../api/fn/collection-controller/list-tracking-states';
import { patchMyItem } from '../../api/fn/collection-controller/patch-my-item';
import { TrackingStateView } from '../../api/models/tracking-state-view';
import { UserItemView } from '../../api/models/user-item-view';
import { LanguageService } from '../../core/i18n/language.service';
import { problemKey } from '../../core/errors/problem';

/** Seguimiento (/h/:hobby/tracking): una columna por estado; se cambia arrastrando. */
import { SkeletonGrid } from '../../shared/states';
@Component({
  selector: 'hc-tracking-board',
  imports: [SkeletonGrid, RouterLink, DragDropModule, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('tracking.title') }}</h1>
      <p class="lead">{{ t('tracking.lead') }}</p>
      @if (loading()) {
        <hc-skeleton-grid [count]="4" layout="list" />
      }
      <div class="board" cdkDropListGroup>
        @for (col of columns(); track col.state.code) {
          <section class="column">
            <h2>
              {{ col.state.label }} <span class="count">{{ col.items.length }}</span>
            </h2>
            <div
              class="list"
              cdkDropList
              [cdkDropListData]="col.state.code"
              (cdkDropListDropped)="drop($event)"
            >
              @for (u of col.items; track u.itemId) {
                <a
                  class="card"
                  cdkDrag
                  [cdkDragData]="u"
                  [routerLink]="['/h', hobby(), 'items', u.itemId]"
                >
                  @if (u.item?.coverUrl) {
                    <img [src]="u.item!.coverUrl" alt="" />
                  } @else {
                    <mat-icon>{{ u.item?.contentTypeIcon || 'category' }}</mat-icon>
                  }
                  <span class="title">{{ u.item?.title }}</span>
                  @if (u.progress['percent'] != null) {
                    <span class="progress">{{ u.progress['percent'] }}%</span>
                  }
                </a>
              } @empty {
                <p class="empty">{{ t('tracking.empty') }}</p>
              }
            </div>
          </section>
        }
      </div>
    </ng-container>
  `,
  styles: `
    .lead {
      color: var(--mat-sys-on-surface-variant);
      margin: -8px 0 16px;
    }
    .board {
      display: flex;
      gap: 12px;
      overflow-x: auto;
      align-items: flex-start;
      padding-bottom: 8px;
    }
    .column {
      flex: 0 0 240px;
      background: var(--mat-sys-surface-container-low);
      border-radius: var(--hc-radius);
      padding: 8px;
    }
    h2 {
      font: var(--mat-sys-title-small);
      margin: 4px 8px 8px;
      display: flex;
      justify-content: space-between;
    }
    .count {
      color: var(--mat-sys-on-surface-variant);
    }
    .list {
      min-height: 80px;
      display: flex;
      flex-direction: column;
      gap: 8px;
    }
    .card {
      display: flex;
      align-items: center;
      gap: 8px;
      padding: 8px;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface);
      border: 1px solid var(--mat-sys-outline-variant);
      text-decoration: none;
      color: inherit;
      cursor: grab;
      img {
        width: 32px;
        height: 42px;
        object-fit: cover;
        border-radius: var(--hc-radius-sm);
      }
    }
    .title {
      flex: 1;
      font: var(--mat-sys-body-medium);
    }
    .progress {
      font: var(--mat-sys-label-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .empty {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
      text-align: center;
      margin: 16px 0;
    }
    .cdk-drag-preview {
      box-shadow: var(--mat-sys-level3);
    }
    .cdk-drag-placeholder {
      opacity: 0.4;
    }
  `,
})
export class TrackingBoard {
  private readonly api = inject(Api);
  private readonly language = inject(LanguageService);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);

  readonly hobby = input.required<string>();
  protected readonly states = signal<TrackingStateView[]>([]);
  protected readonly items = signal<UserItemView[]>([]);
  protected readonly loading = signal(false);
  protected readonly columns = computed(() =>
    this.states().map((state) => ({
      state,
      items: this.items().filter((u) => u.trackingStatus === state.code),
    })),
  );

  constructor() {
    effect(() => {
      const slug = this.hobby();
      this.language.current();
      untracked(() => {
        this.loading.set(true);
        Promise.all([this.api.invoke(listTrackingStates, { slug }), this.allItems(slug)])
          .then(([states, items]) => {
            this.states.set(states);
            this.items.set(items);
          })
          .finally(() => this.loading.set(false));
      });
    });
  }

  /** Todo lo que está en seguimiento (páginas de 100, hasta 5000 items). */
  private async allItems(slug: string): Promise<UserItemView[]> {
    const first = await this.api.invoke(listMyItems, {
      hobby: slug,
      status: 'ANY',
      sort: 'updated',
      size: 100,
    });
    const pages = Math.min(first.totalPages, 50);
    const rest = await Promise.all(
      Array.from({ length: Math.max(0, pages - 1) }, (_, i) =>
        this.api.invoke(listMyItems, {
          hobby: slug,
          status: 'ANY',
          sort: 'updated',
          size: 100,
          page: i + 1,
        }),
      ),
    );
    return [...first.content, ...rest.flatMap((p) => p.content)];
  }

  protected drop(event: CdkDragDrop<string>): void {
    const moved = event.item.data as UserItemView;
    const status = event.container.data;
    if (moved.trackingStatus === status) return;
    const previous = this.items();
    this.items.set(
      previous.map((u) => (u.itemId === moved.itemId ? { ...u, trackingStatus: status } : u)),
    );
    this.api
      .invoke(patchMyItem, { itemId: moved.itemId, body: { trackingStatus: status } })
      .then((saved) =>
        this.items.update((all) => all.map((u) => (u.itemId === saved.itemId ? saved : u))),
      )
      .catch((e) => {
        this.items.set(previous);
        this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 });
      });
  }
}
