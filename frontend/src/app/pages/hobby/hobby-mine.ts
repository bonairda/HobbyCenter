import { SmallImage } from '../../shared/small-image';
import { SavedCopies } from '../../core/network/saved-copies';
import {
  Component,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { AppearanceService } from '../../core/theme/appearance.service';
import { Api } from '../../api/api';
import { getMyItemStats } from '../../api/fn/collection-controller/get-my-item-stats';
import { listMyItems } from '../../api/fn/collection-controller/list-my-items';
import { saveMyItemProgress } from '../../api/fn/collection-controller/save-my-item-progress';
import { patchMyItem } from '../../api/fn/collection-controller/patch-my-item';
import { listMySets } from '../../api/fn/sets-controller/list-my-sets';
import { exploreSets } from '../../api/fn/sets-controller/explore-sets';
import { SetCard } from '../sets/set-card';
import { CollectionStatsView } from '../../api/models/collection-stats-view';
import { SetSummaryView } from '../../api/models/set-summary-view';
import { UserItemView } from '../../api/models/user-item-view';
import { MyItems } from '../../core/collection/my-items.service';
import { QuickState, QuickTracking } from '../../core/collection/quick-tracking.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { CoverPlaceholder } from '../../shared/cover-placeholder';
import { ItemCard } from '../../shared/item-card';
import { achievementsOf, percentOf, reached, remaining } from '../../shared/item-progress';
import { QuickAdd } from '../../shared/quick-add';

/** Los mismos grupos que TrackingStates en el servidor (ADR-132). */
const IN_PROGRESS = ['IN_PROGRESS', 'PLAYING', 'READING', 'WATCHING', 'BUILDING', 'PAINTING'];
const PLANNED = ['PLANNED', 'BACKLOG', 'UNBUILT', 'SEALED'];
/** Cuántas portadas de lo pendiente salen. */
const QUEUE = 12;

/**
 * Lo mío en el inicio de un hobby (ADR-142): mis cifras, por dónde voy, qué toca ahora y lo que
 * tengo a medias. Sin nada apuntado, invita a traerlo de otra web o a empezar por el catálogo.
 */
@Component({
  selector: 'hc-hobby-mine',
  imports: [
    SmallImage,
    SetCard,
    ItemCard,
    QuickAdd,
    CoverPlaceholder,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (stats(); as s) {
        @if (!s.collectionCount && !s.wishlistCount && !s.trackedCount) {
          <section class="start">
            <mat-icon class="big" aria-hidden="true">rocket_launch</mat-icon>
            <div>
              <h2>{{ t('hobbyHome.startTitle') }}</h2>
              <p>{{ t('hobbyHome.startText') }}</p>
            </div>
            <span class="buttons">
              <a mat-flat-button [routerLink]="['/h', hobby(), 'catalog']">
                <mat-icon>grid_view</mat-icon>{{ t('shelf.goToCatalog') }}
              </a>
              @if (has('/scan')) {
                <a mat-stroked-button [routerLink]="['/h', hobby(), 'scan']">
                  <mat-icon>qr_code_scanner</mat-icon>{{ t('scan.title') }}
                </a>
              }
              @if (has('/collection/import')) {
                <a mat-stroked-button [routerLink]="['/h', hobby(), 'collection', 'import']">
                  <mat-icon>cloud_download</mat-icon>{{ t('importHub.bring') }}
                </a>
              }
            </span>
          </section>
          @if (firstSets().length) {
            <!-- Por dónde empezar: sus expansiones o series (ADR-257) -->
            <section aria-labelledby="first-sets-title">
              <div class="title">
                <h2 id="first-sets-title">{{ t('sets.others') }}</h2>
                <a
                  mat-button
                  [routerLink]="['/h', hobby(), 'lists']"
                  [queryParams]="{ tab: 'explore' }"
                  >{{ t('hobbyHome.all') }}</a
                >
              </div>
              <div class="first-sets">
                @for (s of firstSets(); track s.key) {
                  <hc-set-card [set]="s" />
                }
              </div>
            </section>
          }
        } @else if (look.shows('MINE')) {
          <div class="stats">
            @if (has('/collection')) {
              <a [routerLink]="['/h', hobby(), 'collection']">
                <strong>{{ s.collectionCount }}</strong><span>{{
                  t('hobbyHome.inCollection')
                }}</span>
              </a>
            }
            @if (has('/tracking')) {
              <a [routerLink]="['/h', hobby(), 'tracking']">
                <strong>{{ count(s, inProgress) }}</strong><span>{{
                  t('hobbyHome.inProgress')
                }}</span>
              </a>
              <a [routerLink]="['/h', hobby(), 'tracking']">
                <strong>{{ count(s, plannedStates) }}</strong><span>{{
                  t('hobbyHome.planned')
                }}</span>
              </a>
            }
            @if (has('/wishlist')) {
              <a [routerLink]="['/h', hobby(), 'wishlist']">
                <strong>{{ s.wishlistCount }}</strong><span>{{ t('hobbyHome.inWishlist') }}</span>
              </a>
            }
          </div>
        }
      }

      @if ((current().length || planned().length) && look.shows('CONTINUE')) {
        <section aria-labelledby="continue-title">
          <div class="title">
            <h2 id="continue-title">{{ t('hobbyHome.continue') }}</h2>
            @if (planned().length) {
              <button mat-stroked-button type="button" (click)="pick()">
                <mat-icon>casino</mat-icon>{{ t('hobbyHome.next') }}
              </button>
            }
          </div>
          <div aria-live="polite">
            @if (picked(); as p) {
              <a class="picked" [routerLink]="['/h', hobby(), 'items', p.itemId]">
                <span class="cover">
                  @if (p.item?.coverUrl) {
                    <img [src]="p.item!.coverUrl | smallImage" alt="" />
                  } @else {
                    <hc-cover-placeholder [title]="p.item?.title ?? ''" [hobby]="hobby()" />
                  }
                </span>
                <span class="text">
                  <small>{{ t('hobbyHome.nextIs') }}</small>
                  <strong>{{ p.item?.title }}</strong>
                </span>
                <mat-icon aria-hidden="true">chevron_right</mat-icon>
              </a>
            }
          </div>
          <div class="continue">
            @for (u of current(); track u.itemId) {
              <article class="going">
                @if (u.item?.coverUrl; as url) {
                  <img
                    class="glow"
                    [src]="url | smallImage"
                    alt=""
                    aria-hidden="true"
                    loading="lazy"
                  />
                }
                <a class="link" [routerLink]="['/h', hobby(), 'items', u.itemId]">
                  <span class="cover">
                    @if (u.item?.coverUrl) {
                      <img [src]="u.item!.coverUrl | smallImage" alt="" loading="lazy" />
                    } @else {
                      <hc-cover-placeholder [title]="u.item?.title ?? ''" [hobby]="hobby()" />
                    }
                  </span>
                  <span class="text">
                    <strong>{{ u.item?.title }}</strong>
                    @if (achievements(u); as won) {
                      <small
                        >{{ t('progress.achievements') }} {{ won.unlocked }} /
                        {{ won.total }}</small
                      >
                    } @else if (u.units[0]; as unit) {
                      <small
                        >{{ unit.label }} {{ reached(u)
                        }}{{ unit.total ? ' / ' + unit.total : '' }}</small
                      >
                      @if (remaining(u); as left) {
                        <small>{{ t('hobbyHome.left', { count: left }) }}</small>
                      } @else if (unit.total) {
                        <small class="up">{{ t('hobbyHome.upToDate') }}</small>
                      }
                    }
                    @if (percent(u); as value) {
                      <mat-progress-bar
                        [value]="value"
                        [attr.aria-label]="t('hobbyHome.progress', { title: u.item?.title })"
                      />
                    }
                  </span>
                </a>
                <div class="does">
                  @if (u.units[0]?.parts && remaining(u) !== 0) {
                    <button
                      mat-flat-button
                      type="button"
                      [disabled]="advancing() === u.itemId"
                      (click)="advance(u)"
                      [attr.aria-label]="
                        t('hobbyHome.advance', { unit: u.units[0].label, title: u.item?.title })
                      "
                    >
                      <mat-icon>add</mat-icon>{{ u.units[0].label }}
                    </button>
                  } @else if (done(u); as state) {
                    <button
                      mat-flat-button
                      type="button"
                      [disabled]="advancing() === u.itemId"
                      (click)="finish(u, state)"
                      [attr.aria-label]="
                        t('hobbyHome.finish', { state: state.label, title: u.item?.title })
                      "
                    >
                      <mat-icon>{{ state.icon }}</mat-icon>{{ state.label }}
                    </button>
                  }
                  <hc-quick-add
                    menuOnly
                    [itemId]="u.itemId"
                    [hobby]="hobby()"
                    [contentType]="u.item?.contentType"
                    [title]="u.item?.title ?? ''"
                  />
                </div>
              </article>
            } @empty {
              <p class="muted">{{ t('hobbyHome.nothingGoing') }}</p>
            }
          </div>
        </section>
      }

      @if (queue().length && look.shows('QUEUE')) {
        <section aria-labelledby="queue-title">
          <div class="title">
            <h2 id="queue-title">{{ t('hobbyHome.queue') }}</h2>
            <a mat-button [routerLink]="['/h', hobby(), 'tracking']">{{ t('hobbyHome.all') }}</a>
          </div>
          <div class="queue">
            @for (i of queue(); track i.id) {
              <hc-item-card [item]="i" [quickTrack]="true" />
            }
          </div>
        </section>
      }

      @if (sets().length && look.shows('SETS')) {
        <section aria-labelledby="sets-title">
          <div class="title">
            <h2 id="sets-title">{{ t('hobbyHome.sets') }}</h2>
            <a mat-button [routerLink]="['/h', hobby(), 'lists']">{{ t('hobbyHome.all') }}</a>
          </div>
          <div class="continue">
            @for (s of sets(); track s.key) {
              <a class="going link set" [routerLink]="['/h', hobby(), 'lists', s.key]">
                <span class="text">
                  <strong>{{ s.name }}</strong>
                  <small>{{ s.owned }} / {{ s.total }}</small>
                  <mat-progress-bar
                    [value]="setPercent(s)"
                    [attr.aria-label]="t('sets.progressLabel', { name: s.name })"
                  />
                </span>
              </a>
            }
          </div>
        </section>
      }
    </ng-container>
  `,
  styleUrl: './hobby-mine.scss',
})
export class HobbyMine {
  protected readonly look = inject(AppearanceService);
  private readonly api = inject(Api);
  private readonly saved = inject(SavedCopies);
  private readonly navigation = inject(NavigationService);
  private readonly language = inject(LanguageService);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  private readonly tracking = inject(QuickTracking);
  private readonly mine = inject(MyItems);

  readonly hobby = input.required<string>();
  /** Código de la sección elegida (p. ej. un juego de cartas, ADR-124). */
  readonly section = input<string>();
  /** Si tiene ya algo apuntado (sin saberlo aún, no avisa). */
  readonly started = output<boolean>();

  protected readonly inProgress = IN_PROGRESS;
  protected readonly plannedStates = PLANNED;
  protected readonly setPercent = setPercent;
  protected readonly stats = signal<CollectionStatsView | null>(null);
  private readonly tracked = signal<UserItemView[]>([]);
  protected readonly sets = signal<SetSummaryView[]>([]);
  /** Expansiones o series que enseñar a quien aún no tiene nada. */
  protected readonly firstSets = signal<SetSummaryView[]>([]);
  protected readonly picked = signal<UserItemView | null>(null);
  protected readonly advancing = signal<string | null>(null);

  protected readonly current = computed(() =>
    this.tracked()
      .filter((u) => IN_PROGRESS.includes(u.trackingStatus ?? ''))
      .slice(0, 6),
  );
  protected readonly planned = computed(() =>
    this.tracked().filter((u) => PLANNED.includes(u.trackingStatus ?? '')),
  );

  /** Lo pendiente, con su portada: lo último que se apuntó, primero. */
  protected readonly queue = computed(() =>
    this.planned()
      .flatMap((u) => (u.item ? [u.item] : []))
      .slice(0, QUEUE),
  );

  constructor() {
    effect(() => {
      const hobby = this.hobby();
      const section = this.section();
      this.language.current();
      untracked(() => void this.load(hobby, section));
    });
  }

  private async load(hobby: string, section: string | undefined): Promise<void> {
    this.stats.set(null);
    this.tracked.set([]);
    this.sets.set([]);
    this.firstSets.set([]);
    this.picked.set(null);
    const fresh = () => this.hobby() === hobby && this.section() === section;
    await Promise.all([
      this.saved
        .load(getMyItemStats, { hobby, section }, (s) => {
          if (!fresh()) return;
          this.stats.set(s);
          this.started.emit(!!(s.collectionCount || s.wishlistCount || s.trackedCount));
          if (!s.collectionCount && !s.wishlistCount && !s.trackedCount && this.has('/lists'))
            void this.api
              .invoke(exploreSets, { hobby, group: section, size: 12 })
              .then(
                (r) =>
                  fresh() &&
                  this.firstSets.set(r.content.filter((x) => x.kind !== 'LIST').slice(0, 6)),
              )
              .catch(() => undefined);
        })
        .catch(() => undefined),
      this.has('/tracking') &&
        this.saved
          .load(
            listMyItems,
            { hobby, section, status: 'ANY', sort: 'updated', size: 100 },
            (p) => fresh() && this.tracked.set(p.content),
          )
          .catch(() => undefined),
      this.has('/lists') &&
        this.saved
          .load(listMySets, { hobby, section }, (all) => fresh() && this.sets.set(unfinished(all)))
          .catch(() => undefined),
    ]);
  }

  protected has(end: string): boolean {
    return this.navigation.hobbyHas(this.hobby(), end);
  }

  protected count(s: CollectionStatsView, states: string[]): number {
    const by = s.byStatus as Record<string, number>;
    return states.reduce((n, code) => n + (by[code] ?? 0), 0);
  }

  protected readonly reached = reached;
  protected readonly achievements = achievementsOf;
  protected readonly percent = percentOf;
  protected readonly remaining = remaining;

  /** El «terminado» de este hobby («Visto», «Completado»…). */
  protected done(u: UserItemView): QuickState | undefined {
    const type = u.item?.contentType;
    return type
      ? this.tracking
          .forType(this.hobby(), type)()
          ?.find((s) => s.kind === 'COMPLETED')
      : undefined;
  }

  /** «¿Qué toca ahora?»: algo de lo pendiente, distinto del anterior si se puede. */
  protected pick(): void {
    const all = this.planned();
    const others = all.filter((u) => u.itemId !== this.picked()?.itemId);
    const from = others.length ? others : all;
    this.picked.set(from[Math.floor(Math.random() * from.length)] ?? null);
  }

  protected advance(u: UserItemView): void {
    void this.change(
      u,
      this.api.invoke(saveMyItemProgress, {
        itemId: u.itemId,
        body: { unit: u.units[0].key, value: reached(u) + 1 },
      }),
    );
  }

  protected finish(u: UserItemView, state: QuickState): void {
    void this.change(
      u,
      this.api.invoke(patchMyItem, { itemId: u.itemId, body: { trackingStatus: state.code } }),
      this.transloco.translate('quickTrack.done', { state: state.label }),
    );
  }

  private async change(
    u: UserItemView,
    request: Promise<UserItemView>,
    done?: string,
  ): Promise<void> {
    this.advancing.set(u.itemId);
    try {
      const saved = await request;
      this.tracked.update((all) => all.map((x) => (x.itemId === saved.itemId ? saved : x)));
      this.mine.setTracking(u.itemId, saved.trackingStatus ?? null);
      if (done) {
        // Un toque sin querer no debe sacarlo de aquí: se puede deshacer
        this.snack
          .open(done, this.transloco.translate('common.undo'), { duration: 6000 })
          .onAction()
          .subscribe(
            () =>
              void this.change(
                u,
                this.api.invoke(patchMyItem, {
                  itemId: u.itemId,
                  body: { trackingStatus: u.trackingStatus },
                }),
              ),
          );
      }
    } catch (e) {
      this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 });
    } finally {
      this.advancing.set(null);
    }
  }
}

function setPercent(s: SetSummaryView): number {
  return s.total ? Math.floor((100 * (s.owned ?? 0)) / s.total) : 0;
}

/** Expansiones, series y listas para completar, a medias: primero los que son un objetivo y después los más cerca de acabar. */
function unfinished(all: SetSummaryView[]): SetSummaryView[] {
  return all
    .filter(
      (s) =>
        !s.plain &&
        (s.owned ?? null) !== null &&
        s.total > 0 &&
        (s.owned ?? 0) < s.total &&
        ((s.owned ?? 0) > 0 || s.follow),
    )
    .sort(
      (a, b) =>
        Number(b.follow?.goal ?? false) - Number(a.follow?.goal ?? false) ||
        setPercent(b) - setPercent(a),
    )
    .slice(0, 4);
}
