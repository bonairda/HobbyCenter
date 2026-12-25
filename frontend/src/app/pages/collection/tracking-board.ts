import { SmallImage } from '../../shared/small-image';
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
import { achievementsOf, percentOf, reached, remaining } from '../../shared/item-progress';
import { problemKey } from '../../core/errors/problem';

const IN_PROGRESS = ['IN_PROGRESS', 'PLAYING', 'READING', 'WATCHING', 'BUILDING', 'PAINTING'];

/** Seguimiento (/h/:hobby/tracking): una columna por estado; se cambia arrastrando. */
import { EmptyState, SkeletonGrid } from '../../shared/states';
@Component({
  selector: 'hc-tracking-board',
  imports: [
    EmptyState,
    SmallImage,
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
      @if (loading() && !items().length) {
        <hc-skeleton-grid [count]="4" layout="list" />
      } @else if (!items().length) {
        <!-- Sin nada, qué hacer en vez de cinco cajas vacías (ADR-306) -->
        <hc-empty-state
          icon="checklist"
          [title]="t('tracking.emptyTitle')"
          [text]="t('tracking.emptyText')"
        >
          <a mat-flat-button [routerLink]="['/h', hobby(), 'catalog']">{{
            t('shelf.goToCatalog')
          }}</a>
          <a mat-stroked-button [routerLink]="['/h', hobby(), 'collection', 'import']">
            <mat-icon>cloud_download</mat-icon>{{ t('tracking.import') }}
          </a>
        </hc-empty-state>
      } @else {
        <p class="lead">{{ t('tracking.lead') }}</p>
        <a mat-stroked-button class="bring" [routerLink]="['/h', hobby(), 'collection', 'import']">
          <mat-icon>cloud_download</mat-icon>{{ t('tracking.import') }}
        </a>
      }
      <div class="board" cdkDropListGroup [hidden]="!items().length">
        @for (col of columns(); track col.state.code) {
          <section class="column" [style.--hc-column]="color(col.state.code)">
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
                    <img [src]="u.item!.coverUrl | smallImage" alt="" />
                  } @else {
                    <mat-icon>{{ u.item?.contentTypeIcon || 'category' }}</mat-icon>
                  }
                  <span class="text">
                    <span class="title">{{ u.item?.title }}</span>
                    @if (u.units[0]; as unit) {
                      @if (reached(u) || (unit.total && col.state.code !== 'COMPLETED')) {
                        <span class="progress"
                          >{{ unit.label }} {{ reached(u)
                          }}{{ unit.total ? ' / ' + unit.total : '' }}</span
                        >
                      }
                    } @else if (achievements(u); as won) {
                      <span class="progress"
                        >{{ t('progress.achievements') }} {{ won.unlocked }} / {{ won.total }}</span
                      >
                    }
                    @if (percent(u); as value) {
                      <span class="bar" aria-hidden="true"><i [style.width.%]="value"></i></span>
                    }
                  </span>
                  @if (u.units[0]?.parts && remaining(u) !== 0 && col.state.code !== 'COMPLETED') {
                    <button
                      mat-icon-button
                      class="more"
                      [disabled]="advancing() === u.itemId"
                      (click)="advance($event, u)"
                      [attr.aria-label]="
                        t('tracking.advance', {
                          label: u.units[0].label,
                          title: u.item?.title,
                        })
                      "
                    >
                      <mat-icon>add</mat-icon>
                    </button>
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
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(min(200px, 100%), 1fr));
      gap: 12px;
      align-items: start;
      padding-bottom: 8px;
    }
    .column {
      min-width: 0;
      border-top: 3px solid var(--hc-column, var(--mat-sys-outline-variant));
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
    .board[hidden] {
      display: none;
    }
    /* Uno debajo de otro, un estado vacío es solo su título (y sitio para soltar) */
    @media (max-width: 599.98px) {
      .column:not(:has(.card)) {
        .list {
          min-height: 16px;
        }
        .empty {
          display: none;
        }
      }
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
        flex: none;
        width: 54px;
        height: 72px;
        object-fit: contain;
        border-radius: var(--hc-radius-sm);
      }
    }
    .text {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
      gap: 4px;
    }
    .title {
      overflow-wrap: break-word;
      font: var(--mat-sys-title-small);
      display: -webkit-box;
      -webkit-line-clamp: 3;
      -webkit-box-orient: vertical;
      overflow: hidden;
    }
    .bar {
      height: 4px;
      overflow: hidden;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-surface-container-highest);
      i {
        display: block;
        height: 100%;
        background: var(--hc-column, var(--mat-sys-primary));
      }
    }
    @media (max-width: 599.98px) {
      .column {
        flex-basis: 78%;
      }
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

  /** Color de la columna: en marcha, el del hobby; terminado, verde; parado o dejado, apagado. */
  protected color(state: string): string | null {
    if (['COMPLETED', 'FINISHED', 'PAINTED'].includes(state)) return 'var(--hc-done, #4caf7d)';
    if (state === 'ON_HOLD') return '#d9a441';
    if (state === 'DROPPED') return 'var(--mat-sys-outline)';
    return IN_PROGRESS.includes(state) ? 'var(--hc-hobby-text, var(--mat-sys-primary))' : null;
  }

  protected readonly reached = reached;
  protected readonly achievements = achievementsOf;
  protected readonly percent = percentOf;
  protected readonly remaining = remaining;

  /** Un episodio o capítulo más, sin salir del tablero (la tarjeta es un enlace). */
  protected advance(event: Event, u: UserItemView): void {
    event.preventDefault();
    event.stopPropagation();
    this.advancing.set(u.itemId);
    this.api
      .invoke(saveMyItemProgress, {
        itemId: u.itemId,
        body: { unit: u.units[0].key, value: reached(u) + 1 },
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
