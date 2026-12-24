import { SmallImage } from '../../shared/small-image';
import { KeepTab } from '../../shared/back-link';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTabsModule } from '@angular/material/tabs';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { acceptFriendRequest } from '../../api/fn/social-controller/accept-friend-request';
import { cancelFriendRequest } from '../../api/fn/social-controller/cancel-friend-request';
import { followUser } from '../../api/fn/social-controller/follow-user';
import { listPeopleSuggestions } from '../../api/fn/social-controller/list-people-suggestions';
import { searchPeople } from '../../api/fn/social-controller/search-people';
import { sendFriendRequest } from '../../api/fn/social-controller/send-friend-request';
import { declineFriendRequest } from '../../api/fn/social-controller/decline-friend-request';
import { listFollowers } from '../../api/fn/social-controller/list-followers';
import { listFollowing } from '../../api/fn/social-controller/list-following';
import { listFriendRequests } from '../../api/fn/social-controller/list-friend-requests';
import { listMyBlocks } from '../../api/fn/social-controller/list-my-blocks';
import { listMyFriends } from '../../api/fn/social-controller/list-my-friends';
import { removeFriend } from '../../api/fn/social-controller/remove-friend';
import { unblockUser } from '../../api/fn/social-controller/unblock-user';
import { unfollowUser } from '../../api/fn/social-controller/unfollow-user';
import { FriendRequestsView } from '../../api/models/friend-requests-view';
import { FriendView } from '../../api/models/friend-view';
import { UserSummaryView } from '../../api/models/user-summary-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { Dialogs } from '../../shared/dialogs';
import { MessageButton } from '../../shared/message-button';
import { EmptyState } from '../../shared/states';
import { PersonView } from '../../api/models/person-view';

/** Amigos, solicitudes, seguidos, seguidores y bloqueados (/friends). */
@Component({
  selector: 'hc-friends',
  imports: [
    SmallImage,
    KeepTab,
    NgTemplateOutlet,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatTabsModule,
    TranslocoDirective,
    EmptyState,
    MessageButton,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('friends.title') }}</h1>

      <mat-form-field class="hc-search find">
        <mat-label>{{ t('friends.find') }}</mat-label>
        <mat-icon matPrefix>person_search</mat-icon>
        <input matInput #findBox (input)="find(findBox.value)" autocomplete="off" />
      </mat-form-field>
      @if (query().length >= 2) {
        <ul class="people">
          @for (p of results(); track p.user.username) {
            <li>
              <ng-container *ngTemplateOutlet="personRow; context: { $implicit: p }" />
            </li>
          } @empty {
            <li class="empty-item">
              <hc-empty-state compact icon="search_off" [title]="t('friends.noResults')" />
            </li>
          }
        </ul>
      } @else if (suggestions().length) {
        <section class="suggestions" aria-labelledby="sugg-title">
          <h2 id="sugg-title" class="section">{{ t('friends.suggestions') }}</h2>
          <ul class="people">
            @for (p of suggestions(); track p.user.username) {
              <li>
                <ng-container *ngTemplateOutlet="personRow; context: { $implicit: p }" />
              </li>
            }
          </ul>
        </section>
      }

      <mat-tab-group hcKeepTab animationDuration="0ms">
        <mat-tab [label]="t('friends.tabs.friends', { count: friends().length })">
          <ul class="people">
            @for (f of friends(); track f.user.username) {
              <li>
                <ng-container *ngTemplateOutlet="person; context: { $implicit: f.user }" />
                <hc-message-button compact [username]="f.user.username" />
                <button mat-button (click)="unfriend(f.user)">{{ t('friends.remove') }}</button>
              </li>
            } @empty {
              <li class="empty-item">
                <hc-empty-state compact icon="group" [title]="t('friends.noFriends')" />
              </li>
            }
          </ul>
        </mat-tab>
        <mat-tab [label]="t('friends.tabs.requests', { count: requests().incoming.length })">
          <h2 class="section">{{ t('friends.incoming') }}</h2>
          <ul class="people">
            @for (r of requests().incoming; track r.id) {
              <li>
                <ng-container *ngTemplateOutlet="person; context: { $implicit: r.user }" />
                <button mat-flat-button (click)="accept(r.id)">{{ t('friends.accept') }}</button>
                <button mat-button (click)="decline(r.id)">{{ t('friends.decline') }}</button>
              </li>
            } @empty {
              <li class="empty-item">
                <hc-empty-state compact icon="inbox" [title]="t('friends.noIncoming')" />
              </li>
            }
          </ul>
          <h2 class="section">{{ t('friends.outgoing') }}</h2>
          <ul class="people">
            @for (r of requests().outgoing; track r.id) {
              <li>
                <ng-container *ngTemplateOutlet="person; context: { $implicit: r.user }" />
                <button mat-button (click)="cancel(r.id)">{{ t('friends.cancel') }}</button>
              </li>
            } @empty {
              <li class="empty-item">
                <hc-empty-state compact icon="outbox" [title]="t('friends.noOutgoing')" />
              </li>
            }
          </ul>
        </mat-tab>
        <mat-tab [label]="t('friends.tabs.following') + ' (' + following().length + ')'">
          <ul class="people">
            @for (u of following(); track u.username) {
              <li>
                <ng-container *ngTemplateOutlet="person; context: { $implicit: u }" />
                <button mat-button (click)="unfollow(u)">{{ t('friends.unfollow') }}</button>
              </li>
            } @empty {
              <li class="empty-item">
                <hc-empty-state compact icon="person_search" [title]="t('friends.noFollowing')" />
              </li>
            }
          </ul>
        </mat-tab>
        <mat-tab [label]="t('friends.tabs.followers') + ' (' + followers().length + ')'">
          <ul class="people">
            @for (u of followers(); track u.username) {
              <li>
                <ng-container *ngTemplateOutlet="person; context: { $implicit: u }" />
                @if (!followingNames().has(u.username)) {
                  <button mat-stroked-button (click)="follow(u.username)">
                    <mat-icon>person_add</mat-icon>{{ t('friends.followBack') }}
                  </button>
                }
              </li>
            } @empty {
              <li class="empty-item">
                <hc-empty-state compact icon="groups" [title]="t('friends.noFollowers')" />
              </li>
            }
          </ul>
        </mat-tab>
        <mat-tab [label]="t('friends.tabs.blocked')">
          <ul class="people">
            @for (u of blocked(); track u.username) {
              <li>
                <ng-container *ngTemplateOutlet="person; context: { $implicit: u }" />
                <button mat-button (click)="unblock(u)">{{ t('friends.unblock') }}</button>
              </li>
            } @empty {
              <li class="empty-item">
                <hc-empty-state compact icon="block" [title]="t('friends.noBlocked')" />
              </li>
            }
          </ul>
        </mat-tab>
      </mat-tab-group>

      <ng-template #personRow let-p>
        <ng-container
          *ngTemplateOutlet="person; context: { $implicit: p.user, mutual: p.mutualFriends }"
        />
        @if (p.friend) {
          <span class="state"><mat-icon>group</mat-icon>{{ t('friends.isFriend') }}</span>
        } @else if (p.requested) {
          <span class="state">{{ t('friends.requested') }}</span>
        } @else {
          <button mat-button (click)="requestFriend(p)">{{ t('friends.addFriend') }}</button>
        }
        @if (!p.following) {
          <button mat-flat-button (click)="follow(p.user.username)">
            {{ t('friends.follow') }}
          </button>
        }
      </ng-template>

      <ng-template #person let-u let-mutual="mutual">
        <a class="person" [routerLink]="['/u', u.username]">
          <span class="avatar" aria-hidden="true">
            @if (u.avatarUrl) {
              <img [src]="u.avatarUrl | smallImage" alt="" />
            } @else {
              {{ (u.displayName || u.username).charAt(0).toUpperCase() }}
            }
          </span>
          <span class="names">
            <strong>{{ u.displayName || u.username }}</strong>
            <small
              >&#64;{{ u.username }}
              @if (mutual) {
                · {{ t('friends.mutual', { count: mutual }) }}
              }
            </small>
          </span>
        </a>
      </ng-template>
    </ng-container>
  `,
  styles: `
    .people {
      list-style: none;
      padding: 0;
      max-width: 720px;
      li {
        display: flex;
        align-items: center;
        gap: 8px;
        padding: 10px 0;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
      }
    }
    .person {
      flex: 1;
      display: flex;
      align-items: center;
      gap: 12px;
      color: inherit;
      text-decoration: none;
      min-width: 0;
    }
    .avatar {
      width: 40px;
      height: 40px;
      border-radius: 50%;
      display: grid;
      place-items: center;
      overflow: hidden;
      flex: none;
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
      img {
        width: 100%;
        height: 100%;
        object-fit: cover;
      }
    }
    .names {
      display: flex;
      flex-direction: column;
      small {
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .find {
      width: 100%;
      max-width: 560px;
    }
    .state {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-label-large);
      mat-icon {
        font-size: 18px;
        width: 18px;
        height: 18px;
      }
    }
    .suggestions {
      margin-bottom: 16px;
    }
    .section {
      font: var(--mat-sys-title-small);
      margin: 16px 0 0;
    }
    .empty {
      color: var(--mat-sys-on-surface-variant);
      padding: 12px 0;
    }
  `,
})
export class Friends implements OnInit {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);
  protected readonly friends = signal<FriendView[]>([]);
  protected readonly requests = signal<FriendRequestsView>({ incoming: [], outgoing: [] });
  protected readonly following = signal<UserSummaryView[]>([]);
  protected readonly followers = signal<UserSummaryView[]>([]);
  protected readonly blocked = signal<UserSummaryView[]>([]);
  protected readonly followingNames = computed(
    () => new Set(this.following().map((u) => u.username)),
  );
  protected readonly suggestions = signal<PersonView[]>([]);
  protected readonly results = signal<PersonView[]>([]);
  protected readonly query = signal('');
  private findTimer: ReturnType<typeof setTimeout> | undefined;
  private findId = 0;

  ngOnInit(): void {
    this.reload();
  }

  private reload(): void {
    const username = this.auth.me()?.username;
    this.api.invoke(listMyFriends).then((f) => this.friends.set(f));
    this.api.invoke(listFriendRequests).then((r) => this.requests.set(r));
    this.api.invoke(listMyBlocks).then((b) => this.blocked.set(b));
    this.api
      .invoke(listPeopleSuggestions)
      .then((p) => this.suggestions.set(p))
      .catch(() => this.suggestions.set([]));
    if (this.query().length >= 2) this.find(this.query());
    if (username) {
      this.api
        .invoke(listFollowing, { username, size: 100 })
        .then((p) => this.following.set(p.content));
      this.api
        .invoke(listFollowers, { username, size: 100 })
        .then((p) => this.followers.set(p.content));
    }
  }

  /** Buscar personas mientras se escribe (con una pequeña espera). */
  protected find(value: string): void {
    const q = value.trim();
    this.query.set(q);
    clearTimeout(this.findTimer);
    if (q.length < 2) {
      this.results.set([]);
      return;
    }
    this.findTimer = setTimeout(() => {
      const id = ++this.findId;
      this.api
        .invoke(searchPeople, { q })
        .then((r) => id === this.findId && this.results.set(r))
        .catch(() => this.results.set([]));
    }, 250);
  }

  protected follow(username: string): void {
    this.run(this.api.invoke(followUser, { username }), 'friends.followed');
  }

  protected requestFriend(p: PersonView): void {
    this.run(
      this.api.invoke(sendFriendRequest, { body: { username: p.user.username } }),
      'friends.requestSent',
    );
  }

  protected accept(id: string): void {
    this.run(this.api.invoke(acceptFriendRequest, { id }), 'friends.accepted');
  }

  protected decline(id: string): void {
    this.run(this.api.invoke(declineFriendRequest, { id }), 'friends.declined');
  }

  protected cancel(id: string): void {
    this.run(this.api.invoke(cancelFriendRequest, { id }));
  }

  protected async unfriend(u: UserSummaryView): Promise<void> {
    if (
      !(await this.dialogs.confirm(
        this.i18n.translate('friends.removeConfirm', { name: u.displayName || u.username }),
        { danger: true },
      ))
    )
      return;
    this.run(this.api.invoke(removeFriend, { username: u.username }));
  }

  protected unfollow(u: UserSummaryView): void {
    this.run(this.api.invoke(unfollowUser, { username: u.username }));
  }

  protected unblock(u: UserSummaryView): void {
    this.run(this.api.invoke(unblockUser, { username: u.username }));
  }

  private run(call: Promise<unknown>, message?: string): void {
    call
      .then(() => {
        if (message) this.snack.open(this.i18n.translate(message), undefined, { duration: 2500 });
        this.reload();
      })
      .catch((e) =>
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 }),
      );
  }
}
