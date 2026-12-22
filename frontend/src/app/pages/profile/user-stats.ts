import { KeepTab } from '../../shared/back-link';
import { BackLink } from '../../shared/back-link';
import { UserGoals } from './goals';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTabsModule } from '@angular/material/tabs';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getUserAchievements } from '../../api/fn/engagement-controller/get-user-achievements';
import { getUserReviews } from '../../api/fn/engagement-controller/get-user-reviews';
import { getUserStats } from '../../api/fn/engagement-controller/get-user-stats';
import { AchievementsView } from '../../api/models/achievements-view';
import { CountView } from '../../api/models/count-view';
import { PageResponseReviewView } from '../../api/models/page-response-review-view';
import { UserStatsView } from '../../api/models/user-stats-view';
import { AuthService } from '../../core/auth/auth.service';
import { LanguageService } from '../../core/i18n/language.service';

/**
 * Estadísticas y logros de un usuario (/u/:username/stats, ADR-049): colección (si la
 * muestra), altas por mes, terminados por año, puntuaciones, reseñas y logros; el propio
 * usuario ve también los logros pendientes con su progreso.
 */
@Component({
  selector: 'hc-user-stats',
  imports: [
    KeepTab,
    BackLink,
    DatePipe,
    DecimalPipe,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    MatTabsModule,
    TranslocoDirective,
    UserGoals,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (notFound()) {
        <h1>{{ t('notFound.title') }}</h1>
        <p>{{ t('notFound.text') }}</p>
      } @else if (stats(); as s) {
        <a class="back" [hcBack]="['/u', s.username]"
          ><mat-icon inline>arrow_back</mat-icon> {{ s.displayName || s.username }}</a
        >
        <h1 class="page-title">
          {{ t(s.self ? 'stats.titleMine' : 'stats.title', { name: s.displayName || s.username }) }}
        </h1>

        <div class="tiles">
          @if (s.collection; as c) {
            <div class="tile">
              <strong>{{ c.collection }}</strong><span>{{ t('stats.inCollection') }}</span>
            </div>
            <div class="tile">
              <strong>{{ c.wishlist }}</strong><span>{{ t('stats.inWishlist') }}</span>
            </div>
            <div class="tile">
              <strong>{{ c.completed }}</strong><span>{{ t('stats.completed') }}</span>
            </div>
          }
          <div class="tile">
            <strong>{{ s.reviews.count }}</strong><span>{{ t('stats.reviews') }}</span>
          </div>
          <div class="tile">
            <strong>{{
              s.reviews.average !== null && s.reviews.average !== undefined
                ? (s.reviews.average | number: '1.1-1' : language.current())
                : '—'
            }}</strong>
            <span>{{ t('stats.' + (own() ? 'myAverage' : 'averageRating')) }}</span>
          </div>
          <div class="tile">
            <strong>{{ s.points }}</strong><span>{{
              t('stats.points', { count: s.achievements })
            }}</span>
          </div>
        </div>

        <a class="year-link" [routerLink]="['/u', s.username, 'year']">
          <mat-icon>auto_awesome</mat-icon>
          {{ t(s.self ? 'year.linkMine' : 'year.link', { year: currentYear }) }}
        </a>
        <hc-user-goals class="panel goals" [username]="s.username" />

        @if (s.advanced; as adv) {
          <section class="panel advanced">
            <h2>
              <mat-icon inline class="gold">workspace_premium</mat-icon>
              {{ t('stats.advanced.title') }}
            </h2>
            @if (s.self) {
              <a class="year-link" routerLink="/money"
                ><mat-icon>payments</mat-icon>{{ t('money.open') }}</a
              >
            }
            <p class="totals">
              {{ t('stats.advanced.total') }}:
              @for (m of adv.total; track m.currency) {
                <strong>{{ money(m.cents, m.currency) }}</strong>
              } @empty {
                <span class="muted">{{ t('stats.advanced.noPrices') }}</span>
              }
            </p>
            @if (adv.total.length) {
              <h3>{{ t('stats.advanced.spentPerMonth') }} ({{ adv.total[0].currency }})</h3>
              <div class="chart" role="img" [attr.aria-label]="t('stats.advanced.spentPerMonth')">
                @for (m of adv.spentPerMonth; track m.month) {
                  <div
                    class="col"
                    [title]="
                      monthLabel({ key: m.month, count: 0 }) +
                      ': ' +
                      money(spent(m.amounts, adv.total[0].currency), adv.total[0].currency)
                    "
                  >
                    <span
                      class="bar"
                      [style.height.%]="
                        height(spent(m.amounts, adv.total[0].currency), maxSpent(adv))
                      "
                    ></span>
                    <span class="lbl">{{ monthShort({ key: m.month, count: 0 }) }}</span>
                  </div>
                }
              </div>
              <h3>{{ t('stats.advanced.byHobby') }}</h3>
              <ul class="years">
                @for (h of adv.valueByHobby; track h.slug) {
                  <li>
                    <span>{{ h.name }}</span>
                    <strong>
                      @for (m of h.amounts; track m.currency) {
                        {{ money(m.cents, m.currency) }}
                      }
                    </strong>
                  </li>
                }
              </ul>
            }
          </section>
        } @else if (s.advancedLocked) {
          <a class="panel locked-adv" routerLink="/premium">
            <mat-icon class="gold">workspace_premium</mat-icon>
            <span>{{ t('stats.advanced.locked') }}</span>
          </a>
        }

        <mat-tab-group hcKeepTab animationDuration="0ms" (selectedIndexChange)="tab.set($event)">
          <mat-tab [label]="t('stats.tabs.collection')">
            @if (s.collection; as c) {
              <section class="grid">
                <div class="panel">
                  <h2>{{ t('stats.addedPerMonth') }}</h2>
                  <div class="chart" role="img" [attr.aria-label]="t('stats.addedPerMonth')">
                    @for (m of c.addedPerMonth; track m.key) {
                      <div class="col" [title]="monthLabel(m) + ': ' + m.count">
                        <span class="val">{{ m.count || '' }}</span>
                        <span class="bar" [style.height.%]="height(m.count, maxMonth())"></span>
                        <span class="lbl">{{ monthShort(m) }}</span>
                      </div>
                    }
                  </div>
                </div>
                <div class="panel">
                  <h2>{{ t('stats.personalRatings') }}</h2>
                  @if (sum(c.personalRatings)) {
                    <div class="chart" role="img" [attr.aria-label]="t('stats.personalRatings')">
                      @for (n of c.personalRatings; track $index) {
                        <div class="col">
                          <span class="val">{{ n || '' }}</span>
                          <span
                            class="bar alt"
                            [style.height.%]="height(n, max(c.personalRatings))"
                          ></span>
                          <span class="lbl">{{ $index + 1 }}</span>
                        </div>
                      }
                    </div>
                  } @else {
                    <p class="muted">{{ t('stats.noRatings') }}</p>
                  }
                </div>
                @if (c.completedPerYear.length) {
                  <div class="panel">
                    <h2>{{ t('stats.completedPerYear') }}</h2>
                    <ul class="years">
                      @for (y of c.completedPerYear; track y.key) {
                        <li>
                          <span>{{ y.key }}</span><strong>{{ y.count }}</strong>
                        </li>
                      }
                    </ul>
                  </div>
                }
              </section>
              @if (c.hobbies.length) {
                <h2>{{ t('stats.byHobby') }}</h2>
                <div class="table-wrap">
                  <table class="table">
                    <thead>
                      <tr>
                        <th>{{ t('stats.hobby') }}</th>
                        <th>{{ t('stats.inCollection') }}</th>
                        <th>{{ t('stats.inWishlist') }}</th>
                        <th>{{ t('stats.tracked') }}</th>
                        <th>{{ t('stats.completed') }}</th>
                        <th>{{ t('stats.reviews') }}</th>
                      </tr>
                    </thead>
                    <tbody>
                      @for (h of c.hobbies; track h.slug) {
                        <tr>
                          <td>
                            <a [routerLink]="['/h', h.slug]"
                              ><mat-icon inline [style.color]="h.color">{{
                                h.icon || 'category'
                              }}</mat-icon>
                              {{ h.name }}</a
                            >
                          </td>
                          <td>{{ h.collection }}</td>
                          <td>{{ h.wishlist }}</td>
                          <td>{{ h.tracked }}</td>
                          <td>{{ h.completed }}</td>
                          <td>{{ h.reviews }}</td>
                        </tr>
                      }
                    </tbody>
                  </table>
                </div>
              }
            } @else {
              <p class="notice info"><mat-icon>lock</mat-icon> {{ t('profile.privateSection') }}</p>
            }
          </mat-tab>

          <mat-tab [label]="t('stats.tabs.achievements')">
            @if (achievements(); as a) {
              <p class="muted">
                {{
                  t('stats.achievementsSummary', {
                    unlocked: a.unlocked,
                    total: a.total,
                    points: a.points,
                  })
                }}
              </p>
              <ul class="badges">
                @for (b of a.achievements; track b.code) {
                  <li [class.locked]="!b.unlockedAt">
                    <span class="badge"
                      ><mat-icon>{{ b.unlockedAt ? b.icon : 'lock' }}</mat-icon></span
                    >
                    <div>
                      <strong>{{ b.name }}</strong>
                      @if (b.description) {
                        <span class="muted small">{{ b.description }}</span>
                      }
                      <span class="muted small">
                        {{ t('stats.pointsShort', { points: b.points }) }}
                        @if (b.unlockedAt) {
                          · {{ b.unlockedAt | date: 'mediumDate' : undefined : language.current() }}
                        }
                      </span>
                      @if (!b.unlockedAt && b.progress !== null && b.progress !== undefined) {
                        <mat-progress-bar
                          mode="determinate"
                          [value]="height(b.progress, b.threshold)"
                          [attr.aria-label]="b.name"
                        />
                        <span class="muted small">{{ b.progress }} / {{ b.threshold }}</span>
                      }
                    </div>
                  </li>
                } @empty {
                  <li class="empty-item">
                    <p class="muted">{{ t('stats.noAchievements') }}</p>
                  </li>
                }
              </ul>
            }
          </mat-tab>

          <mat-tab [label]="t('stats.tabs.reviews')">
            @if (reviews(); as r) {
              <ul class="reviews">
                @for (rv of r.content; track rv.id) {
                  <li>
                    <span class="score">{{ rv.rating }}</span>
                    <div>
                      @if (rv.item; as i) {
                        <a
                          [routerLink]="['/h', i.hobby, 'items', i.id]"
                          [fragment]="'review-' + rv.id"
                          ><strong>{{ i.title }}</strong></a
                        >
                      }
                      @if (rv.title) {
                        <span>{{ rv.title }}</span>
                      }
                      <span class="muted small">{{
                        rv.createdAt | date: 'mediumDate' : undefined : language.current()
                      }}</span>
                    </div>
                  </li>
                } @empty {
                  <li class="empty-item">
                    <p class="muted">{{ t('stats.noReviews') }}</p>
                  </li>
                }
              </ul>
              @if (r.totalPages > 1) {
                <div class="pager">
                  <button mat-button [disabled]="r.page === 0" (click)="loadReviews(r.page - 1)">
                    {{ t('community.previous') }}
                  </button>
                  <span>{{ r.page + 1 }} / {{ r.totalPages }}</span>
                  <button
                    mat-button
                    [disabled]="r.page + 1 >= r.totalPages"
                    (click)="loadReviews(r.page + 1)"
                  >
                    {{ t('community.next') }}
                  </button>
                </div>
              }
            }
          </mat-tab>
        </mat-tab-group>
      }
    </ng-container>
  `,
  styles: `
    .year-link {
      display: inline-flex;
      align-items: center;
      gap: 8px;
      margin: 0 0 12px;
      padding: 8px 16px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
      text-decoration: none;
      font: var(--mat-sys-label-large);
    }
    .back {
      color: var(--mat-sys-on-surface-variant);
      text-decoration: none;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .tiles {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(140px, 1fr));
      gap: 12px;
      margin: 16px 0 24px;
    }
    .tile {
      display: flex;
      flex-direction: column;
      padding: 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container);
      strong {
        font: var(--mat-sys-headline-medium);
      }
      span {
        color: var(--mat-sys-on-surface-variant);
        font: var(--mat-sys-body-small);
      }
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(300px, 1fr));
      gap: 16px;
      margin-top: 16px;
    }
    .panel {
      padding: 16px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      min-width: 0;
      h2 {
        font: var(--mat-sys-title-small);
        margin: 0 0 12px;
      }
    }
    .chart {
      display: flex;
      align-items: stretch;
      gap: 4px;
      height: 160px;
    }
    .col {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
      justify-content: flex-end;
      align-items: center;
      gap: 2px;
    }
    .bar {
      width: 100%;
      min-height: 2px;
      border-radius: var(--hc-radius-sm) var(--hc-radius-sm) 0 0;
      background: var(--mat-sys-primary);
    }
    .bar.alt {
      background: var(--mat-sys-tertiary);
    }
    .val,
    .lbl {
      font: var(--mat-sys-label-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .years {
      list-style: none;
      padding: 0;
      margin: 0;
      li {
        display: flex;
        justify-content: space-between;
        padding: 6px 0;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
      }
    }
    .table-wrap {
      overflow-x: auto;
    }
    .table {
      border-collapse: collapse;
      min-width: 100%;
      th,
      td {
        text-align: left;
        padding: 8px 12px;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
        white-space: nowrap;
      }
      th {
        font: var(--mat-sys-label-medium);
        color: var(--mat-sys-on-surface-variant);
      }
      a {
        color: inherit;
        text-decoration: none;
      }
    }
    .badges {
      list-style: none;
      padding: 0;
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
      gap: 12px;
      li {
        display: flex;
        gap: 12px;
        padding: 12px;
        border-radius: var(--hc-radius);
        border: 1px solid var(--mat-sys-outline-variant);
      }
      div {
        display: flex;
        flex-direction: column;
        gap: 2px;
        flex: 1;
        min-width: 0;
      }
    }
    .badge {
      flex: 0 0 auto;
      width: 48px;
      height: 48px;
      border-radius: 50%;
      display: grid;
      place-items: center;
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
    }
    .locked .badge {
      background: var(--mat-sys-surface-container-high);
      color: var(--mat-sys-on-surface-variant);
    }
    .locked strong {
      color: var(--mat-sys-on-surface-variant);
    }
    .reviews {
      list-style: none;
      padding: 0;
      max-width: 760px;
      li {
        display: flex;
        gap: 12px;
        padding: 12px 0;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
      }
      div {
        display: flex;
        flex-direction: column;
      }
      a {
        color: inherit;
      }
    }
    .score {
      flex: 0 0 auto;
      width: 36px;
      height: 36px;
      border-radius: 50%;
      display: grid;
      place-items: center;
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
    .pager {
      display: flex;
      align-items: center;
      gap: 12px;
      margin: 16px 0;
    }
    h2 {
      font: var(--mat-sys-title-medium);
    }
    h3 {
      font: var(--mat-sys-title-small);
      margin: 16px 0 8px;
    }
    .gold {
      color: #b8860b;
    }
    .advanced {
      margin-bottom: 24px;
    }
    .totals strong {
      margin-right: 12px;
    }
    .locked-adv {
      display: flex;
      align-items: center;
      gap: 12px;
      margin-bottom: 24px;
      color: inherit;
      text-decoration: none;
    }
  `,
})
export class UserStats {
  private readonly api = inject(Api);
  protected readonly language = inject(LanguageService);
  readonly username = input.required<string>();
  private readonly auth = inject(AuthService);
  protected readonly own = computed(() => this.auth.me()?.username === this.username());
  protected readonly currentYear = new Date().getFullYear();
  protected readonly stats = signal<UserStatsView | null>(null);
  protected readonly achievements = signal<AchievementsView | null>(null);
  protected readonly reviews = signal<PageResponseReviewView | null>(null);
  protected readonly notFound = signal(false);
  protected readonly tab = signal(0);
  protected readonly maxMonth = computed(() =>
    this.max((this.stats()?.collection?.addedPerMonth ?? []).map((m) => m.count)),
  );

  constructor() {
    effect(() => {
      const username = this.username();
      this.language.current();
      untracked(() => this.load(username));
    });
    effect(() => {
      const tab = this.tab();
      untracked(() => {
        if (tab === 1 && !this.achievements()) this.loadAchievements();
        if (tab === 2 && !this.reviews()) this.loadReviews(0);
      });
    });
  }

  private load(username: string): void {
    this.notFound.set(false);
    this.achievements.set(null);
    this.reviews.set(null);
    this.api
      .invoke(getUserStats, { username })
      .then((s) => {
        this.stats.set(s);
        if (this.tab() === 1) this.loadAchievements();
        if (this.tab() === 2) this.loadReviews(0);
      })
      .catch(() => this.notFound.set(true));
  }

  private loadAchievements(): void {
    this.api
      .invoke(getUserAchievements, { username: this.username() })
      .then((a) => this.achievements.set(a));
  }

  protected loadReviews(page: number): void {
    this.api
      .invoke(getUserReviews, { username: this.username(), page, size: 20 })
      .then((r) => this.reviews.set(r));
  }

  protected money(cents: number, currency: string): string {
    return (cents / 100).toLocaleString(this.language.current(), { style: 'currency', currency });
  }

  protected spent(amounts: { currency: string; cents: number }[], currency: string): number {
    return amounts.find((a) => a.currency === currency)?.cents ?? 0;
  }

  protected maxSpent(adv: {
    total: { currency: string }[];
    spentPerMonth: { amounts: { currency: string; cents: number }[] }[];
  }): number {
    const currency = adv.total[0]?.currency;
    return Math.max(0, ...adv.spentPerMonth.map((m) => this.spent(m.amounts, currency)));
  }

  protected max(values: number[]): number {
    return Math.max(0, ...values);
  }

  protected sum(values: number[]): number {
    return values.reduce((a, b) => a + b, 0);
  }

  protected height(value: number, max: number): number {
    return max ? Math.round((value * 100) / max) : 0;
  }

  private date(m: CountView): Date {
    const [y, mo] = m.key.split('-').map(Number);
    return new Date(y, mo - 1, 1);
  }

  protected monthShort(m: CountView): string {
    return this.date(m).toLocaleDateString(this.language.current(), { month: 'narrow' });
  }

  protected monthLabel(m: CountView): string {
    return this.date(m).toLocaleDateString(this.language.current(), {
      month: 'long',
      year: 'numeric',
    });
  }
}
