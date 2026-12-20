import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CdkDragDrop, DragDropModule } from '@angular/cdk/drag-drop';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listMyItems } from '../../api/fn/collection-controller/list-my-items';
import { listTrackingStates } from '../../api/fn/collection-controller/list-tracking-states';
import { saveMyItemProgress } from '../../api/fn/collection-controller/save-my-item-progress';
import { patchMyItem } from '../../api/fn/collection-controller/patch-my-item';
import { TrackingStateView } from '../../api/models/tracking-state-view';
import { UserItemView } from '../../api/models/user-item-view';
import { LanguageService } from '../../core/i18n/language.service';
import { problemKey } from '../../core/errors/problem';

/** Seguimiento (/h/:hobby/tracking): una columna por estado; se cambia arrastrando. */
import { SkeletonGrid } from '../../shared/states';
@Component({
  selector: 'hc-tracking-board',
  imports: [
    SkeletonGrid,
    RouterLink,
    MatButtonModule,
    DragDropModule,
    MatIconModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('tracking.title') }}</h1>
      <p class="lead">{{ t('tracking.lead') }}</p>
      <a mat-stroked-button class="bring" [routerLink]="['/h', hobby(), 'collection', 'import']">
        <mat-icon>cloud_download</mat-icon>{{ t('tracking.import') }}
      </a>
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
                  [cdkDragStartDelay]="{ touch: 300, mouse: 0 }"
                  [cdkDragData]="u"
                  [routerLink]="['/h', hobby(), 'items', u.itemId]"
                >
                  @if (u.item?.coverUrl) {
                    <img [src]="u.item!.coverUrl" alt="" />
                  } @else {
                    <mat-icon>{{ u.item?.contentTypeIcon || 'category' }}</mat-icon>
                  }
                  <span class="title">{{ u.item?.title }}</span>
                  @if (u.units[0]; as unit) {
                    @let value = reached(u);
                    <span class="progress"
                      >{{ value }}{{ unit.total ? '/' + unit.total : '' }}</span
                    >
                    @if (!unit.total || value < unit.total) {
                      <button
                        mat-icon-button
                        class="more"
                        [disabled]="advancing() === u.itemId"
                        (click)="advance($event, u)"
                        [attr.aria-label]="
                          t('tracking.advance', { label: unit.label, title: u.item?.title })
                        "
                      >
                        <mat-icon>add</mat-icon>
                      </button>
                    }
                  } @else if (u.progress['percent'] != null) {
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
    .bring {
      margin-bottom: 16px;
    }
    .board {
      display: flex;
      gap: 12px;
      overflow-x: auto;
      align-items: flex-start;
      padding-bottom: 8px;
    }
    .column {
      /* Caben todos los estados a lo ancho; en el móvil se desplaza de lado */
      flex: 1 0 190px;
      min-width: 0;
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
        object-fit: contain;
        border-radius: var(--hc-radius-sm);
      }
    }
    .title {
      flex: 1;
      min-width: 0;
      overflow-wrap: anywhere;
      font: var(--mat-sys-body-medium);
    }
    .progress {
      font: var(--mat-sys-label-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .more {
      margin: -8px -8px -8px -4px;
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
  private readonly sections = inject(HobbySections);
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
      this.sections.current(slug);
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
    const section = this.sections.current(slug)?.code;
    const first = await this.api.invoke(listMyItems, {
      hobby: slug,
      section,
      status: 'ANY',
      sort: 'updated',
      size: 100,
    });
    const pages = Math.min(first.totalPages, 50);
    const rest = await Promise.all(
      Array.from({ length: Math.max(0, pages - 1) }, (_, i) =>
        this.api.invoke(listMyItems, {
          hobby: slug,
          section,
          status: 'ANY',
          sort: 'updated',
          size: 100,
          page: i + 1,
        }),
      ),
    );
    return [...first.content, ...rest.flatMap((p) => p.content)];
  }

  protected readonly advancing = signal<string | null>(null);

  protected reached(u: UserItemView): number {
    return Number(u.progress[u.units[0].key] ?? 0);
  }

  /** Un episodio o capítulo más, sin salir del tablero (la tarjeta es un enlace). */
  protected advance(event: Event, u: UserItemView): void {
    event.preventDefault();
    event.stopPropagation();
    this.advancing.set(u.itemId);
    this.api
      .invoke(saveMyItemProgress, {
        itemId: u.itemId,
        body: { unit: u.units[0].key, value: this.reached(u) + 1 },
      })
      .then((saved) =>
        this.items.update((all) => all.map((x) => (x.itemId === saved.itemId ? saved : x))),
      )
      .catch((e) =>
        this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 }),
      )
      .finally(() => this.advancing.set(null));
  }

  protected drop(event: CdkDragDrop<string>): void {
    this.move(event.item.data as UserItemView, event.container.data);
  }

  /** @param undone se está deshaciendo: no se vuelve a ofrecer */
  private move(moved: UserItemView, status: string, undone = false): void {
    if (moved.trackingStatus === status) return;
    const previous = this.items();
    this.items.set(
      previous.map((u) => (u.itemId === moved.itemId ? { ...u, trackingStatus: status } : u)),
    );
    this.api
      .invoke(patchMyItem, { itemId: moved.itemId, body: { trackingStatus: status } })
      .then((saved) => {
        this.items.update((all) => all.map((u) => (u.itemId === saved.itemId ? saved : u)));
        if (undone) return;
        const label = this.states().find((s) => s.code === status)?.label ?? status;
        this.snack
          .open(
            this.transloco.translate('tracking.moved', { title: moved.item?.title, status: label }),
            this.transloco.translate('common.undo'),
            { duration: 6000 },
          )
          .onAction()
          .subscribe(() => this.move(saved, moved.trackingStatus!, true));
      })
      .catch((e) => {
        this.items.set(previous);
        this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 });
      });
  }
}
