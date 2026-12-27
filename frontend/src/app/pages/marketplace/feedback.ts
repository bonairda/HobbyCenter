import { BackLink } from '../../shared/back-link';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getUserFeedback } from '../../api/fn/marketplace-controller/get-user-feedback';
import { UserFeedbackView } from '../../api/models/user-feedback-view';
import { LanguageService } from '../../core/i18n/language.service';
import { rating } from './market-utils';
import { Loading } from '../../shared/loading';

/** Reputación en el mercado (/u/:username/feedback): media, ventas, compras y valoraciones. */
@Component({
  selector: 'hc-feedback',
  imports: [
    Loading,
    BackLink,
    DatePipe,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (notFound()) {
        <h1>{{ t('notFound.title') }}</h1>
      } @else if (data(); as d) {
        <a class="back" [hcBack]="['/u', d.user.username]"
          ><mat-icon inline>arrow_back</mat-icon> {{ d.user.displayName || d.user.username }}</a
        >
        <h1 class="page-title">
          {{ t('market.feedbackTitle', { name: d.user.displayName || d.user.username }) }}
        </h1>
        <div class="tiles">
          <div class="tile">
            <strong>{{ d.user.rating ?? '—' }}</strong>
            <span>{{ t('market.averageRating', { count: d.user.ratingCount }) }}</span>
          </div>
          <div class="tile">
            <strong>{{ d.sales }}</strong>
            <span>{{ t('market.sales') }}</span>
          </div>
          <div class="tile">
            <strong>{{ d.purchases }}</strong>
            <span>{{ t('market.purchases') }}</span>
          </div>
        </div>
        <a
          mat-stroked-button
          [routerLink]="['/marketplace']"
          [queryParams]="{ seller: d.user.username }"
          ><mat-icon>storefront</mat-icon>{{ t('market.seeListings') }}</a
        >
        <ul class="list">
          @for (f of d.content; track $index) {
            <li>
              <strong>{{ f.rating }} ★</strong>
              <div>
                <span>{{ f.comment || '—' }}</span>
                <span class="muted small">
                  {{ t('market.feedbackFrom.' + f.role, { username: f.from.username }) }}
                  @if (f.item) {
                    · {{ f.item.title }}
                  }
                  · {{ f.createdAt | date: 'mediumDate' : undefined : language.current() }}
                </span>
              </div>
            </li>
          } @empty {
            <li class="empty-item">
              <p class="muted">{{ t('market.noRatings') }}</p>
            </li>
          }
        </ul>
      } @else {
        <hc-loading />
      }
    </ng-container>
  `,
  styles: `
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
      margin: 16px 0;
      max-width: 520px;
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
    .list {
      list-style: none;
      padding: 0;
      max-width: 760px;
      li {
        display: flex;
        gap: 16px;
        padding: 12px 0;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
      }
      div {
        display: flex;
        flex-direction: column;
      }
    }
  `,
})
export class FeedbackPage {
  private readonly api = inject(Api);
  protected readonly language = inject(LanguageService);
  readonly username = input.required<string>();
  protected readonly data = signal<UserFeedbackView | null>(null);
  protected readonly notFound = signal(false);

  constructor() {
    effect(() => {
      const username = this.username();
      untracked(() =>
        this.api
          .invoke(getUserFeedback, { username })
          .then((d) => this.data.set(d))
          .catch(() => this.notFound.set(true)),
      );
    });
  }

  protected stars(value: number | null | undefined, count: number): string {
    return rating(value, count, this.language.current());
  }
}
