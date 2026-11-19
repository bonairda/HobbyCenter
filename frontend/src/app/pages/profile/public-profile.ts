import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { MatTabsModule } from '@angular/material/tabs';
import { getUserCollection, getUserWishlist, listUserDashboards, listUserLists } from '../../api/functions';
import { DashboardSummaryView } from '../../api/models/dashboard-summary-view';
import { ListSummaryView } from '../../api/models/list-summary-view';
import { PublicUserItemView } from '../../api/models/public-user-item-view';
import { ItemCard } from '../../shared/item-card';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { publicProfile } from '../../api/functions';
import { PublicProfileView } from '../../api/models/public-profile-view';
import { LanguageService } from '../../core/i18n/language.service';

/** Perfil público /u/:username (respeta la visibilidad del perfil). */
@Component({
  selector: 'hc-public-profile',
  imports: [DatePipe, RouterLink, MatCardModule, MatIconModule, MatTabsModule, TranslocoDirective, ItemCard],
  template: `
    <ng-container *transloco="let t">
      @if (notFound()) {
        <h1>{{ t('notFound.title') }}</h1>
      } @else if (profile(); as p) {
        <mat-card appearance="outlined" class="card">
          <mat-card-content>
            <div class="head">
              <div class="avatar" aria-hidden="true">{{ (p.displayName || p.username).charAt(0).toUpperCase() }}</div>
              <div>
                <h1>{{ p.displayName || p.username }}</h1>
                <p class="handle">&#64;{{ p.username }}</p>
              </div>
            </div>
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
                    {{ t('profile.memberSince', { date: (p.memberSince | date: 'longDate' : undefined : language.current()) }) }}
                  </span>
                }
              </p>
            }
          </mat-card-content>
        </mat-card>

        @if (!p.restricted) {
          <mat-tab-group class="tabs" animationDuration="0ms" (selectedIndexChange)="loadTab($event)">
            @for (tab of tabs; track tab) {
              <mat-tab [label]="t('profile.tabs.' + tab)">
                @if (privateTabs().includes(tab)) {
                  <p class="notice info"><mat-icon>lock</mat-icon> {{ t('profile.privateSection') }}</p>
                } @else if (tab === 'dashboards') {
                  @if (dashboards().length === 0) {
                    <p class="empty">{{ t('profile.emptyDashboards') }}</p>
                  }
                  <ul class="lists">
                    @for (d of dashboards(); track d.id) {
                      <li>
                        <a [routerLink]="['/d', d.id]">{{ d.name }}</a>
                        <span class="meta">{{ d.hobbyName || t('dashboard.allHobbies') }}</span>
                      </li>
                    }
                  </ul>
                } @else if (tab === 'lists') {
                  @if (lists().length === 0) {
                    <p class="empty">{{ t('profile.emptyLists') }}</p>
                  }
                  <ul class="lists">
                    @for (l of lists(); track l.id) {
                      <li>
                        <a [routerLink]="['/lists', l.id]">{{ l.name }}</a>
                        <span class="meta">{{ t('lists.count', { count: l.itemCount }) }}</span>
                      </li>
                    }
                  </ul>
                } @else {
                  @let shelf = tab === 'collection' ? collection() : wishlist();
                  @if (shelf.length === 0) {
                    <p class="empty">{{ t('profile.emptyShelf') }}</p>
                  }
                  <div class="grid">
                    @for (u of shelf; track u.item.id) {
                      <hc-item-card [item]="u.item">
                        @if (u.personalRating) {
                          <span class="badge">★ {{ u.personalRating }}</span>
                        }
                      </hc-item-card>
                    }
                  </div>
                }
              </mat-tab>
            }
          </mat-tab-group>
        }
      }
    </ng-container>
  `,
  styles: `
    .card {
      max-width: 640px;
    }
    .head {
      display: flex;
      gap: 16px;
      align-items: center;
    }
    .avatar {
      width: 64px;
      height: 64px;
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
  protected readonly language = inject(LanguageService);
  readonly username = input.required<string>();
  protected readonly profile = signal<PublicProfileView | null>(null);
  protected readonly notFound = signal(false);
  protected readonly tabs = ['collection', 'wishlist', 'lists', 'dashboards'] as const;
  protected readonly collection = signal<PublicUserItemView[]>([]);
  protected readonly wishlist = signal<PublicUserItemView[]>([]);
  protected readonly lists = signal<ListSummaryView[]>([]);
  protected readonly dashboards = signal<DashboardSummaryView[]>([]);
  protected readonly privateTabs = signal<string[]>([]);

  constructor() {
    effect(() => {
      const username = this.username();
      untracked(() => {
        this.notFound.set(false);
        this.privateTabs.set([]);
        this.api
          .invoke(publicProfile, { username })
          .then((p) => {
            this.profile.set(p);
            if (!p.restricted) this.loadTab(0);
          })
          .catch(() => this.notFound.set(true));
      });
    });
  }

  /** Carga cada pestaña al abrirla; 403 = sección privada. */
  protected loadTab(index: number): void {
    const username = this.username();
    const tab = this.tabs[index];
    const hide = () => this.privateTabs.update((t) => (t.includes(tab) ? t : [...t, tab]));
    if (tab === 'lists') {
      this.api.invoke(listUserLists, { username }).then((l) => this.lists.set(l)).catch(hide);
    } else if (tab === 'dashboards') {
      this.api.invoke(listUserDashboards, { username }).then((d) => this.dashboards.set(d)).catch(hide);
    } else {
      const fn = tab === 'collection' ? getUserCollection : getUserWishlist;
      this.api
        .invoke(fn, { username, size: 100 })
        .then((p) => (tab === 'collection' ? this.collection : this.wishlist).set(p.content))
        .catch(hide);
    }
  }
}
