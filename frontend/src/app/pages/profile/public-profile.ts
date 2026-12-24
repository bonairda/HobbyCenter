import { OutOf5 } from '../../shared/star-rating';
import { SmallImage } from '../../shared/small-image';
import { KeepTab } from '../../shared/back-link';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatMenuModule } from '@angular/material/menu';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatIconModule } from '@angular/material/icon';
import { MatTabsModule } from '@angular/material/tabs';
import { getUserCollection } from '../../api/fn/collection-controller/get-user-collection';
import { getUserWishlist } from '../../api/fn/collection-controller/get-user-wishlist';
import { listUserDashboards } from '../../api/fn/dashboards-controller/list-user-dashboards';
import { listUserLists } from '../../api/fn/lists-controller/list-user-lists';
import { DashboardSummaryView } from '../../api/models/dashboard-summary-view';
import { ListSummaryView } from '../../api/models/list-summary-view';
import { PublicUserItemView } from '../../api/models/public-user-item-view';
import { ItemCard } from '../../shared/item-card';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { HobbyChips, hobbyFilter, tallyBy } from '../../shared/hobby-filter';
import { Api } from '../../api/api';
import { MessageButton } from '../../shared/message-button';
import { acceptFriendRequest } from '../../api/fn/social-controller/accept-friend-request';
import { blockUser } from '../../api/fn/social-controller/block-user';
import { cancelFriendRequest } from '../../api/fn/social-controller/cancel-friend-request';
import { followUser } from '../../api/fn/social-controller/follow-user';
import { publicProfile } from '../../api/fn/me-controller/public-profile';
import { removeFriend } from '../../api/fn/social-controller/remove-friend';
import { sendFriendRequest } from '../../api/fn/social-controller/send-friend-request';
import { unblockUser } from '../../api/fn/social-controller/unblock-user';
import { unfollowUser } from '../../api/fn/social-controller/unfollow-user';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { InCommon } from '../../shared/in-common';
import { ActivityList } from '../../shared/activity-list';
import { PublicProfileView } from '../../api/models/public-profile-view';
import { LanguageService } from '../../core/i18n/language.service';
import { Dialogs } from '../../shared/dialogs';
import { ReportDialog } from '../../shared/report-button';
import { MatDialog } from '@angular/material/dialog';

type SocialAction =
  'follow' | 'unfollow' | 'request' | 'cancel' | 'accept' | 'unfriend' | 'block' | 'unblock';

/** Perfil público /u/:username (respeta la visibilidad del perfil). */
import { EmptyState } from '../../shared/states';
@Component({
  selector: 'hc-public-profile',
  imports: [
    OutOf5,
    SmallImage,
    HobbyChips,
    KeepTab,
    MessageButton,
    EmptyState,
    DatePipe,
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatIconModule,
    MatMenuModule,
    MatTabsModule,
    TranslocoDirective,
    ItemCard,
    InCommon,
    ActivityList,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (notFound()) {
        <h1>{{ t('notFound.title') }}</h1>
      } @else if (profile(); as p) {
        <mat-card appearance="outlined" class="card">
          <div
            class="banner"
            [style.background-image]="p.bannerUrl ? 'url(' + p.bannerUrl + ')' : null"
          ></div>
          <mat-card-content>
            <div class="head">
              @if (p.avatarUrl) {
                <img class="avatar" [src]="p.avatarUrl | smallImage" alt="" />
              } @else {
                <div class="avatar" aria-hidden="true">
                  {{ (p.displayName || p.username).charAt(0).toUpperCase() }}
                </div>
              }
              <div>
                <h1>
                  {{ p.displayName || p.username }}
                  @if (p.supporter) {
                    <a
                      class="supporter"
                      routerLink="/premium"
                      [attr.aria-label]="t('profile.supporter')"
                      [title]="t('profile.supporter')"
                    >
                      <mat-icon inline>workspace_premium</mat-icon>
                    </a>
                  }
                </h1>
                <p class="handle">&#64;{{ p.username }}</p>
              </div>
            </div>
            @if (p.followers !== undefined && p.followers !== null) {
              <p class="counts">
                <span class="stat">{{ t('profile.followers', { count: p.followers }) }}</span>
                <span class="stat">{{ t('profile.following', { count: p.following }) }}</span>
                <span class="stat">{{ t('profile.friends', { count: p.friends }) }}</span>
              </p>
            }
            @if (auth.isAuthenticated() && !p.relation.self) {
              @let r = p.relation;
              <div class="social">
                @if (r.blocking) {
                  <button mat-stroked-button (click)="act('unblock')">
                    <mat-icon>block</mat-icon>{{ t('friends.unblock') }}
                  </button>
                } @else if (!r.blockedBy) {
                  @if (r.following) {
                    <button mat-stroked-button (click)="act('unfollow')">
                      <mat-icon>check</mat-icon>{{ t('profile.followingAction') }}
                    </button>
                  } @else {
                    <button mat-flat-button (click)="act('follow')">
                      <mat-icon>person_add</mat-icon
                      >{{ t(r.followedBy ? 'profile.followBack' : 'profile.follow') }}
                    </button>
                  }
                  @switch (r.friendship) {
                    @case ('FRIENDS') {
                      <button mat-stroked-button [matMenuTriggerFor]="friendMenu">
                        <mat-icon>group</mat-icon>{{ t('profile.friendsAction') }}
                      </button>
                      <mat-menu #friendMenu="matMenu">
                        <button mat-menu-item (click)="act('unfriend')">
                          {{ t('friends.remove') }}
                        </button>
                      </mat-menu>
                    }
                    @case ('OUTGOING') {
                      <button mat-stroked-button (click)="act('cancel')">
                        <mat-icon>schedule</mat-icon>{{ t('profile.requestSent') }}
                      </button>
                    }
                    @case ('INCOMING') {
                      <button mat-flat-button (click)="act('accept')">
                        <mat-icon>group_add</mat-icon>{{ t('profile.acceptRequest') }}
                      </button>
                    }
                    @default {
                      <button mat-stroked-button (click)="act('request')">
                        <mat-icon>group_add</mat-icon>{{ t('profile.addFriend') }}
                      </button>
                    }
                  }
                }
                @if (!r.blocking && !r.blockedBy) {
                  <hc-message-button [username]="p.username" />
                }
                @if (!r.blocking) {
                  <button
                    mat-icon-button
                    [matMenuTriggerFor]="moreMenu"
                    [attr.aria-label]="t('activity.more')"
                  >
                    <mat-icon>more_vert</mat-icon>
                  </button>
                  <mat-menu #moreMenu="matMenu">
                    <button mat-menu-item (click)="act('block')">
                      <mat-icon>block</mat-icon>{{ t('profile.block') }}
                    </button>
                    <button mat-menu-item (click)="reportUser(p.id)">
                      <mat-icon>flag</mat-icon>{{ t('report.action') }}
                    </button>
                  </mat-menu>
                }
              </div>
            }
            @if (auth.isAuthenticated() && p.relation.self) {
              <div class="social">
                <a mat-flat-button routerLink="/settings/profile"
                  ><mat-icon>edit</mat-icon>{{ t('profile.editMine') }}</a
                >
              </div>
            }
            @if (p.restricted) {
              <p class="notice info"><mat-icon>lock</mat-icon> {{ t('profile.restricted') }}</p>
            } @else {
              @if (p.bio) {
                <p class="bio">{{ p.bio }}</p>
              }
              <p class="facts">
                @if (p.location) {
                  <span><mat-icon inline>place</mat-icon> {{ p.location }}</span>
                }
                @if (p.memberSince) {
                  <span>
                    <mat-icon inline>calendar_month</mat-icon>
                    {{
                      t('profile.memberSince', {
                        date: (p.memberSince | date: 'longDate' : undefined : language.current()),
                      })
                    }}
                  </span>
                }
              </p>
              @if (auth.isAuthenticated() && !p.relation.self) {
                <hc-in-common [username]="p.username" />
              }
              <div class="profile-links">
                <a mat-stroked-button [routerLink]="['/u', p.username, 'stats']">
                  <mat-icon>insights</mat-icon>{{ t('stats.link') }}
                </a>
                <a mat-stroked-button [routerLink]="['/u', p.username, 'feedback']">
                  <mat-icon>storefront</mat-icon>{{ t('market.reputation') }}
                </a>
              </div>
            }
          </mat-card-content>
        </mat-card>

        @if (!p.restricted) {
          <mat-tab-group
            hcKeepTab
            class="tabs"
            animationDuration="0ms"
            (selectedIndexChange)="loadTab($event)"
          >
            @for (tab of tabs; track tab) {
              <mat-tab [label]="t('profile.tabs.' + tab)">
                @if (privateTabs().includes(tab)) {
                  <p class="notice info">
                    <mat-icon>lock</mat-icon> {{ t('profile.privateSection') }}
                  </p>
                } @else if (tab === 'activity') {
                  <div class="activity"><hc-activity-list [username]="p.username" /></div>
                } @else if (tab === 'dashboards') {
                  @if (dashboards().length === 0) {
                    <hc-empty-state
                      compact
                      icon="dashboard"
                      [title]="t('profile.emptyDashboards')"
                    />
                  }
                  <ul class="lists">
                    @for (d of dashboards(); track d.id) {
                      <li>
                        <a [routerLink]="['/d', d.id]">{{ d.name }}</a>
                        <span class="meta">{{ d.hobbyName || t('dashboard.home') }}</span>
                      </li>
                    }
                  </ul>
                } @else if (tab === 'lists') {
                  <hc-hobby-chips [filter]="filter" general="hobbyFilter.several" />
                  @if (lists().length === 0) {
                    <hc-empty-state
                      compact
                      icon="format_list_bulleted"
                      [title]="t('profile.emptyLists')"
                    />
                  }
                  <ul class="lists">
                    @for (l of filter.only(lists(), listHobby); track l.id) {
                      <li>
                        <a [routerLink]="['/lists', l.id]">{{ l.name }}</a>
                        <span class="meta">{{ t('lists.count', { count: l.itemCount }) }}</span>
                      </li>
                    }
                  </ul>
                } @else {
                  @let shelf = tab === 'collection' ? collection() : wishlist();
                  <hc-hobby-chips [filter]="filter" />
                  @if (shelf.length === 0) {
                    <hc-empty-state compact icon="inventory_2" [title]="t('profile.emptyShelf')" />
                  }
                  <div class="grid">
                    @for (u of filter.only(shelf, itemHobby).slice(0, limit()); track u.item.id) {
                      <hc-item-card [item]="u.item">
                        @if (u.personalRating) {
                          <span class="badge"
                            >★ {{ u.personalRating | outOf5: language.current() }}</span
                          >
                        }
                      </hc-item-card>
                    }
                  </div>
                  @if (filter.only(shelf, itemHobby).length > limit()) {
                    <p class="more-items">
                      <button mat-stroked-button (click)="limit.set(limit() + 48)">
                        {{ t('catalog.more') }}
                      </button>
                    </p>
                  }
                }
              </mat-tab>
            }
          </mat-tab-group>
        }
      }
    </ng-container>
  `,
  styles: `
    .more-items {
      text-align: center;
      margin: 16px 0;
    }
    .profile-links {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
    .supporter {
      color: #b8860b;
      margin-left: 4px;
      text-decoration: none;
      vertical-align: middle;
    }
    .card {
      overflow: hidden;
    }
    /* Portada: la imagen del usuario o un degradado con su color */
    .banner {
      height: 160px;
      background:
        center / cover no-repeat,
        linear-gradient(
          135deg,
          var(--mat-sys-primary-container),
          var(--mat-sys-tertiary-container)
        );
    }
    .head {
      display: flex;
      gap: 16px;
      align-items: flex-end;
      margin-top: -48px;
    }
    .avatar {
      width: 96px;
      height: 96px;
      object-fit: cover;
      border: 4px solid var(--mat-sys-surface);
      box-shadow: var(--mat-sys-level2);
      flex: none;
      border-radius: 50%;
      display: grid;
      place-items: center;
      font: var(--mat-sys-headline-medium);
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
    h1 {
      font: var(--mat-sys-headline-small);
      margin: 0;
    }
    .counts {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
    .stat {
      padding: 4px 12px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-surface-container-high);
      font: var(--mat-sys-label-large);
    }
    .handle {
      color: var(--mat-sys-on-surface-variant);
      margin: 0;
    }
    .bio {
      white-space: pre-line;
      margin-top: 16px;
    }
    .tabs {
      margin-top: 24px;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(160px, 1fr));
      gap: 16px;
      padding: 16px 0;
    }
    .empty {
      color: var(--mat-sys-on-surface-variant);
      padding: 16px 0;
    }
    .lists {
      list-style: none;
      padding: 8px 0;
      li {
        padding: 8px 0;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
        display: flex;
        justify-content: space-between;
      }
    }
    .meta {
      color: var(--mat-sys-on-surface-variant);
    }
    .badge {
      font: var(--mat-sys-label-small);
      margin-top: 4px;
    }
    .counts {
      margin: 12px 0 0;
    }
    .social {
      display: flex;
      gap: 8px;
      flex-wrap: wrap;
      align-items: center;
      margin-top: 12px;
    }
    .activity {
      padding: 16px 0;
    }
    .facts {
      display: flex;
      gap: 16px;
      flex-wrap: wrap;
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class PublicProfile {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly auth = inject(AuthService);
  protected readonly language = inject(LanguageService);
  private readonly dialogs = inject(Dialogs);
  private readonly dialog = inject(MatDialog);
  readonly username = input.required<string>();
  protected readonly profile = signal<PublicProfileView | null>(null);
  protected readonly notFound = signal(false);
  protected readonly tabs = ['activity', 'collection', 'wishlist', 'lists', 'dashboards'] as const;
  protected readonly collection = signal<PublicUserItemView[]>([]);
  protected readonly wishlist = signal<PublicUserItemView[]>([]);
  protected readonly lists = signal<ListSummaryView[]>([]);
  protected readonly dashboards = signal<DashboardSummaryView[]>([]);
  protected readonly privateTabs = signal<string[]>([]);
  private readonly tab = signal(0);
  /** Cuántas tarjetas se pintan: las colecciones pueden ser largas. */
  protected readonly limit = signal(48);
  protected readonly listHobby = (l: ListSummaryView) => l.hobby;
  protected readonly itemHobby = (u: PublicUserItemView) => u.item.hobby;
  /** Estanterías y listas, de un hobby cada vez (ADR-192). */
  protected readonly filter = hobbyFilter({
    remember: 'profile',
    counts: computed(() => {
      switch (this.tabs[this.tab()]) {
        case 'lists':
          return tallyBy(this.lists(), this.listHobby);
        case 'collection':
          return tallyBy(this.collection(), this.itemHobby);
        case 'wishlist':
          return tallyBy(this.wishlist(), this.itemHobby);
        default:
          return null;
      }
    }),
    general: 'if-any',
  });

  constructor() {
    effect(() => {
      const username = this.username();
      untracked(() => this.reload(username));
    });
  }

  private reload(username: string): void {
    this.notFound.set(false);
    this.privateTabs.set([]);
    this.api
      .invoke(publicProfile, { username })
      .then((p) => this.profile.set(p))
      .catch(() => this.notFound.set(true));
  }

  /** Acciones sociales sobre el perfil; después se recarga la relación. */
  protected reportUser(id: string): void {
    this.dialog.open(ReportDialog, { data: { type: 'USER', id } });
  }

  protected async act(action: SocialAction): Promise<void> {
    const p = this.profile();
    if (!p) return;
    const username = p.username;
    const name = p.displayName || p.username;
    if (
      action === 'block' &&
      !(await this.dialogs.confirm(this.i18n.translate('profile.blockConfirm', { name }), {
        danger: true,
      }))
    )
      return;
    if (
      action === 'unfriend' &&
      !(await this.dialogs.confirm(this.i18n.translate('friends.removeConfirm', { name }), {
        danger: true,
      }))
    )
      return;
    const requestId = p.relation.friendRequestId ?? '';
    const calls: Record<SocialAction, () => Promise<unknown>> = {
      follow: () => this.api.invoke(followUser, { username }),
      unfollow: () => this.api.invoke(unfollowUser, { username }),
      request: () => this.api.invoke(sendFriendRequest, { body: { username } }),
      cancel: () => this.api.invoke(cancelFriendRequest, { id: requestId }),
      accept: () => this.api.invoke(acceptFriendRequest, { id: requestId }),
      unfriend: () => this.api.invoke(removeFriend, { username }),
      block: () => this.api.invoke(blockUser, { username }),
      unblock: () => this.api.invoke(unblockUser, { username }),
    };
    calls[action]()
      .then(() => this.reload(username))
      .catch((e) =>
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 }),
      );
  }

  /** Carga cada pestaña al abrirla; 403 = sección privada. */
  protected loadTab(index: number): void {
    const username = this.username();
    const tab = this.tabs[index];
    this.tab.set(index);
    this.limit.set(48);
    const hide = () => this.privateTabs.update((t) => (t.includes(tab) ? t : [...t, tab]));
    if (tab === 'activity') {
      return;
    } else if (tab === 'lists') {
      this.api
        .invoke(listUserLists, { username })
        .then((l) => this.lists.set(l))
        .catch(hide);
    } else if (tab === 'dashboards') {
      this.api
        .invoke(listUserDashboards, { username })
        .then((d) => this.dashboards.set(d))
        .catch(hide);
    } else {
      const fn = tab === 'collection' ? getUserCollection : getUserWishlist;
      this.api
        .invoke(fn, { username, size: 100 })
        .then(async (p) => {
          const shelf = tab === 'collection' ? this.collection : this.wishlist;
          shelf.set(p.content);
          // El resto, para saber de qué hobbies es (hasta 1.000)
          const last = Math.min(Math.ceil(p.totalElements / 100), 10);
          for (let page = 1; page < last && username === this.username(); page++) {
            const next = await this.api.invoke(fn, { username, page, size: 100 });
            shelf.update((list) => [...list, ...next.content]);
          }
        })
        .catch(hide);
    }
  }
}
