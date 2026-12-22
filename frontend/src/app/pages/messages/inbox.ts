import { Component, effect, inject, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listMyInbox } from '../../api/fn/messaging-controller/list-my-inbox';
import { InboxThreadView } from '../../api/models/inbox-thread-view';
import { LanguageService } from '../../core/i18n/language.service';
import { MessagesService } from '../../core/messages/messages.service';
import { NotificationService } from '../../core/notifications/notification.service';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatButtonModule } from '@angular/material/button';
import { EmptyState } from '../../shared/states';

type Filter = '' | 'DIRECT' | 'MARKETPLACE' | 'RESERVATION' | 'SUPPORT';

/**
 * Bandeja única de mensajes (/messages, ADR-094): conversaciones con otras personas, compras del
 * mercado y reservas en tiendas, de la más reciente a la más antigua y con las no leídas marcadas.
 */
@Component({
  selector: 'hc-inbox',
  imports: [
    DatePipe,
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatIconModule,
    TranslocoDirective,
    EmptyState,
    MatProgressBarModule,
  ],
  template: `
    <ng-container *transloco="let t">
      <header class="head">
        <h1 class="page-title">{{ t('messages.title') }}</h1>
        <div class="actions">
          <a mat-flat-button routerLink="/friends"
            ><mat-icon>edit_square</mat-icon>{{ t('messages.new') }}</a
          >
        </div>
      </header>
      <p class="hint">{{ t('messages.lead') }}</p>
      <mat-button-toggle-group
        [value]="filter()"
        (change)="setFilter($event.value)"
        [attr.aria-label]="t('messages.filter')"
        hideSingleSelectionIndicator
      >
        @for (f of filters; track f) {
          <mat-button-toggle [value]="f">{{
            t('messages.sources.' + (f || 'ALL'))
          }}</mat-button-toggle>
        }
      </mat-button-toggle-group>

      @if (threads(); as list) {
        <ul class="threads">
          @for (th of list; track th.source + th.id) {
            <li [class.unread]="th.unread">
              <a [routerLink]="th.route">
                @if (th.other?.avatarUrl; as avatar) {
                  <img class="avatar" [src]="avatar" alt="" />
                } @else {
                  <span class="avatar icon" aria-hidden="true">
                    <mat-icon>{{ th.other ? 'person' : th.icon }}</mat-icon>
                  </span>
                }
                <span class="text">
                  <span class="top">
                    <strong>{{ name(th) }}</strong>
                    <time [attr.datetime]="th.lastAt">{{
                      th.lastAt | date: 'short' : undefined : language.current()
                    }}</time>
                  </span>
                  @if (th.source !== 'DIRECT' && th.title && th.title !== name(th)) {
                    <span class="about">
                      <mat-icon aria-hidden="true">{{ th.icon }}</mat-icon>{{ th.title }}
                    </span>
                  }
                  <span class="last">
                    @if (th.lastFromMe) {
                      <span class="me">{{ t('messages.you') }}</span>
                    }
                    {{ th.lastBody || t('messages.deleted') }}
                  </span>
                </span>
                @if (th.unread) {
                  <span class="dot" role="img" [attr.aria-label]="t('messages.unread')"></span>
                }
              </a>
            </li>
          } @empty {
            <li class="empty-item">
              <hc-empty-state
                icon="chat_bubble_outline"
                [title]="t('messages.empty')"
                [text]="t('messages.emptyText')"
              />
            </li>
          }
        </ul>
      } @else {
        <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
      }
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 12px;
      flex-wrap: wrap;
    }
    /* Si no caben, se desplazan: partidos en dos filas el último parecía suelto */
    mat-button-toggle-group {
      margin: 8px 0 16px;
      max-width: 100%;
      overflow-x: auto;
      scrollbar-width: none;
    }
    .threads {
      list-style: none;
      padding: 0;
      margin: 0;
    }
    .threads li a {
      display: flex;
      gap: 12px;
      align-items: center;
      padding: 12px 8px;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      color: inherit;
      text-decoration: none;
      border-radius: var(--hc-radius-sm);
    }
    .threads li a:hover,
    .threads li a:focus-visible {
      background: var(--mat-sys-surface-container);
    }
    .avatar {
      width: 44px;
      height: 44px;
      border-radius: 50%;
      object-fit: cover;
      flex: none;
    }
    .avatar.icon {
      display: grid;
      place-items: center;
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
    .text {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
      gap: 2px;
    }
    .top {
      display: flex;
      justify-content: space-between;
      gap: 8px;
    }
    .top time {
      color: var(--mat-sys-on-surface-variant);
      font-size: 0.8rem;
      white-space: nowrap;
    }
    .about {
      display: flex;
      align-items: center;
      gap: 4px;
      font-size: 0.85rem;
      color: var(--mat-sys-on-surface-variant);
    }
    .about mat-icon {
      font-size: 16px;
      width: 16px;
      height: 16px;
    }
    .last {
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
      color: var(--mat-sys-on-surface-variant);
    }
    .me {
      font-weight: 500;
    }
    .unread .last {
      color: var(--mat-sys-on-surface);
      font-weight: 500;
    }
    .dot {
      width: 10px;
      height: 10px;
      border-radius: 50%;
      background: var(--mat-sys-primary);
      flex: none;
    }
  `,
})
export class Inbox {
  private readonly api = inject(Api);
  private readonly messages = inject(MessagesService);
  private readonly notifications = inject(NotificationService);
  protected readonly language = inject(LanguageService);
  protected readonly filters: Filter[] = ['', 'DIRECT', 'MARKETPLACE', 'RESERVATION', 'SUPPORT'];
  protected readonly filter = signal<Filter>('');
  protected readonly threads = signal<InboxThreadView[] | null>(null);

  constructor() {
    effect(() => {
      // Recarga al llegar un aviso nuevo
      this.notifications.pushes();
      untracked(() => this.load());
    });
  }

  protected setFilter(f: Filter): void {
    this.filter.set(f);
    this.threads.set(null);
    this.load();
  }

  protected name(th: InboxThreadView): string {
    if (th.other) return th.other.displayName || '@' + th.other.username;
    return th.title ?? '';
  }

  private load(): void {
    this.api
      .invoke(listMyInbox, { source: this.filter() || undefined })
      .then((list) => this.threads.set(list))
      .catch(() => this.threads.set([]));
    this.messages.refresh();
  }
}
