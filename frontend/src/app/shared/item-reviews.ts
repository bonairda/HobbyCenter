import { byStar, OutOf5, StarRating } from './star-rating';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe, NgTemplateOutlet } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../api/api';
import { deleteMyReview } from '../api/fn/engagement-controller/delete-my-review';
import { getItemReviews } from '../api/fn/engagement-controller/get-item-reviews';
import { saveMyReview } from '../api/fn/engagement-controller/save-my-review';
import { ItemReviewsView } from '../api/models/item-reviews-view';
import { ReviewView } from '../api/models/review-view';
import { AuthService } from '../core/auth/auth.service';
import { problemKey } from '../core/errors/problem';
import { readDraft, writeDraft } from '../core/network/drafts';
import { LanguageService } from '../core/i18n/language.service';
import { Avatar } from './avatar';
import { ReportButton } from './report-button';
import { Dialogs } from './dialogs';
import { isUpcoming } from './release';
import { ReviewSocial } from './review-social';

const PAGE = 10;

interface ReviewDraft {
  rating: number;
  title: string;
  body: string;
  spoilers: boolean;
}

/**
 * Reseñas de un item (ADR-049): nota media y reparto, la reseña propia (escribir, editar,
 * borrar) y las demás con los spoilers ocultos hasta que se pulsan.
 */
@Component({
  selector: 'hc-item-reviews',
  imports: [
    Avatar,
    OutOf5,
    StarRating,
    ReviewSocial,
    DatePipe,
    NgTemplateOutlet,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
    ReportButton,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (data(); as d) {
        <section class="reviews" id="reviews">
          <h2>{{ t('reviews.title') }}</h2>
          @if (d.summary.count) {
            <!-- La media y cuánta gente da cada estrella (ADR-304) -->
            <div class="summary">
              <p class="avg">
                <hc-rating [value]="d.summary.average" />
                <strong>{{
                  t('reviews.outOf', { value: d.summary.average | outOf5: language.current() })
                }}</strong>
              </p>
              <p class="muted">{{ t('reviews.count', { count: d.summary.count }) }}</p>
              <ol class="bars" [attr.aria-label]="t('reviews.distribution')">
                @for (n of stars(d.summary.distribution); track $index) {
                  <li>
                    <!-- Tocar una fila enseña solo esas; otra vez, todas -->
                    <button
                      type="button"
                      [disabled]="!n"
                      [attr.aria-pressed]="only() === 5 - $index"
                      (click)="setOnly(only() === 5 - $index ? null : 5 - $index)"
                    >
                      <span>{{ t('reviews.nStars', { count: 5 - $index }) }}</span>
                      <span class="bar" aria-hidden="true"
                        ><span [style.width.%]="percent(n, d.summary.count)"></span
                      ></span>
                      <span class="share">{{ percent(n, d.summary.count) }} %</span>
                    </button>
                  </li>
                }
              </ol>
              @if (only(); as n) {
                <p class="only">
                  {{ t('reviews.only', { count: n }) }}
                  <button mat-button type="button" (click)="setOnly(null)">
                    {{ t('reviews.all') }}
                  </button>
                </p>
              }
            </div>
          }

          @if (!d.canReview && auth.isAuthenticated() && upcoming()) {
            <p class="notice info">{{ t('reviews.notReleased') }}</p>
          }
          @if (d.canReview) {
            @if (editing() || !d.mine) {
              <form
                class="write"
                (submit)="$event.preventDefault(); save()"
                (input)="keepDraft()"
                (change)="keepDraft()"
              >
                <!-- Primero la nota, de un toque; lo de contar algo sale después (ADR-299) -->
                <p class="ask">{{ t(d.mine ? 'reviews.editMine' : 'reviews.ask') }}</p>
                <div class="pick">
                  <hc-rating
                    class="big"
                    [pickable]="true"
                    [label]="t('reviews.rating')"
                    [value]="rating"
                    (valueChange)="rating = $event; keepDraft()"
                  />
                  @if (rating) {
                    <strong aria-hidden="true">{{ t('stars.words.' + word(rating)) }}</strong>
                  }
                </div>
                @if (rating) {
                  <div class="more" animate.enter="hc-unfold">
                    @if (titled || title) {
                      <mat-form-field>
                        <mat-label>{{ t('reviews.reviewTitle') }}</mat-label>
                        <input matInput name="title" [(ngModel)]="title" maxlength="150" />
                      </mat-form-field>
                    }
                    <mat-form-field>
                      <mat-label>{{ t('reviews.body') }}</mat-label>
                      <textarea
                        matInput
                        name="body"
                        [(ngModel)]="body"
                        rows="2"
                        maxlength="10000"
                      ></textarea>
                    </mat-form-field>
                    <div class="extras">
                      @if (!titled && !title) {
                        <button mat-button type="button" (click)="titled = true">
                          <mat-icon>title</mat-icon>{{ t('reviews.addTitle') }}
                        </button>
                      }
                      @if (body.trim()) {
                        <mat-checkbox name="spoilers" [(ngModel)]="spoilers">{{
                          t('reviews.spoilers')
                        }}</mat-checkbox>
                      }
                    </div>
                  </div>
                }
                @if (rating || d.mine) {
                  <div class="actions">
                    <button mat-flat-button type="submit" [disabled]="!rating">
                      {{ t('reviews.publish') }}
                    </button>
                    @if (d.mine) {
                      <button mat-button type="button" (click)="cancel()">
                        {{ t('common.cancel') }}
                      </button>
                    } @else {
                      <button mat-button type="button" (click)="cancel()">
                        {{ t('common.cancel') }}
                      </button>
                    }
                  </div>
                }
              </form>
            } @else if (!only() || word(d.mine.rating) === only()) {
              <div class="mine">
                <ng-container *ngTemplateOutlet="review; context: { $implicit: d.mine }" />
                <hc-review-social [review]="d.mine">
                  <button mat-stroked-button (click)="startEdit(d.mine)">
                    {{ t('common.edit') }}
                  </button>
                  <button mat-button class="danger" (click)="remove()">
                    {{ t('common.delete') }}
                  </button>
                </hc-review-social>
              </div>
            }
          } @else if (!auth.isAuthenticated()) {
            <p class="muted">
              <a routerLink="/login">{{ t('reviews.loginToReview') }}</a>
            </p>
          }

          @if (d.content.length > 1) {
            <div class="sortbar">
              <button
                type="button"
                class="hc-pill"
                [attr.aria-pressed]="sort() === 'recent'"
                (click)="setSort('recent')"
              >
                {{ t('reviews.sortRecent') }}
              </button>
              <button
                type="button"
                class="hc-pill"
                [attr.aria-pressed]="sort() === 'helpful'"
                (click)="setSort('helpful')"
              >
                {{ t('reviews.sortHelpful') }}
              </button>
            </div>
          }
          @for (r of d.content; track r.id) {
            <article class="review" [id]="'review-' + r.id">
              <ng-container *ngTemplateOutlet="review; context: { $implicit: r }" />
              <hc-review-social [review]="r">
                @if (auth.isAuthenticated()) {
                  <hc-report-button targetType="REVIEW" [targetId]="r.id" />
                }
              </hc-review-social>
            </article>
          } @empty {
            @if (!d.mine && !d.canReview) {
              <p class="muted">{{ t('reviews.none') }}</p>
            }
          }
          @if (d.totalPages > 1) {
            <div class="pager">
              <button mat-button [disabled]="d.page === 0" (click)="load(d.page - 1)">
                {{ t('community.previous') }}
              </button>
              <span>{{ d.page + 1 }} / {{ d.totalPages }}</span>
              <button mat-button [disabled]="d.page + 1 >= d.totalPages" (click)="load(d.page + 1)">
                {{ t('community.next') }}
              </button>
            </div>
          }
        </section>

        <ng-template #review let-r>
          <a class="who" [routerLink]="['/u', r.author.username]">
            <hc-avatar
              [url]="r.author.avatarUrl"
              [frame]="r.author.avatarFrame"
              [name]="r.author.displayName || r.author.username"
            />
            {{ r.author.displayName || r.author.username }}
          </a>
          <p class="rated">
            <hc-rating [value]="r.rating" />
            @if (r.title) {
              <strong>{{ r.title }}</strong>
            }
          </p>
          <p class="muted small">
            {{
              t('reviews.on', {
                date: r.createdAt | date: 'longDate' : undefined : language.current(),
              })
            }}
            @if (r.edited) {
              · {{ t('reviews.edited') }}
            }
          </p>
          @if (r.body) {
            @if (r.containsSpoilers && !revealed().includes(r.id)) {
              <button mat-stroked-button class="spoiler" (click)="reveal(r.id)">
                <mat-icon>visibility</mat-icon>{{ t('reviews.showSpoilers') }}
              </button>
            } @else {
              <p class="rbody">{{ r.body }}</p>
            }
          }
        </ng-template>
      }
    </ng-container>
  `,
  styles: `
    .sortbar {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin: 16px 0 8px;
    }
    .reviews {
      max-width: 760px;
      margin-top: 32px;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .summary {
      max-width: 420px;
      margin-bottom: 24px;
      p {
        margin: 0;
      }
      .avg {
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        gap: 4px 10px;
      }
      hc-rating {
        --star: 26px;
      }
      strong {
        font: var(--mat-sys-title-large);
      }
    }
    .bars {
      margin: 12px 0 0;
      padding: 0;
      list-style: none;
      button {
        display: grid;
        grid-template-columns: max-content 1fr 5ch;
        gap: 12px;
        align-items: center;
        width: calc(100% + 16px);
        min-height: 36px;
        margin: 0 -8px;
        padding: 4px 8px;
        border: 0;
        border-radius: var(--hc-radius-sm);
        background: none;
        color: inherit;
        font: var(--mat-sys-body-medium);
        text-align: left;
        cursor: pointer;
        &:disabled {
          cursor: default;
        }
        &:not(:disabled):hover {
          background: var(--mat-sys-surface-container-high);
        }
        &[aria-pressed='true'] {
          background: var(--mat-sys-secondary-container);
          color: var(--mat-sys-on-secondary-container);
        }
        /* «1 estrella» ocupa lo mismo que «5 estrellas» */
        > :first-child {
          min-width: 10ch;
        }
      }
    }
    .only {
      display: flex;
      align-items: center;
      gap: 4px;
      padding-top: 8px;
    }
    .share {
      text-align: right;
      font-variant-numeric: tabular-nums;
    }
    .bar {
      height: 20px;
      overflow: hidden;
      border-radius: var(--hc-radius-sm);
      background: var(--hc-well);
      box-shadow: var(--hc-well-edge);
      span {
        display: block;
        height: 100%;
        background: var(--hc-star);
      }
    }
    .mine {
      padding: 16px 0;
      border-block: 1px solid var(--mat-sys-outline-variant);
    }
    .ask {
      margin: 0 0 4px;
      font: var(--mat-sys-title-small);
    }
    .pick {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 4px 16px;
      strong {
        font: var(--mat-sys-title-medium);
      }
    }
    .write {
      margin: 8px 0 16px;
    }
    .more {
      margin-top: 16px;
      mat-form-field {
        width: 100%;
      }
    }
    .extras {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 4px 12px;
      margin-left: -8px;
    }
    .actions {
      display: flex;
      gap: 8px;
      margin-top: 8px;
    }
    .danger {
      color: var(--mat-sys-error);
    }
    .review {
      padding: 16px 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .who {
      display: inline-flex;
      align-items: center;
      gap: 10px;
      color: inherit;
      font: var(--mat-sys-title-small);
      text-decoration: none;
      &:hover {
        text-decoration: underline;
      }
    }
    .rated {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 2px 10px;
      margin: 8px 0 2px;
      + p {
        margin: 0;
      }
    }
    .rbody {
      white-space: pre-line;
      margin: 8px 0 0;
    }
    .spoiler {
      margin-top: 8px;
    }
    .pager {
      display: flex;
      align-items: center;
      gap: 12px;
      margin: 16px 0;
    }
  `,
})
export class ItemReviews {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly auth = inject(AuthService);
  protected readonly language = inject(LanguageService);
  private readonly dialogs = inject(Dialogs);
  readonly itemId = input.required<string>();
  readonly releaseDate = input<string | null>();
  /** Lo que aún no ha salido no se puede valorar (ADR-180). */
  protected readonly upcoming = computed(() => isUpcoming(this.releaseDate()));
  protected readonly data = signal<ItemReviewsView | null>(null);
  protected readonly editing = signal(false);
  protected readonly revealed = signal<string[]>([]);
  protected readonly page = computed(() => this.data()?.page ?? 0);
  protected rating: number | null | undefined = null;
  /** Se ha pedido poner un título. */
  protected titled = false;
  protected title = '';
  protected body = '';
  protected spoilers = false;

  constructor() {
    effect(() => {
      this.itemId();
      this.auth.isAuthenticated();
      untracked(() => {
        // De otro item no queda nada escrito aquí: lo suyo está en su borrador
        this.rating = null;
        this.title = this.body = '';
        this.titled = this.spoilers = false;
        this.editing.set(false);
        this.setOnly(null);
      });
    });
  }

  protected load(page: number): void {
    this.api
      .invoke(getItemReviews, {
        id: this.itemId(),
        page,
        size: PAGE,
        sort: this.sort() === 'helpful' ? 'helpful' : undefined,
        stars: this.only() ?? undefined,
      })
      .then((d) => {
        this.data.set(d);
        this.restoreDraft(d);
      })
      .catch(() => this.data.set(null));
  }

  private draftKey(): string {
    return 'review:' + this.itemId();
  }

  /** Lo que se deja a medias sigue ahí al volver (ADR-329). */
  protected keepDraft(): void {
    // Con ngModel, el valor llega después del evento
    queueMicrotask(() => {
      const { rating, title, body, spoilers } = this;
      writeDraft(this.draftKey(), rating ? { rating, title, body, spoilers } : null);
    });
  }

  private restoreDraft(d: ItemReviewsView): void {
    if (!d.canReview || this.rating) return;
    const draft = readDraft<ReviewDraft>(this.draftKey());
    if (!draft) return;
    this.rating = draft.rating;
    this.title = draft.title;
    this.body = draft.body;
    this.spoilers = draft.spoilers;
    if (d.mine) this.editing.set(true);
  }

  protected cancel(): void {
    this.clear();
    this.editing.set(false);
  }

  private clear(): void {
    writeDraft(this.draftKey(), null);
    this.rating = null;
    this.title = '';
    this.titled = false;
    this.body = '';
    this.spoilers = false;
  }

  /** Orden de las reseñas de los demás: recientes o más útiles. */
  protected readonly sort = signal<'recent' | 'helpful'>('recent');

  protected setSort(sort: 'recent' | 'helpful'): void {
    this.sort.set(sort);
    this.load(0);
  }

  /** Solo las de esas estrellas; null, todas. */
  protected readonly only = signal<number | null>(null);

  protected setOnly(stars: number | null): void {
    this.only.set(stars);
    this.load(0);
  }

  /** De cinco estrellas a una. */
  protected stars(distribution: number[]): number[] {
    return byStar(distribution).reverse();
  }

  /** Lo que se está diciendo con esa nota, de 1 a 5. */
  protected word(rating: number): number {
    return Math.ceil(rating / 2);
  }

  protected percent(n: number, total: number): number {
    return total ? Math.round((n * 100) / total) : 0;
  }

  protected reveal(id: string): void {
    this.revealed.update((ids) => [...ids, id]);
  }

  protected startEdit(r: ReviewView): void {
    this.rating = r.rating;
    this.title = r.title ?? '';
    this.body = r.body ?? '';
    this.spoilers = r.containsSpoilers;
    this.editing.set(true);
  }

  protected save(): void {
    if (!this.rating) return;
    this.api
      .invoke(saveMyReview, {
        id: this.itemId(),
        body: {
          rating: this.rating,
          title: this.title.trim() || undefined,
          body: this.body.trim() || undefined,
          containsSpoilers: this.spoilers && !!this.body.trim(),
        },
      })
      .then(() => {
        this.clear();
        this.editing.set(false);
        this.snack.open(this.i18n.translate('reviews.saved'), undefined, { duration: 2500 });
        this.load(this.page());
      })
      .catch((e) => this.error(e));
  }

  protected async remove(): Promise<void> {
    if (
      !(await this.dialogs.confirm(this.i18n.translate('reviews.deleteConfirm'), { danger: true }))
    )
      return;
    this.api
      .invoke(deleteMyReview, { id: this.itemId() })
      .then(() => {
        this.clear();
        this.load(0);
      })
      .catch((e) => this.error(e));
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
