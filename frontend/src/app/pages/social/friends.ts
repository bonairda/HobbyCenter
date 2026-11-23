import { Component, inject, OnInit, signal } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTabsModule } from '@angular/material/tabs';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import {
  acceptFriendRequest,
  cancelFriendRequest,
  declineFriendRequest,
  listFollowers,
  listFollowing,
  listFriendRequests,
  listMyBlocks,
  listMyFriends,
  removeFriend,
  unblockUser,
  unfollowUser,
} from '../../api/functions';
import { FriendRequestsView } from '../../api/models/friend-requests-view';
import { FriendView } from '../../api/models/friend-view';
import { UserSummaryView } from '../../api/models/user-summary-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { Dialogs } from '../../shared/dialogs';

/** Amigos, solicitudes, seguidos, seguidores y bloqueados (/friends). */
@Component({
  selector: 'hc-friends',
  imports: [NgTemplateOutlet, RouterLink, MatButtonModule, MatIconModule, MatTabsModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('friends.title') }}</h1>
      <mat-tab-group animationDuration="0ms">
        <mat-tab [label]="t('friends.tabs.friends', { count: friends().length })">
          <ul class="people">
            @for (f of friends(); track f.user.username) {
              <li>
                <ng-container *ngTemplateOutlet="person; context: { $implicit: f.user }" />
                <button mat-button (click)="unfriend(f.user)">{{ t('friends.remove') }}</button>
              </li>
            } @empty {
              <p class="empty">{{ t('friends.noFriends') }}</p>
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
              <p class="empty">{{ t('friends.noIncoming') }}</p>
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
              <p class="empty">{{ t('friends.noOutgoing') }}</p>
            }
          </ul>
        </mat-tab>
        <mat-tab [label]="t('friends.tabs.following')">
          <ul class="people">
            @for (u of following(); track u.username) {
              <li>
                <ng-container *ngTemplateOutlet="person; context: { $implicit: u }" />
                <button mat-button (click)="unfollow(u)">{{ t('friends.unfollow') }}</button>
              </li>
            } @empty {
              <p class="empty">{{ t('friends.noFollowing') }}</p>
            }
          </ul>
        </mat-tab>
        <mat-tab [label]="t('friends.tabs.followers')">
          <ul class="people">
            @for (u of followers(); track u.username) {
              <li><ng-container *ngTemplateOutlet="person; context: { $implicit: u }" /></li>
            } @empty {
              <p class="empty">{{ t('friends.noFollowers') }}</p>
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
              <p class="empty">{{ t('friends.noBlocked') }}</p>
            }
          </ul>
        </mat-tab>
      </mat-tab-group>

      <ng-template #person let-u>
        <a class="person" [routerLink]="['/u', u.username]">
          <span class="avatar" aria-hidden="true">
            @if (u.avatarUrl) {
              <img [src]="u.avatarUrl" alt="" />
            } @else {
              {{ (u.displayName || u.username).charAt(0).toUpperCase() }}
            }
          </span>
          <span class="names">
            <strong>{{ u.displayName || u.username }}</strong>
            <small>&#64;{{ u.username }}</small>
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

  ngOnInit(): void {
    this.reload();
  }

  private reload(): void {
    const username = this.auth.me()?.username;
    this.api.invoke(listMyFriends).then((f) => this.friends.set(f));
    this.api.invoke(listFriendRequests).then((r) => this.requests.set(r));
    this.api.invoke(listMyBlocks).then((b) => this.blocked.set(b));
    if (username) {
      this.api.invoke(listFollowing, { username, size: 100 }).then((p) => this.following.set(p.content));
      this.api.invoke(listFollowers, { username, size: 100 }).then((p) => this.followers.set(p.content));
    }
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
    if (!(await this.dialogs.confirm(this.i18n.translate('friends.removeConfirm', { name: u.displayName || u.username }), { danger: true }))) return;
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
      .catch((e) => this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 }));
  }
}
