import { OutOf5, StarRating } from '../../shared/star-rating';
import { shareLink } from '../../shared/files';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getUserYearReview } from '../../api/fn/engagement-controller/get-user-year-review';
import { YearReviewView } from '../../api/models/year-review-view';
import { AuthService } from '../../core/auth/auth.service';
import { LanguageService } from '../../core/i18n/language.service';
import { HobbyChips, hobbyFilter, HobbyTally } from '../../shared/hobby-filter';
import { minutesText } from '../../shared/journal';
import { SkeletonGrid } from '../../shared/states';

/** Años que se pueden ver: desde 2024 hasta el actual, el más reciente primero. */
export function reviewYears(current = new Date().getFullYear(), first = 2024): number[] {
  return Array.from({ length: Math.max(1, current - first + 1) }, (_, i) => current - i);
}

/** ¿Hay algo que contar en el año? */
export function hasContent(r: YearReviewView): boolean {
  return (
    r.added + r.completed + r.sessions + r.reviews + r.achievements.length + r.goalsReached > 0
  );
}

/**
 * «Tu año en HobbyCenter» (/u/:username/year/:year, ADR-103): lo añadido, terminado, jugado y
 * valorado en un año, por hobby, para compartir. Solo lo público.
 */
@Component({
  selector: 'hc-year-review',
  imports: [
    OutOf5,
    StarRating,
    HobbyChips,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    TranslocoDirective,
    SkeletonGrid,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (notFound()) {
        <h1>{{ t('notFound.title') }}</h1>
        <p>{{ t('notFound.text') }}</p>
      } @else if (review(); as r) {
        <header class="hero">
          <p class="kicker">{{ t('year.kicker') }}</p>
          <h1>{{ t('year.title', { year: r.year, name: r.displayName || r.username }) }}</h1>
          <nav class="years" [attr.aria-label]="t('year.otherYears')">
            @for (y of years; track y) {
              <a
                [routerLink]="['/u', r.username, 'year', y]"
                [class.current]="y === r.year"
                [attr.aria-current]="y === r.year ? 'page' : null"
                >{{ y }}</a
              >
            }
          </nav>
          <div class="share">
            <button mat-flat-button type="button" (click)="share(r)">
              <mat-icon>share</mat-icon>{{ t('year.share') }}
            </button>
            <a mat-button [routerLink]="['/u', r.username, 'stats']">{{ t('year.stats') }}</a>
          </div>
        </header>
        <hc-hobby-chips [filter]="filter" />

        @if (r.collectionShown && r.privateSessions) {
          <p class="notice info">
            <mat-icon inline>lock</mat-icon>
            {{ t('year.privateSessions', { count: r.privateSessions }) }}
          </p>
        }
        @if (!hasContent(r)) {
          <p class="nothing">{{ t('year.nothing') }}</p>
        } @else {
          <section class="big" [attr.aria-label]="t('year.numbers')">
            @if (r.collectionShown) {
              <div>
                <strong>{{ r.added }}</strong><span>{{ t('year.added') }}</span>
              </div>
              <div>
                <strong>{{ r.completed }}</strong><span>{{ t('year.completed') }}</span>
              </div>
              <div>
                <strong>{{ r.sessions }}</strong><span>{{ t('year.sessions') }}</span>
              </div>
              @if (r.minutes) {
                <div>
                  <strong>{{ time(r.minutes) }}</strong><span>{{ t('year.time') }}</span>
                </div>
              }
            }
            <div>
              <strong>{{ r.reviews }}</strong><span>{{ t('year.reviews') }}</span>
            </div>
            @if (r.goals) {
              <div>
                <strong>{{ r.goalsReached }}/{{ r.goals }}</strong
                ><span>{{ t('year.goals') }}</span>
              </div>
            }
          </section>

          @if (r.finished.length) {
            <section>
              <h2>{{ t('year.finished') }}</h2>
              <ul class="covers">
                @for (i of r.finished; track i.id) {
                  <li>
                    <a [routerLink]="['/h', i.hobby, 'items', i.id]">
                      @if (i.coverUrl) {
                        <img [src]="i.coverUrl" alt="" loading="lazy" />
                      } @else {
                        <span class="nocover"><mat-icon>image</mat-icon></span>
                      }
                      <span class="t">{{ i.title }}</span>
                    </a>
                  </li>
                }
              </ul>
            </section>
          }

          <div class="two">
            @if (r.mostLogged.length) {
              <section>
                <h2>{{ t('year.mostLogged') }}</h2>
                <ol>
                  @for (i of r.mostLogged; track i.id) {
                    <li>
                      <a [routerLink]="['/h', i.hobby, 'items', i.id]">{{ i.title }}</a>
                      <span class="muted">{{ t('year.times', { count: i.sessions }) }}</span>
                    </li>
                  }
                </ol>
              </section>
            }
            @if (r.favorites.length) {
              <section>
                <h2>{{ t('year.favorites') }}</h2>
                <ol>
                  @for (i of r.favorites; track i.id) {
                    <li>
                      <a [routerLink]="['/h', i.hobby, 'items', i.id]">{{ i.title }}</a>
                      <hc-rating [value]="i.rating" />
                    </li>
                  }
                </ol>
                @if (r.reviewAverage != null) {
                  <p class="muted">
                    {{
                      t(isSelf() ? 'year.myAverage' : 'year.average', {
                        avg: (r.reviewAverage | outOf5: language.current()),
                      })
                    }}
                  </p>
                }
              </section>
            }
          </div>

          @if (r.achievements.length) {
            <section>
              <h2>{{ t('year.achievements') }}</h2>
              <ul class="badges">
                @for (a of r.achievements; track a.code) {
                  <li>
                    <mat-icon>{{ a.icon || 'emoji_events' }}</mat-icon>{{ a.name }}
                  </li>
                }
              </ul>
            </section>
          }
          @if (!r.collectionShown && isSelf()) {
            <p class="muted">{{ t('year.collectionHidden') }}</p>
          }
        }
      } @else {
        <hc-skeleton-grid [count]="3" layout="list" />
      }
    </ng-container>
  `,
  styles: `
    .hero {
      border-radius: var(--hc-radius);
      padding: 24px;
      margin-bottom: 16px;
      background: linear-gradient(
        135deg,
        var(--mat-sys-primary-container),
        var(--mat-sys-tertiary-container)
      );
      color: var(--mat-sys-on-primary-container);
      h1 {
        font: var(--mat-sys-display-small);
        margin: 0 0 12px;
      }
    }
    .kicker {
      font: var(--mat-sys-label-large);
      letter-spacing: 0.08em;
      text-transform: uppercase;
      margin: 0 0 4px;
    }
    .years {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
      margin-bottom: 12px;
      a {
        padding: 2px 10px;
        border-radius: var(--hc-control-radius);
        color: inherit;
        text-decoration: none;
        border: 1px solid currentColor;
      }
      a.current {
        background: var(--mat-sys-primary);
        color: var(--mat-sys-on-primary);
        border-color: var(--mat-sys-primary);
      }
    }
    .share {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
    .nothing {
      font: var(--mat-sys-body-large);
    }
    .big {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(130px, 1fr));
      gap: 12px;
      margin-bottom: 16px;
      div {
        background: var(--mat-sys-surface-container);
        border-radius: var(--hc-radius);
        padding: 16px;
        display: flex;
        flex-direction: column;
      }
      strong {
        font: var(--mat-sys-display-small);
        color: var(--mat-sys-primary);
      }
    }
    h2 {
      font: var(--mat-sys-title-large);
      margin: 20px 0 8px;
    }
    .hobbies {
      list-style: none;
      padding: 0;
      margin: 0;
      display: grid;
      gap: 8px;
      li {
        display: grid;
        grid-template-columns: auto 1fr;
        gap: 0 10px;
        padding: 10px 14px;
        border-radius: var(--hc-radius);
        border-left: 6px solid var(--hobby, var(--mat-sys-primary));
        background: var(--mat-sys-surface-container-low);
        mat-icon {
          grid-row: span 2;
          align-self: center;
        }
        span {
          color: var(--mat-sys-on-surface-variant);
        }
      }
    }
    .covers {
      list-style: none;
      padding: 0;
      margin: 0;
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(110px, 1fr));
      gap: 12px;
      a {
        display: flex;
        flex-direction: column;
        gap: 4px;
        color: inherit;
        text-decoration: none;
      }
      img,
      .nocover {
        width: 100%;
        aspect-ratio: 3 / 4;
        object-fit: contain;
        border-radius: var(--hc-radius);
        background: var(--mat-sys-surface-container-high);
        display: grid;
        place-items: center;
      }
      .t {
        font: var(--mat-sys-body-small);
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
      }
    }
    .two {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(260px, 1fr));
      gap: 0 24px;
      li {
        padding: 2px 0;
      }
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
      margin-left: 6px;
    }
    .badges {
      list-style: none;
      padding: 0;
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      li {
        display: flex;
        align-items: center;
        gap: 6px;
        padding: 6px 12px;
        border-radius: var(--hc-control-radius);
        background: var(--mat-sys-secondary-container);
        color: var(--mat-sys-on-secondary-container);
      }
    }
  `,
})
export class YearReview {
  protected readonly language = inject(LanguageService);
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  readonly username = input.required<string>();
  readonly year = input<string | undefined>();
  protected readonly years = reviewYears();
  protected readonly review = signal<YearReviewView | null>(null);
  protected readonly notFound = signal(false);
  protected readonly time = minutesText;
  protected readonly hasContent = hasContent;
  protected readonly isSelf = computed(() => this.auth.me()?.username === this.review()?.username);

  /** En qué hobbies hay algo ese año; siempre se mira uno (ADR-297). */
  private readonly counts = signal<HobbyTally[] | null>(null);
  protected readonly filter = hobbyFilter({
    remember: 'profile',
    counts: this.counts,
    silent: true,
  });
  private readonly shownYear = computed(() => Number(this.year()) || new Date().getFullYear());

  constructor() {
    effect(() => {
      const username = this.username();
      const year = this.shownYear();
      untracked(() => {
        this.counts.set(null);
        this.review.set(null);
        void this.load(username, year);
      });
    });
    effect(() => {
      const hobby = this.filter.hobby();
      if (hobby) untracked(() => void this.load(this.username(), this.shownYear(), hobby));
    });
  }

  protected async share(r: YearReviewView): Promise<void> {
    const url = `${location.origin}/u/${r.username}/year/${r.year}?hobby=${this.filter.hobby() ?? ''}`;
    const title = this.i18n.translate('year.title', {
      year: r.year,
      name: r.displayName || r.username,
    });
    try {
      if (await shareLink(title, url)) return;
      await navigator.clipboard.writeText(url);
      this.snack.open(this.i18n.translate('year.copied'), undefined, { duration: 3000 });
    } catch {
      // Sin permiso para copiar: nada que hacer
    }
  }

  /** Sin hobby, para saber en cuáles hay algo; si no hay nada en ninguno, eso es lo que se enseña. */
  private async load(username: string, year: number, hobby?: string): Promise<void> {
    this.notFound.set(false);
    try {
      const r = await this.api.invoke(getUserYearReview, { username, year, hobby });
      if (username !== this.username() || year !== this.shownYear()) return;
      if (hobby) {
        if (hobby === this.filter.hobby()) this.review.set(r);
        return;
      }
      this.counts.set(r.hobbies.map((h) => ({ hobby: h.slug, count: 1 })));
      if (!r.hobbies.length) this.review.set(r);
    } catch {
      this.notFound.set(true);
    }
  }
}
