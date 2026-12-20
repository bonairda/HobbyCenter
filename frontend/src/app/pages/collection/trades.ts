import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { HobbyChips, hobbyFilter, tallyBy } from '../../shared/hobby-filter';
import { Api } from '../../api/api';
import { listTradeSuggestions } from '../../api/fn/trades-controller/list-trade-suggestions';
import { TradeSuggestionsView } from '../../api/models/trade-suggestions-view';
import { MessageButton } from '../../shared/message-button';
import { EmptyState, SkeletonGrid } from '../../shared/states';

/**
 * Intercambios sugeridos (/trades, ADR-104): personas que tienen algo de mi lista de deseos y
 * quieren algo que ofrezco para intercambiar. Desde aquí se les escribe o se publica el intercambio
 * en el mercado.
 */
@Component({
  selector: 'hc-trades',
  imports: [
    HobbyChips,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    TranslocoDirective,
    MessageButton,
    EmptyState,
    SkeletonGrid,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('trades.title') }}</h1>
      <p class="lead">{{ t('trades.lead') }}</p>
      @if (data(); as d) {
        <p class="counts">{{ t('trades.counts', { offering: d.offering, wishing: d.wishing }) }}</p>
        <hc-hobby-chips [filter]="filter" />
        @for (m of shown(); track m.user.username) {
          <article class="match">
            <header>
              <a class="who" [routerLink]="['/u', m.user.username]">
                @if (m.user.avatarUrl) {
                  <img [src]="m.user.avatarUrl" alt="" />
                } @else {
                  <mat-icon>account_circle</mat-icon>
                }
                <strong>{{ m.user.displayName || m.user.username }}</strong>
                <span class="muted">&#64;{{ m.user.username }}</span>
              </a>
              <hc-message-button [username]="m.user.username" />
            </header>
            <div class="sides">
              <section>
                <h2>{{ t('trades.theyHave') }}</h2>
                <ul>
                  @for (i of filter.only(m.theyHave, hobbyOf); track i.id) {
                    <li>
                      <a [routerLink]="['/h', i.hobby, 'items', i.id]">{{ i.title }}</a>
                    </li>
                  }
                </ul>
              </section>
              <mat-icon class="swap" aria-hidden="true">swap_horiz</mat-icon>
              <section>
                <h2>{{ t('trades.theyWant') }}</h2>
                <ul>
                  @for (i of m.theyWant; track i.id) {
                    <li>
                      <a [routerLink]="['/h', i.hobby, 'items', i.id]">{{ i.title }}</a>
                      <a
                        mat-button
                        class="offer"
                        routerLink="/marketplace/sell"
                        [queryParams]="{ item: i.id, as: 'TRADE' }"
                        [attr.aria-label]="t('trades.offerItem', { title: i.title })"
                        >{{ t('trades.offer') }}</a
                      >
                    </li>
                  }
                </ul>
              </section>
            </div>
          </article>
        } @empty {
          <hc-empty-state
            icon="swap_horiz"
            [title]="t('trades.emptyTitle')"
            [text]="t(d.offering ? 'trades.emptyText' : 'trades.emptyNoOffer')"
          >
            <a mat-flat-button routerLink="/explore">{{ t('trades.explore') }}</a>
          </hc-empty-state>
        }
      } @else {
        <hc-skeleton-grid [count]="2" layout="list" />
      }
    </ng-container>
  `,
  styles: `
    .lead {
      color: var(--mat-sys-on-surface-variant);
      margin: -8px 0 8px;
    }
    .counts {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
      margin: 0 0 16px;
    }
    .match {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      padding: 12px 16px;
      margin-bottom: 12px;
    }
    header {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
    }
    .who {
      display: flex;
      align-items: center;
      gap: 8px;
      color: inherit;
      text-decoration: none;
      img {
        width: 32px;
        height: 32px;
        border-radius: 50%;
        object-fit: cover;
      }
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .sides {
      display: grid;
      grid-template-columns: 1fr auto 1fr;
      gap: 8px 16px;
      align-items: start;
      h2 {
        font: var(--mat-sys-title-small);
        margin: 12px 0 4px;
      }
      ul {
        margin: 0;
        padding-left: 18px;
      }
      li {
        padding: 2px 0;
      }
    }
    .swap {
      align-self: center;
      color: var(--mat-sys-primary);
    }
    .offer {
      margin-left: 4px;
    }
    @media (max-width: 600px) {
      .sides {
        grid-template-columns: 1fr;
      }
      .swap {
        transform: rotate(90deg);
        justify-self: center;
      }
    }
  `,
})
export class Trades {
  private readonly api = inject(Api);
  protected readonly data = signal<TradeSuggestionsView | null>(null);
  protected readonly hobbyOf = (i: { hobby: string }) => i.hobby;
  /** Por el hobby de lo que podrías conseguir; a cambio pueden querer algo de otro (ADR-192). */
  protected readonly filter = hobbyFilter({
    remember: 'mine',
    counts: computed(() => {
      const matches = this.data()?.matches;
      if (!matches) return null;
      const people = matches.flatMap((m) => [...new Set(m.theyHave.map(this.hobbyOf))]);
      return tallyBy(people, (hobby) => hobby);
    }),
  });
  protected readonly shown = computed(() =>
    (this.data()?.matches ?? []).filter(
      (m) => this.filter.only(m.theyHave, this.hobbyOf).length > 0,
    ),
  );

  constructor() {
    this.api
      .invoke(listTradeSuggestions, {})
      .then((d) => this.data.set(d))
      .catch(() => this.data.set({ offering: 0, wishing: 0, matches: [] }));
  }
}
