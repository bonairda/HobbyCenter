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
import { LanguageService } from '../core/i18n/language.service';
import { ReportButton } from './report-button';
import { Dialogs } from './dialogs';
import { isUpcoming } from './release';
import { ReviewSocial } from './review-social';

const PAGE = 10;

/**
 * Reseñas de un item (ADR-049): nota media y reparto, la reseña propia (escribir, editar,
 * borrar) y las demás con los spoilers ocultos hasta que se pulsan.
 */
@Component({
  selector: 'hc-item-reviews',
  imports: [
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
            <div class="summary">
              <div class="avg">
                <strong>{{ d.summary.average | outOf5: language.current() : 1 }}</strong>
                <hc-rating [value]="d.summary.average" />
                <span class="muted small">{{
                  t('reviews.count', { count: d.summary.count })
                }}</span>
              </div>
              <ol class="bars" [attr.aria-label]="t('reviews.distribution')">
                @for (n of stars(d.summary.distribution); track $index) {
                  <li>
                    <span class="visually-hidden">{{
                      t('stars.value', { value: 5 - $index })
                    }}</span>
                    <span class="label" aria-hidden="true">{{ 5 - $index }}</span>
                    <span class="bar" aria-hidden="true"
                      ><span [style.width.%]="percent(n, d.summary.count)"></span
                    ></span>
                    <span class="muted">{{ n }}</span>
                  </li>
                }
              </ol>
            </div>
          }

          @if (!d.canReview && auth.isAuthenticated() && upcoming()) {
            <p class="notice info">{{ t('reviews.notReleased') }}</p>
          }
          @if (d.canReview) {
            @if (editing() || !d.mine) {
              <form class="write" (submit)="$event.preventDefault(); save()">
                <!-- Primero la nota, de un toque; lo de contar algo sale después (ADR-299) -->
                <p class="ask">{{ t(d.mine ? 'reviews.editMine' : 'reviews.ask') }}</p>
                <div class="pick">
                  <hc-rating
                    class="big"
                    [pickable]="true"
                    [label]="t('reviews.rating')"
                    [(value)]="rating"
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
                      <button mat-button type="button" (click)="editing.set(false)">
                        {{ t('common.cancel') }}
                      </button>
                    } @else {
                      <button mat-button type="button" (click)="rating = null">
                        {{ t('common.cancel') }}
                      </button>
                    }
                  </div>
                }
              </form>
            } @else {
              <div class="mine">
                <ng-container *ngTemplateOutlet="review; context: { $implicit: d.mine }" />
                <hc-review-social [review]="d.mine" />
                <div class="actions">
                  <button mat-button (click)="startEdit(d.mine)">
                    <mat-icon>edit</mat-icon>{{ t('common.edit') }}
                  </button>
                  <button mat-button class="danger" (click)="remove()">
                    <mat-icon>delete</mat-icon>{{ t('common.delete') }}
                  </button>
                </div>
              </div>
            }
          } @else if (!auth.isAuthenticated()) {
            <p class="muted">
              <a routerLink="/login">{{ t('reviews.loginToReview') }}</a>
            </p>
          }

          @if (d.content.length > 1) {
            <div class="sortbar">
              <button mat-button [class.on]="sort() === 'recent'" (click)="setSort('recent')">
                {{ t('reviews.sortRecent') }}
              </button>
              <button mat-button [class.on]="sort() === 'helpful'" (click)="setSort('helpful')">
                {{ t('reviews.sortHelpful') }}
              </button>
            </div>
          }
          @for (r of d.content; track r.id) {
            <article class="review" [id]="'review-' + r.id">
              <ng-container *ngTemplateOutlet="review; context: { $implicit: r }" />
              <hc-review-social [review]="r" />
              @if (auth.isAuthenticated()) {
                <hc-report-button targetType="REVIEW" [targetId]="r.id" />
              }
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
          <header class="rhead">
            <div>
              <hc-rating [value]="r.rating" />
              @if (r.title) {
                <strong class="rtitle">{{ r.title }}</strong>
              }
              <span class="muted small">
                <a [routerLink]="['/u', r.author.username]">{{
                  r.author.displayName || r.author.username
                }}</a>
                · {{ r.createdAt | date: 'mediumDate' : undefined : language.current() }}
                @if (r.edited) {
                  · {{ t('reviews.edited') }}
                }
              </span>
            </div>
          </header>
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
      gap: 4px;
      margin-bottom: 8px;
      .on {
        color: var(--mat-sys-primary);
        font-weight: 600;
      }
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
      display: flex;
      flex-wrap: wrap;
      gap: 12px 24px;
      align-items: center;
      margin-bottom: 16px;
    }
    .avg {
      display: flex;
      flex-direction: column;
      strong {
        font: var(--mat-sys-display-small);
      }
    }
    .bars {
      flex: 1 1 200px;
      max-width: 360px;
      margin: 0;
      padding: 0;
      list-style: none;
      li {
        display: grid;
        grid-template-columns: 12px 1fr 28px;
        gap: 8px;
        align-items: center;
        font: var(--mat-sys-label-small);
      }
    }
    .bar {
      height: 6px;
      overflow: hidden;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface-container-high);
      span {
        display: block;
        height: 100%;
        background: var(--hc-star);
      }
    }
    .mine {
      display: flex;
      flex-direction: column;
      padding: 16px;
      margin: 16px 0;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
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
    .rhead {
      display: flex;
      gap: 12px;
      align-items: center;
      div {
        display: flex;
        flex-direction: column;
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
      untracked(() => this.load(0));
    });
  }

  protected load(page: number): void {
    this.api
      .invoke(getItemReviews, {
        id: this.itemId(),
        page,
        size: PAGE,
        sort: this.sort() === 'helpful' ? 'helpful' : undefined,
      })
      .then((d) => this.data.set(d))
      .catch(() => this.data.set(null));
  }

  /** Orden de las reseñas de los demás: recientes o más útiles. */
  protected readonly sort = signal<'recent' | 'helpful'>('recent');

  protected setSort(sort: 'recent' | 'helpful'): void {
    this.sort.set(sort);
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
        this.rating = null;
        this.title = '';
        this.titled = false;
        this.body = '';
        this.spoilers = false;
        this.load(0);
      })
      .catch((e) => this.error(e));
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
