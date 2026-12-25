import { StarRating } from './star-rating';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../api/api';
import { listFriendsWithItem } from '../api/fn/people-controller/list-friends-with-item';
import { FriendWithItemView } from '../api/models/friend-with-item-view';
import { Avatar } from './avatar';

/** Las amistades que tienen, siguen o quieren este item (ADR-193). Sin ninguna, no sale. */
@Component({
  selector: 'hc-item-friends',
  imports: [StarRating, Avatar, RouterLink, TranslocoDirective],
  template: `
    @if (friends().length) {
      <section *transloco="let t">
        <h2>{{ t('people.friendsHere') }}</h2>
        <ul>
          @for (f of friends(); track f.username) {
            <li>
              <a [routerLink]="['/u', f.username]">
                <hc-avatar
                  [url]="f.avatarUrl"
                  [frame]="f.avatarFrame"
                  [name]="f.displayName || f.username"
                />
                <span>
                  <strong>{{ f.displayName || f.username }}</strong>
                  <small>
                    @if (f.status) {
                      {{ f.status }}
                    } @else {
                      {{ t(f.owns ? 'people.owns' : 'people.wants') }}
                    }
                    @if (f.rating) {
                      · <hc-rating [value]="f.rating" />
                    }
                  </small>
                </span>
              </a>
            </li>
          }
        </ul>
      </section>
    }
  `,
  styles: `
    :host:empty {
      display: none;
    }
    h2 {
      font: var(--mat-sys-title-medium);
      margin: 0 0 8px;
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
      display: flex;
      flex-wrap: wrap;
      gap: 8px 20px;
    }
    a {
      display: flex;
      align-items: center;
      gap: 8px;
      min-height: 44px;
      color: inherit;
      text-decoration: none;
    }
    small {
      display: block;
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class ItemFriends {
  private readonly api = inject(Api);
  readonly itemId = input.required<string>();
  protected readonly friends = signal<FriendWithItemView[]>([]);

  constructor() {
    effect(() => {
      const id = this.itemId();
      untracked(() => {
        this.friends.set([]);
        this.api
          .invoke(listFriendsWithItem, { id })
          .then((f) => id === this.itemId() && this.friends.set(f))
          .catch(() => undefined);
      });
    });
  }
}
