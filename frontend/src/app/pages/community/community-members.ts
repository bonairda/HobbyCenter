import { KeepTab } from '../../shared/back-link';
import { BackLink } from '../../shared/back-link';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTabsModule } from '@angular/material/tabs';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getCommunity } from '../../api/fn/community-controller/get-community';
import { listCommunityMembers } from '../../api/fn/community-controller/list-community-members';
import { removeCommunityMember } from '../../api/fn/community-controller/remove-community-member';
import { updateCommunityMember } from '../../api/fn/community-controller/update-community-member';
import { CommunityMemberView } from '../../api/models/community-member-view';
import { CommunityView } from '../../api/models/community-view';
import { problemKey } from '../../core/errors/problem';

/** Miembros de una comunidad (/c/:slug/members); solicitudes y expulsados para quien modera. */
@Component({
  selector: 'hc-community-members',
  imports: [
    KeepTab,
    BackLink,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    MatTabsModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (c(); as c) {
        <a class="back" [hcBack]="['/c', c.slug]"
          ><mat-icon inline>arrow_back</mat-icon> {{ c.name }}</a
        >
        <h1 class="page-title">{{ t('community.membersTitle') }}</h1>
        <mat-tab-group hcKeepTab animationDuration="0ms" (selectedIndexChange)="select($event)">
          <mat-tab [label]="t('community.tabs.ACTIVE')" />
          @if (c.canModerate) {
            <mat-tab [label]="t('community.tabs.PENDING')" />
            <mat-tab [label]="t('community.tabs.BANNED')" />
          }
        </mat-tab-group>
        <ul class="people">
          @for (m of members(); track m.user.username) {
            <li>
              <a class="person" [routerLink]="['/u', m.user.username]">
                <strong>{{ m.user.displayName || m.user.username }}</strong>
                <small>&#64;{{ m.user.username }}</small>
              </a>
              @if (m.role !== 'MEMBER') {
                <span class="tag">{{ t('community.role.' + m.role) }}</span>
              }
              @if (c.canModerate && m.role !== 'OWNER') {
                @switch (m.status) {
                  @case ('PENDING') {
                    <button mat-flat-button (click)="update(m, { status: 'ACTIVE' })">
                      {{ t('friends.accept') }}
                    </button>
                    <button mat-button (click)="remove(m)">{{ t('friends.decline') }}</button>
                  }
                  @case ('BANNED') {
                    <button mat-button (click)="update(m, { status: 'ACTIVE' })">
                      {{ t('community.unban') }}
                    </button>
                  }
                  @default {
                    <button
                      mat-icon-button
                      [matMenuTriggerFor]="menu"
                      [attr.aria-label]="t('community.manage')"
                    >
                      <mat-icon>more_vert</mat-icon>
                    </button>
                    <mat-menu #menu="matMenu">
                      @if (c.isOwner) {
                        @if (m.role === 'MEMBER') {
                          <button mat-menu-item (click)="update(m, { role: 'MODERATOR' })">
                            {{ t('community.makeModerator') }}
                          </button>
                        } @else {
                          <button mat-menu-item (click)="update(m, { role: 'MEMBER' })">
                            {{ t('community.removeModerator') }}
                          </button>
                        }
                      }
                      <button mat-menu-item (click)="remove(m)">{{ t('community.kick') }}</button>
                      <button mat-menu-item (click)="update(m, { status: 'BANNED' })">
                        {{ t('community.ban') }}
                      </button>
                    </mat-menu>
                  }
                }
              }
            </li>
          } @empty {
            <li class="empty-item">
              <p class="muted">{{ t('community.noMembers') }}</p>
            </li>
          }
        </ul>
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
      flex-direction: column;
      color: inherit;
      text-decoration: none;
      small {
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .tag {
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      font: var(--mat-sys-label-small);
    }
  `,
})
export class CommunityMembers {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  readonly slug = input.required<string>();
  protected readonly c = signal<CommunityView | null>(null);
  protected readonly members = signal<CommunityMemberView[]>([]);
  private status = 'ACTIVE';

  constructor() {
    effect(() => {
      const slug = this.slug();
      untracked(() => {
        this.api.invoke(getCommunity, { slug }).then((c) => this.c.set(c));
        this.load();
      });
    });
  }

  protected select(index: number): void {
    this.status = ['ACTIVE', 'PENDING', 'BANNED'][index];
    this.load();
  }

  private load(): void {
    this.api
      .invoke(listCommunityMembers, { slug: this.slug(), status: this.status })
      .then((m) => this.members.set(m))
      .catch(() => this.members.set([]));
  }

  protected update(m: CommunityMemberView, body: { role?: string; status?: string }): void {
    this.api
      .invoke(updateCommunityMember, { slug: this.slug(), username: m.user.username, body })
      .then(() => this.load())
      .catch((e) => this.error(e));
  }

  protected remove(m: CommunityMemberView): void {
    this.api
      .invoke(removeCommunityMember, { slug: this.slug(), username: m.user.username })
      .then(() => this.load())
      .catch((e) => this.error(e));
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
