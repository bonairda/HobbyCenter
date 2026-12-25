import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listFollowing } from '../../api/fn/social-controller/list-following';
import { listMyFriends } from '../../api/fn/social-controller/list-my-friends';
import { searchPeople } from '../../api/fn/social-controller/search-people';
import { UserSummaryView } from '../../api/models/user-summary-view';
import { AuthService } from '../../core/auth/auth.service';
import { Avatar } from '../../shared/avatar';

/**
 * A quién escribir (ADR-313): tus amistades y a quien sigues, o cualquiera buscándolo. Devuelve su
 * nombre de usuario.
 */
@Component({
  selector: 'hc-new-chat-dialog',
  imports: [
    FormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    Avatar,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('messages.new') }}</h2>
      <mat-dialog-content class="content">
        <mat-form-field class="hc-search" subscriptSizing="dynamic">
          <mat-label>{{ t('messages.searchPeople') }}</mat-label>
          <mat-icon matPrefix aria-hidden="true">search</mat-icon>
          <input
            matInput
            name="q"
            autocomplete="off"
            maxlength="60"
            [ngModel]="query()"
            (ngModelChange)="query.set($event)"
            cdkFocusInitial
          />
        </mat-form-field>
        @if (people(); as list) {
          <ul>
            @for (u of list; track u.username) {
              <li>
                <button type="button" (click)="ref.close(u.username)">
                  <hc-avatar
                    [url]="u.avatarUrl"
                    [name]="u.displayName || u.username"
                    [frame]="u.avatarFrame"
                    [size]="40"
                  />
                  <span class="who">
                    <strong>{{ u.displayName || u.username }}</strong>
                    <small>&#64;{{ u.username }}</small>
                  </span>
                </button>
              </li>
            } @empty {
              <li class="none">
                {{ t(searching() ? 'messages.nobody' : 'messages.noFriends') }}
              </li>
            }
          </ul>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button mat-dialog-close>{{ t('common.cancel') }}</button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      gap: 8px;
      width: min(420px, 78vw);
      height: min(420px, 55dvh);
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    li button {
      display: flex;
      align-items: center;
      gap: 12px;
      width: 100%;
      padding: 8px;
      border: 0;
      border-radius: var(--hc-radius-sm);
      background: none;
      color: inherit;
      font: inherit;
      text-align: start;
      cursor: pointer;
    }
    li button:hover,
    li button:focus-visible {
      background: color-mix(in srgb, var(--mat-sys-primary) 12%, transparent);
    }
    .who {
      min-width: 0;
      display: flex;
      flex-direction: column;
      overflow-wrap: anywhere;
    }
    small,
    .none {
      color: var(--mat-sys-on-surface-variant);
    }
    .none {
      padding: 16px 8px;
    }
  `,
})
export class NewChatDialog {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  protected readonly ref = inject(MatDialogRef<NewChatDialog, string>);
  protected readonly query = signal('');
  protected readonly searching = computed(() => this.query().trim().length >= 2);
  private readonly mine = signal<UserSummaryView[] | null>(null);
  private readonly found = signal<UserSummaryView[] | null>(null);
  protected readonly people = computed(() => (this.searching() ? this.found() : this.mine()));

  constructor() {
    void this.loadMine();
    effect((onCleanup) => {
      const q = this.query().trim();
      if (!this.searching()) return untracked(() => this.found.set(null));
      let stale = false;
      const wait = setTimeout(() => {
        this.api
          .invoke(searchPeople, { q })
          .then((r) => !stale && this.found.set(r.map((p) => p.user)))
          .catch(() => !stale && this.found.set([]));
      }, 250);
      onCleanup(() => {
        stale = true;
        clearTimeout(wait);
      });
    });
  }

  private async loadMine(): Promise<void> {
    const username = this.auth.me()?.username;
    const [friends, following] = await Promise.all([
      this.api
        .invoke(listMyFriends)
        .then((f) => f.map((x) => x.user))
        .catch(() => []),
      username
        ? this.api
            .invoke(listFollowing, { username })
            .then((p) => p.content)
            .catch(() => [])
        : [],
    ]);
    const known = new Set(friends.map((u) => u.username));
    this.mine.set([...friends, ...following.filter((u) => !known.has(u.username))]);
  }
}
