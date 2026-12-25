import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listShopEvents } from '../../api/fn/shop-extras-controller/list-shop-events';
import { listShopReviews } from '../../api/fn/shop-extras-controller/list-shop-reviews';
import { ShopEventView } from '../../api/models/shop-event-view';
import { ShopReviewView } from '../../api/models/shop-review-view';
import { Avatar } from '../../shared/avatar';
import { AgoPipe } from '../../shared/forum-bits';
import { Stars, ShopEventCard, signupToggle } from './shop-bits';

/** Eventos y reseñas en la página pública de la tienda. */
@Component({
  selector: 'hc-shop-community',
  imports: [AgoPipe, Avatar, TranslocoDirective, Stars, ShopEventCard],
  template: `
    <ng-container *transloco="let t">
      @if (events().length) {
        <h2>{{ t('shopEvents.upcoming') }}</h2>
        <div class="events">
          @for (e of events(); track e.id) {
            <hc-shop-event-card [event]="e" (toggle)="toggle($event)" />
          }
        </div>
      }
      @if (reviews().length) {
        <h2>{{ t('shopReviews.title') }}</h2>
        <ul class="reviews">
          @for (r of reviews(); track r.id) {
            <li>
              <hc-avatar
                [url]="r.author?.avatarUrl"
                [name]="r.author?.displayName || r.author?.username"
                [size]="32"
              />
              <div>
                <div class="head">
                  <strong>{{ r.author?.displayName || r.author?.username || '—' }}</strong>
                  <hc-stars [value]="r.rating" />
                  <span class="muted small">{{ r.createdAt | ago }}</span>
                </div>
                @if (r.body) {
                  <p>{{ r.body }}</p>
                }
              </div>
            </li>
          }
        </ul>
      }
    </ng-container>
  `,
  styles: `
    h2 {
      font: var(--mat-sys-title-large);
      margin: 24px 0 12px;
    }
    .events {
      display: flex;
      flex-direction: column;
      gap: 10px;
      max-width: 860px;
    }
    .reviews {
      list-style: none;
      padding: 0;
      max-width: 760px;
      li {
        display: flex;
        gap: 12px;
        padding: 10px 0;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
      }
      p {
        margin: 4px 0 0;
        white-space: pre-line;
      }
    }
    .head {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      align-items: center;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
  `,
})
export class ShopCommunity {
  readonly slug = input.required<string>();
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly events = signal<ShopEventView[]>([]);
  protected readonly reviews = signal<ShopReviewView[]>([]);

  constructor() {
    effect(() => {
      const slug = this.slug();
      untracked(() => {
        this.api
          .invoke(listShopEvents, { slug })
          .then((e) => this.events.set(e))
          .catch(() => this.events.set([]));
        this.api
          .invoke(listShopReviews, { slug })
          .then((r) => this.reviews.set(r))
          .catch(() => this.reviews.set([]));
      });
    });
  }

  protected toggle(e: ShopEventView): void {
    signupToggle(this.api, this.snack, this.i18n, e, (next) =>
      this.events.update((list) => list.map((x) => (x.id === next.id ? next : x))),
    );
  }
}
