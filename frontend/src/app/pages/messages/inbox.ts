import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { Router, RouterLink, UrlTree } from '@angular/router';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { sayLinks } from '../../core/links/link-cards.service';
import { Api } from '../../api/api';
import { searchMyMessages } from '../../api/fn/messaging-controller/search-my-messages';
import { listMyInbox } from '../../api/fn/messaging-controller/list-my-inbox';
import { InboxThreadView } from '../../api/models/inbox-thread-view';
import { LanguageService } from '../../core/i18n/language.service';
import { MessagesService } from '../../core/messages/messages.service';
import { NotificationService } from '../../core/notifications/notification.service';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatButtonModule } from '@angular/material/button';
import { Choice, PickOne } from '../../shared/pick-one';
import { Avatar } from '../../shared/avatar';
import { EmptyState } from '../../shared/states';
import { NewChatDialog } from './new-chat-dialog';

interface Row {
  th: InboxThreadView;
  to: UrlTree;
  key: string;
}

/** Sin acentos ni mayúsculas, para comparar. */
function plain(text: string): string {
  return text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
}

const SOURCES = ['ALL', 'DIRECT', 'MARKETPLACE', 'RESERVATION', 'SUPPORT'];

/**
 * Bandeja única de mensajes (/messages, ADR-094): conversaciones con otras personas, compras del
 * mercado y reservas en tiendas, de la más reciente a la más antigua y con las no leídas marcadas.
 * Desde aquí se escribe a cualquiera (ADR-313).
 */
@Component({
  selector: 'hc-inbox',
  imports: [
    DatePipe,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    PickOne,
    Avatar,
    TranslocoDirective,
    EmptyState,
    MatProgressBarModule,
  ],
  template: `
    <ng-container *transloco="let t">
      <header class="head">
        <h1 class="page-title">{{ t('messages.title') }}</h1>
        <div class="actions">
          <button mat-flat-button type="button" (click)="write()">
            <mat-icon>edit_square</mat-icon>{{ t('messages.new') }}
          </button>
        </div>
      </header>
      <mat-form-field class="hc-search find" subscriptSizing="dynamic">
        <mat-label>{{ t('messages.search') }}</mat-label>
        <mat-icon matPrefix aria-hidden="true">search</mat-icon>
        <input
          matInput
          type="search"
          maxlength="100"
          autocomplete="off"
          [value]="query()"
          (input)="query.set($any($event.target).value)"
        />
      </mat-form-field>
      @if (!searching()) {
        <hc-pick-one
          class="filter"
          [label]="t('messages.filter')"
          [choices]="filters()"
          [value]="filter()"
          (picked)="setFilter($event)"
        />
      }

      @if (rows(); as list) {
        <ul class="threads">
          @for (row of list; track row.key) {
            @let th = row.th;
            <li [class.unread]="th.unread && !current(th)" [class.current]="current(th)">
              <a [routerLink]="row.to" [attr.aria-current]="current(th) ? 'page' : null">
                @if (th.other; as o) {
                  <hc-avatar
                    [url]="o.avatarUrl"
                    [name]="o.displayName || o.username"
                    [frame]="o.avatarFrame"
                    [size]="44"
                  />
                } @else {
                  <span class="avatar icon" aria-hidden="true">
                    <mat-icon>{{ th.icon }}</mat-icon>
                  </span>
                }
                <span class="text">
                  <span class="top">
                    <strong>{{ name(th) }}</strong>
                    <time [attr.datetime]="th.lastAt">{{
                      th.lastAt | date: when(th.lastAt) : undefined : language.current()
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
                    {{ say(th.lastBody) || t('messages.deleted') }}
                  </span>
                </span>
                @if (th.unread && !current(th)) {
                  <span class="dot" role="img" [attr.aria-label]="t('messages.unread')"></span>
                }
              </a>
            </li>
          } @empty {
            <li class="empty-item">
              @if (searching()) {
                <hc-empty-state icon="search_off" [title]="t('messages.noHits')" />
              } @else {
                <hc-empty-state
                  icon="chat_bubble_outline"
                  [title]="t('messages.empty')"
                  [text]="t('messages.emptyText')"
                />
              }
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
    .find {
      width: 100%;
      margin-top: 8px;
    }
    .filter {
      margin: 8px 0 12px;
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
      padding: 10px;
      margin-bottom: 2px;
      color: inherit;
      text-decoration: none;
      border-radius: var(--hc-radius-sm);
    }
    .threads li.current a {
      background: color-mix(in srgb, var(--mat-sys-primary) 16%, transparent);
    }
    .threads li:not(.current) a:hover,
    .threads li:not(.current) a:focus-visible {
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
    .top strong {
      min-width: 0;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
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
  private readonly router = inject(Router);
  private readonly dialog = inject(MatDialog);
  private readonly i18n = inject(TranslocoService);
  protected readonly say = (text: string) =>
    sayLinks(text, (kind) => this.i18n.translate('links.kinds.' + kind));
  /** El chat abierto al lado, si lo hay. */
  readonly selected = input<{ id: () => string | undefined } | null>(null);
  protected readonly filters = computed<Choice[]>(() => {
    this.language.current();
    return SOURCES.map((code) => ({
      code,
      label: this.i18n.translate('messages.sources.' + code),
    }));
  });
  protected readonly filter = signal('ALL');
  protected readonly threads = signal<InboxThreadView[] | null>(null);

  /** Lo que se busca: gente por su nombre y lo dicho en cualquier conversación (ADR-341). */
  protected readonly query = signal('');
  protected readonly searching = computed(() => this.query().trim().length >= 2);
  private readonly hits = signal<InboxThreadView[] | null>(null);
  protected readonly rows = computed<Row[] | null>(() => {
    const threads = this.threads();
    if (!this.searching()) return threads && threads.map((th) => this.row(th));
    const hits = this.hits();
    if (!hits) return null;
    const q = plain(this.query().trim());
    const byName = (threads ?? []).filter((th) =>
      plain(this.name(th) + ' ' + th.title).includes(q),
    );
    return [...byName, ...hits].map((th) => this.row(th));
  });

  constructor() {
    effect((onCleanup) => {
      const q = this.query().trim();
      this.hits.set(null);
      if (q.length < 2) return;
      let current = true;
      const wait = setTimeout(() => {
        this.api
          .invoke(searchMyMessages, { q })
          .then((hits) => current && this.hits.set(hits))
          .catch(() => current && this.hits.set([]));
      }, 300);
      onCleanup(() => {
        current = false;
        clearTimeout(wait);
      });
    });
    effect(() => {
      // Recarga al llegar un aviso nuevo
      this.notifications.chats();
      this.messages.touched();
      untracked(() => this.load());
    });
  }

  private row(th: InboxThreadView): Row {
    return { th, to: this.router.parseUrl(th.route), key: th.source + th.route + th.lastAt };
  }

  protected current(th: InboxThreadView): boolean {
    return th.source === 'DIRECT' && this.selected()?.id() === th.id;
  }

  /** De hoy, la hora; si no, el día. */
  protected when(at: string): string {
    return new Date(at).toDateString() === new Date().toDateString() ? 'shortTime' : 'shortDate';
  }

  protected write(): void {
    this.dialog
      .open<NewChatDialog, void, string>(NewChatDialog)
      .afterClosed()
      .subscribe((u) => u && void this.router.navigate(['/messages/to', u]));
  }

  protected setFilter(f: string): void {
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
      .invoke(listMyInbox, { source: this.filter() === 'ALL' ? undefined : this.filter() })
      .then((list) => this.threads.set(list))
      .catch(() => this.threads.set([]));
    this.messages.refresh();
  }
}
