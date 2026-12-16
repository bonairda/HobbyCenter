import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listMySeries } from '../../api/fn/collection-controller/list-my-series';
import { wishlistSeriesMissing } from '../../api/fn/collection-controller/wishlist-series-missing';
import { SeriesProgressView } from '../../api/models/series-progress-view';
import { problemKey } from '../../core/errors/problem';
import { EmptyState, SkeletonGrid } from '../../shared/states';

/** Porcentaje entero de una serie (0–100). */
export function seriesPercent(s: { owned: number; total: number }): number {
  return s.total > 0 ? Math.round((s.owned / s.total) * 100) : 0;
}

/**
 * Mis series (/h/:hobby/series, ADR-101): las series y sets de los que tengo algo, cuánto llevo y
 * qué me falta, con un botón para pasar lo que falta a la wishlist.
 */
@Component({
  selector: 'hc-my-series',
  imports: [
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    TranslocoDirective,
    EmptyState,
    SkeletonGrid,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('series.title') }}</h1>
      <p class="lead">{{ t('series.lead') }}</p>
      @if (loading()) {
        <hc-skeleton-grid [count]="3" layout="list" />
      } @else {
        @for (s of series(); track s.series.id) {
          <section class="serie">
            <header>
              <h2>
                <a [routerLink]="['/h', hobby(), 'items', s.series.id]">{{ s.series.title }}</a>
              </h2>
              <span class="count">{{
                t('series.progress', { owned: s.owned, total: s.total, percent: percent(s) })
              }}</span>
            </header>
            <mat-progress-bar
              mode="determinate"
              [value]="percent(s)"
              [attr.aria-label]="t('series.progressLabel', { title: s.series.title })"
            />
            @if (s.owned < s.total) {
              <h3>{{ t('series.missing', { count: s.total - s.owned }) }}</h3>
              <ul class="missing">
                @for (m of s.missing; track m.item.id) {
                  <li>
                    <a [routerLink]="['/h', hobby(), 'items', m.item.id]">{{ m.item.title }}</a>
                    @if (m.inWishlist) {
                      <mat-icon class="wished" [attr.aria-label]="t('series.inWishlist')"
                        >favorite</mat-icon
                      >
                    }
                  </li>
                }
              </ul>
              @if (hasUnwished(s)) {
                <button mat-stroked-button type="button" (click)="wishlist(s)">
                  <mat-icon>favorite_border</mat-icon>
                  {{ t('series.wishlistMissing') }}
                </button>
              }
            } @else {
              <p class="done"><mat-icon>emoji_events</mat-icon> {{ t('series.complete') }}</p>
            }
          </section>
        } @empty {
          <hc-empty-state
            icon="collections_bookmark"
            [title]="t('series.emptyTitle')"
            [text]="t('series.emptyText')"
          />
        }
      }
    </ng-container>
  `,
  styles: `
    .lead {
      color: var(--mat-sys-on-surface-variant);
      margin: -8px 0 16px;
    }
    .serie {
      background: var(--mat-sys-surface-container-low);
      border-radius: var(--hc-radius);
      padding: 16px;
      margin-bottom: 16px;
    }
    header {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      align-items: baseline;
      gap: 8px;
      margin-bottom: 8px;
    }
    h2 {
      margin: 0;
      font: var(--mat-sys-title-medium);
    }
    h3 {
      font: var(--mat-sys-title-small);
      margin: 16px 0 4px;
    }
    .count {
      color: var(--mat-sys-on-surface-variant);
    }
    .missing {
      margin: 0 0 12px;
      padding-left: 20px;
      li {
        display: flex;
        align-items: center;
        gap: 6px;
        padding: 2px 0;
      }
    }
    .wished {
      font-size: 18px;
      width: 18px;
      height: 18px;
      color: var(--mat-sys-error);
    }
    .done {
      display: flex;
      align-items: center;
      gap: 8px;
      color: var(--mat-sys-primary);
      margin: 12px 0 0;
    }
  `,
})
export class MySeries {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  readonly hobby = input.required<string>();
  protected readonly series = signal<SeriesProgressView[]>([]);
  protected readonly loading = signal(true);
  protected readonly percent = seriesPercent;

  constructor() {
    effect(() => {
      const hobby = this.hobby();
      untracked(() => this.load(hobby));
    });
  }

  protected hasUnwished(s: SeriesProgressView): boolean {
    return s.total - s.owned > s.missing.filter((m) => m.inWishlist).length;
  }

  protected async wishlist(s: SeriesProgressView): Promise<void> {
    try {
      const r = await this.api.invoke(wishlistSeriesMissing, { seriesId: s.series.id });
      this.snack.open(this.transloco.translate('series.added', { count: r.added }), undefined, {
        duration: 3000,
      });
      await this.load(this.hobby());
    } catch (e) {
      this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 4000 });
    }
  }

  private async load(hobby: string): Promise<void> {
    this.loading.set(true);
    try {
      this.series.set(await this.api.invoke(listMySeries, { hobby }));
    } catch {
      this.series.set([]);
    } finally {
      this.loading.set(false);
    }
  }
}
