import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe, DecimalPipe, NgTemplateOutlet } from '@angular/common';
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
    ReviewSocial,
    DatePipe,
    DecimalPipe,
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
                <span
                  ><strong>{{ d.summary.average | number: '1.1-1' : language.current() }}</strong
                  ><span class="muted">/10</span></span
                >
                <span class="muted small">{{
                  t('reviews.count', { count: d.summary.count })
                }}</span>
              </div>
              <ol class="bars" [attr.aria-label]="t('reviews.distribution')">
                @for (n of d.summary.distribution; track $index) {
                  <li>
                    <span class="visually-hidden">{{ $index + 1 }}/10: {{ n }}</span>
                    <span class="col" aria-hidden="true"
                      ><span [style.height.%]="percent(n, d.summary.distribution)"></span
                    ></span>
                    <span class="label" aria-hidden="true">{{ $index + 1 }}</span>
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
                <fieldset>
                  <legend>
                    {{ t(d.mine ? 'reviews.editMine' : 'reviews.ask') }}
                    @if (rating) {
                      <output
                        ><strong>{{ rating }}</strong
                        >/10</output
                      >
                    }
                  </legend>
                  <div class="scale" role="radiogroup" [attr.aria-label]="t('reviews.rating')">
                    @for (n of scale; track n) {
                      <label [class.on]="rating && n <= rating">
                        <input
                          type="radio"
                          name="rating"
                          [value]="n"
                          [checked]="rating === n"
                          (change)="rating = n"
                        />{{ n }}
                      </label>
                    }
                  </div>
                </fieldset>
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
            <span class="score" [attr.aria-label]="t('reviews.ratingOf', { rating: r.rating })">{{
              r.rating
            }}</span>
            <div>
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
    /* Una columna por nota, de 1 a 10: ocupa lo que la media */
    .bars {
      display: grid;
      flex: 1 1 200px;
      grid-template-columns: repeat(10, minmax(0, 1fr));
      gap: 3px;
      max-width: 360px;
      margin: 0;
      padding: 0;
      list-style: none;
      li {
        font: var(--mat-sys-label-small);
        text-align: center;
      }
    }
    .col {
      display: flex;
      align-items: flex-end;
      height: 40px;
      overflow: hidden;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface-container-high);
      span {
        width: 100%;
        background: var(--mat-sys-primary);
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
    fieldset {
      min-width: 0;
      margin: 0;
      padding: 0;
      border: 0;
    }
    legend {
      display: flex;
      align-items: baseline;
      justify-content: space-between;
      box-sizing: border-box;
      width: 100%;
      min-height: 28px;
      margin-bottom: 8px;
      padding: 0;
      font: var(--mat-sys-title-small);
      strong {
        font: var(--mat-sys-title-large);
        font-weight: 700;
      }
    }
    /* Diez toques en una sola fila, también a 320 px: se llena hasta la nota */
    .scale {
      display: grid;
      grid-template-columns: repeat(10, minmax(0, 1fr));
      gap: 3px;
      max-width: 520px;
      label {
        display: grid;
        place-items: center;
        height: 44px;
        border-radius: var(--hc-radius-sm);
        background: var(--hc-piece);
        box-shadow: var(--hc-piece-edge);
        font: var(--mat-sys-label-large);
        font-variant-numeric: tabular-nums;
        cursor: pointer;
        transition: background-color 160ms ease;
        &.on {
          background: var(--mat-sys-primary);
          color: var(--mat-sys-on-primary);
        }
        &:has(:focus-visible) {
          outline: 2px solid var(--mat-sys-primary);
          outline-offset: 2px;
        }
      }
      input {
        position: absolute;
        opacity: 0;
        pointer-events: none;
      }
      label {
        position: relative;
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
    .score {
      flex: 0 0 auto;
      width: 40px;
      height: 40px;
      border-radius: 50%;
      display: grid;
      place-items: center;
      font: var(--mat-sys-title-medium);
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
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
  protected readonly scale = [1, 2, 3, 4, 5, 6, 7, 8, 9, 10];
  protected readonly page = computed(() => this.data()?.page ?? 0);
  protected rating: number | null = null;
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

  /** Alto de una columna: la nota más puesta, entera. */
  protected percent(n: number, all: number[]): number {
    return Math.round((n * 100) / Math.max(1, ...all));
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
