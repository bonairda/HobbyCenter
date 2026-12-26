import { Component, computed, effect, inject, OnInit, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { Router, RouterLink, UrlTree } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { acceptFriendRequest } from '../../api/fn/social-controller/accept-friend-request';
import { declineFriendRequest } from '../../api/fn/social-controller/decline-friend-request';
import { listFriendRequests } from '../../api/fn/social-controller/list-friend-requests';
import { listMyNotifications } from '../../api/fn/notification-controller/list-my-notifications';
import { markNotificationsRead } from '../../api/fn/notification-controller/mark-notifications-read';
import { NotificationView } from '../../api/models/notification-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { NotificationService } from '../../core/notifications/notification.service';
import { REACTIONS } from '../../shared/activity-card';

const ICONS: Record<string, string> = {
  NEW_FOLLOWER: 'person_add',
  FRIEND_REQUEST: 'group_add',
  FRIEND_ACCEPTED: 'group',
  ACTIVITY_COMMENT: 'chat_bubble',
  ACTIVITY_REACTION: 'favorite',
  MENTION: 'alternate_email',
  PROPOSAL_PUBLISHED: 'check_circle',
  PROPOSAL_REJECTED: 'cancel',
  COMMUNITY_REPLY: 'forum',
  COMMUNITY_MENTION: 'alternate_email',
  COMMUNITY_JOIN_REQUEST: 'group_add',
  COMMUNITY_JOIN_APPROVED: 'verified',
  ACHIEVEMENT_UNLOCKED: 'emoji_events',
  PREMIUM_STARTED: 'workspace_premium',
  PREMIUM_TRIAL_ENDING: 'schedule',
  PREMIUM_PAYMENT_FAILED: 'credit_card_off',
  PREMIUM_ENDED: 'workspace_premium',
  MARKETPLACE_OFFER: 'local_offer',
  MARKETPLACE_OFFER_ACCEPTED: 'handshake',
  MARKETPLACE_OFFER_REJECTED: 'block',
  MARKETPLACE_OFFER_CLOSED: 'event_busy',
  MARKETPLACE_TRANSACTION: 'local_shipping',
  MARKETPLACE_MESSAGE: 'chat',
  MODERATION_WARNING: 'gavel',
  ACCOUNT_SUSPENDED: 'block',
  ACCOUNT_VIEWED_BY_SUPPORT: 'support_agent',
  ACCOUNT_CHANGED: 'manage_accounts',
  ANNOUNCEMENT: 'campaign',
  REVIEW_REPLY: 'rate_review',
  SHOP_RESERVATION: 'shopping_bag',
  SHOP_MESSAGE: 'chat',
  DIRECT_MESSAGE: 'chat_bubble',
  WISHLIST_AVAILABLE: 'sell',
  GOAL_REACHED: 'flag',
  RAFFLE_WON: 'redeem',
  RAFFLE_INVITED: 'redeem',
  LOAN_DUE: 'handshake',
  CALENDAR_NOTE: 'event_note',
  SET_COMPLETED: 'emoji_events',
  LIST_SHARED: 'group_add',
  DONATION_OFFERED: 'volunteer_activism',
  DONATION_RECEIVED: 'inventory',
  DONATION_CANCELLED: 'help',
  SET_ITEM_AVAILABLE: 'style',
  SUPPORT_NEW: 'support_agent',
  SUPPORT_CLOSED: 'task_alt',
  SUPPORT_REPLY: 'support_agent',
  SUPPORT_STATUS: 'support_agent',
  SHOP_EVENT_CANCELLED: 'event_busy',
  LOAN_RECEIVED: 'handshake',
  SHOP_INVITATION: 'storefront',
  REPORT_CLOSED: 'gavel',
  STAFF_REVIEW: 'rule',
};

const SHOP_STEPS = [
  'ORDER',
  'PAID',
  'SHIPPED',
  'PENDING',
  'CONFIRMED',
  'COMPLETED',
  'CANCELLED',
  'EXPIRED',
];

/** Bandeja de notificaciones (/notifications). Al abrirla se marcan como leídas. */
import { SkeletonGrid, EmptyState } from '../../shared/states';
@Component({
  selector: 'hc-notifications',
  imports: [
    SkeletonGrid,
    EmptyState,
    DatePipe,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <header class="head">
        <h1 class="page-title">{{ t('notifications.title') }}</h1>
        <a mat-button routerLink="/settings/notifications"
          ><mat-icon>tune</mat-icon>{{ t('notifications.preferences') }}</a
        >
      </header>
      @if (loading() && items().length === 0) {
        <hc-skeleton-grid [count]="5" layout="list" />
      }
      <ul class="list">
        @for (row of rows(); track row.n.id) {
          @let n = row.n;
          @if (row.day) {
            <li class="day">
              <h2>{{ row.day }}</h2>
            </li>
          }
          <li [class.unread]="!n.read">
            <mat-icon class="icon" aria-hidden="true">{{ icon(n.type) }}</mat-icon>
            <div class="text">
              <a [routerLink]="link(n)" [queryParams]="query(n)">{{
                row.count > 1
                  ? t('notifications.manyMessages', { actor: params(n)['actor'], count: row.count })
                  : t(textKey(n), params(n))
              }}</a>
              @if (n.payload['reason'] && !inText(n)) {
                <span class="reason">«{{ n.payload['reason'] }}»</span>
              }
              <span class="when">{{
                n.createdAt | date: 'shortTime' : undefined : language.current()
              }}</span>
              @if (n.type === 'FRIEND_REQUEST' && waiting().has(requestId(n))) {
                <div class="actions">
                  <button mat-flat-button (click)="respond(n, true)">
                    {{ t('friends.accept') }}
                  </button>
                  <button mat-button (click)="respond(n, false)">{{ t('friends.decline') }}</button>
                </div>
              }
            </div>
            @if (!n.read) {
              <span class="dot" role="img" [attr.aria-label]="t('notifications.unread')"></span>
            }
          </li>
        } @empty {
          @if (!loading()) {
            <li class="empty">
              <hc-empty-state icon="notifications_none" [title]="t('notifications.empty')" />
            </li>
          }
        }
      </ul>
      @if (cursor()) {
        <div class="more">
          <button mat-stroked-button (click)="load()" [disabled]="loading()">
            {{ t('activity.more') }}
          </button>
        </div>
      }
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
    }
    .list {
      list-style: none;
      padding: 0;
      li.empty {
        display: block;
        border: 0;
      }
    }
    li {
      display: flex;
      gap: 12px;
      align-items: flex-start;
      padding: 12px;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    li.unread {
      background: var(--mat-sys-surface-container);
    }
    li.day {
      border: 0;
      padding: 20px 12px 4px;
      h2 {
        margin: 0;
        font: var(--mat-sys-title-small);
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .icon {
      color: var(--mat-sys-primary);
    }
    .text {
      flex: 1;
      display: flex;
      flex-direction: column;
      gap: 2px;
      a {
        color: inherit;
        text-decoration: none;
      }
      a:hover {
        text-decoration: underline;
      }
    }
    .reason,
    .when {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .actions {
      display: flex;
      gap: 8px;
      margin-top: 6px;
    }
    .dot {
      width: 10px;
      height: 10px;
      border-radius: 50%;
      background: var(--mat-sys-primary);
      margin-top: 6px;
    }
    .empty {
      color: var(--mat-sys-on-surface-variant);
    }
    .more {
      display: flex;
      justify-content: center;
      margin: 16px 0;
    }
  `,
})
export class Notifications implements OnInit {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly counter = inject(NotificationService);
  protected readonly language = inject(LanguageService);
  protected readonly items = signal<NotificationView[]>([]);
  /** Por días, y los mensajes de una misma conversación en un día, en una sola línea. */
  protected readonly rows = computed(() => {
    const lang = this.language.current();
    const rows: { n: NotificationView; count: number; day: string | null }[] = [];
    const chats = new Map<string, { count: number }>();
    let last = '';
    for (const n of this.items()) {
      const date = new Date(n.createdAt);
      const key = date.toDateString();
      const chat = `${key} ${n.payload['conversationId']}`;
      const same = n.type === 'DIRECT_MESSAGE' ? chats.get(chat) : undefined;
      if (same) {
        same.count++;
        continue;
      }
      const row = { n, count: 1, day: key === last ? null : this.dayName(date, lang) };
      last = key;
      rows.push(row);
      if (n.type === 'DIRECT_MESSAGE') chats.set(chat, row);
    }
    return rows;
  });
  protected readonly cursor = signal<string | null>(null);
  protected readonly loading = signal(false);
  /** Solicitudes de amistad que aún esperan respuesta: solo esas enseñan los botones. */
  protected readonly waiting = signal<ReadonlySet<string>>(new Set());
  private readonly router = inject(Router);
  private turn = 0;

  constructor() {
    // Aviso en tiempo real con la bandeja abierta: se recarga desde el principio
    let first = true;
    effect(() => {
      this.counter.pushes();
      if (first) {
        first = false;
        return;
      }
      untracked(() => {
        this.items.set([]);
        this.cursor.set(null);
        this.load();
      });
    });
  }

  ngOnInit(): void {
    this.load();
  }

  private dayName(date: Date, lang: string): string {
    const today = new Date();
    const yesterday = new Date();
    yesterday.setDate(today.getDate() - 1);
    if (date.toDateString() === today.toDateString()) return this.i18n.translate('messages.today');
    if (date.toDateString() === yesterday.toDateString())
      return this.i18n.translate('messages.yesterday');
    return date.toLocaleDateString(lang, {
      weekday: 'long',
      day: 'numeric',
      month: 'long',
      year: date.getFullYear() === today.getFullYear() ? undefined : 'numeric',
    });
  }

  protected requestId(n: NotificationView): string {
    return String(n.payload['requestId'] ?? '');
  }

  /** El motivo ya sale dentro de la frase. */
  protected inText(n: NotificationView): boolean {
    return ['MODERATION_WARNING', 'ACCOUNT_SUSPENDED', 'ACCOUNT_VIEWED_BY_SUPPORT'].includes(
      n.type,
    );
  }

  private loadRequests(): void {
    this.api
      .invoke(listFriendRequests)
      .then((r) => this.waiting.set(new Set(r.incoming.map((x) => x.id))))
      .catch(() => this.waiting.set(new Set()));
  }

  protected load(): void {
    this.loading.set(true);
    const first = this.items().length === 0;
    const turn = ++this.turn;
    this.api
      .invoke(listMyNotifications, { cursor: this.cursor() ?? undefined, size: 30 })
      .then((p) => {
        // Llegó un aviso mientras cargaba: manda la última petición, o saldría todo repetido
        if (turn !== this.turn) return;
        this.items.update((list) => [...list, ...p.content]);
        this.cursor.set(p.nextCursor ?? null);
        if (first && p.content.some((n) => n.type === 'FRIEND_REQUEST')) this.loadRequests();
        if (first && p.unreadCount > 0) {
          this.api
            .invoke(markNotificationsRead, { body: {} })
            // Se vuelve a contar: puede haber llegado otro mientras tanto
            .then(() => this.counter.refresh())
            // En «Ver como» no se puede: se quedan sin leer, que es lo que ve esa persona
            .catch(() => undefined);
        }
      })
      .finally(() => {
        if (turn === this.turn) this.loading.set(false);
      });
  }

  protected icon(type: string): string {
    return ICONS[type] ?? 'notifications';
  }

  protected params(n: NotificationView): Record<string, unknown> {
    const reaction = REACTIONS.find((r) => r.code === n.payload['reaction']);
    return {
      actor: n.actor
        ? n.actor.displayName || n.actor.username
        : this.i18n.translate('notifications.someone'),
      title:
        n.type === 'ANNOUNCEMENT' ? this.localized(n.payload['title']) : (n.payload['title'] ?? ''),
      raffle: this.localized(n.payload['raffle']),
      host: this.localized(n.payload['host']),
      body: n.type === 'ANNOUNCEMENT' ? this.localized(n.payload['body']) : '',
      community: n.payload['communityName'] ?? '',
      achievement: this.localized(n.payload['achievement']),
      status: n.payload['status']
        ? this.i18n.translate('market.txStatus.' + n.payload['status'])
        : '',
      date: n.payload['date']
        ? new Date(String(n.payload['date']) + 'T00:00:00').toLocaleDateString(
            this.language.current(),
            { dateStyle: 'long' },
          )
        : '',
      reaction: reaction?.emoji ?? '',
      reason: n.payload['reason'] ?? '—',
      // Reto anual cumplido (ADR-102)
      goal:
        n.type === 'GOAL_REACHED'
          ? this.localized(n.payload['label']) ||
            this.i18n.translate('goals.metric.' + n.payload['metric'], {
              count: n.payload['target'],
            })
          : '',
      year: n.payload['year'] ?? '',
      borrower: n.payload['borrower'] ?? '',
      shop: n.payload['shop'] ?? '',
      name: n.payload['name'] ?? '',
      change: this.localized(n.payload['change']),
      set: n.payload['set'] ?? '',
      list: n.payload['list'] ?? '',
      role: n.payload['role'] ? this.i18n.translate('shop.roles.' + n.payload['role']) : '',
      // Alertas de la lista de deseos: dónde y a qué precio (ADR-095)
      wish:
        n.type === 'WISHLIST_AVAILABLE'
          ? this.i18n.translate('notifications.wishlist.' + n.payload['kind'], {
              where: n.payload['where'] ?? '',
              price: n.payload['price']
                ? new Intl.NumberFormat(this.language.current(), {
                    style: 'currency',
                    currency: String(n.payload['currency'] ?? 'EUR'),
                  }).format(Number(n.payload['price']))
                : '',
            })
          : '',
    };
  }

  /** Texto de un mapa {es, en} en el idioma actual. */
  private localized(value: unknown): string {
    if (!value || typeof value !== 'object') return '';
    const texts = value as Record<string, string>;
    return texts[this.language.current()] ?? texts['es'] ?? '';
  }

  /** Clave del texto: la del tipo; en las tiendas, la de cada etapa de un pedido (ADR-107). */
  protected textKey(n: NotificationView): string {
    const status = String(n.payload?.['status'] ?? '');
    if (n.type === 'SHOP_RESERVATION' && SHOP_STEPS.includes(status)) {
      return 'notifications.shopOrder.' + status;
    }
    if (n.type === 'REPORT_CLOSED' || n.type === 'STAFF_REVIEW') {
      return `notifications.${n.type}.` + (n.payload['kind'] ?? status);
    }
    return 'notifications.type.' + n.type;
  }

  /** Un apunte del calendario abre el mes en el que está. */
  protected query(n: NotificationView): Record<string, string> | null {
    const day = n.payload['day'];
    return n.type === 'CALENDAR_NOTE' && typeof day === 'string'
      ? { month: day.slice(0, 7) }
      : null;
  }

  protected link(n: NotificationView): unknown[] | UrlTree {
    const p = n.payload;
    switch (n.type) {
      case 'LOAN_RECEIVED':
        return this.router.parseUrl('/loans?tab=borrowed');
      case 'SHOP_INVITATION':
        return ['/shops'];
      case 'STAFF_REVIEW':
        return this.router.parseUrl(String(p['route'] ?? '/admin'));
      case 'REPORT_CLOSED':
        return ['/notifications'];
      case 'ANNOUNCEMENT':
        return typeof p['link'] === 'string' && p['link'].startsWith('/')
          ? [p['link']]
          : ['/notifications'];
      case 'FRIEND_REQUEST':
        return ['/friends'];
      case 'ACTIVITY_COMMENT':
      case 'ACTIVITY_REACTION':
      case 'MENTION':
        return ['/activity', p['activityId']];
      case 'PROPOSAL_PUBLISHED':
        return p['hobby'] ? ['/h', p['hobby'], 'items', p['itemId']] : ['/proposals'];
      case 'PROPOSAL_REJECTED':
        return ['/proposals'];
      case 'COMMUNITY_REPLY':
      case 'COMMUNITY_MENTION':
        return ['/c', p['communitySlug'], 't', p['topicId']];
      case 'COMMUNITY_JOIN_REQUEST':
        return ['/c', p['communitySlug'], 'members'];
      case 'COMMUNITY_JOIN_APPROVED':
        return ['/c', p['communitySlug']];
      case 'MARKETPLACE_OFFER':
      case 'MARKETPLACE_OFFER_REJECTED':
      case 'MARKETPLACE_OFFER_CLOSED':
        return ['/marketplace', p['listingId']];
      case 'MARKETPLACE_OFFER_ACCEPTED':
      case 'MARKETPLACE_TRANSACTION':
      case 'MARKETPLACE_MESSAGE':
        return ['/marketplace/transactions', p['transactionId']];
      case 'PREMIUM_STARTED':
      case 'PREMIUM_TRIAL_ENDING':
      case 'PREMIUM_PAYMENT_FAILED':
      case 'PREMIUM_ENDED':
        return ['/settings/subscription'];
      case 'ACHIEVEMENT_UNLOCKED':
        return p['username'] ? ['/u', p['username'], 'stats'] : ['/notifications'];
      case 'MODERATION_WARNING':
      case 'ACCOUNT_SUSPENDED':
        return ['/legal', 'terms'];
      case 'SHOP_EVENT_CANCELLED':
        return ['/shops'];
      case 'DIRECT_MESSAGE':
        return ['/messages', p['conversationId']];
      case 'WISHLIST_AVAILABLE':
        return [String(p['route'] ?? '/notifications')];
      case 'SUPPORT_NEW':
      case 'SUPPORT_CLOSED':
        return ['/admin/support', p['ticketId']];
      case 'SUPPORT_REPLY':
      case 'SUPPORT_STATUS':
        return ['/support', p['ticketId']];
      case 'GOAL_REACHED':
        return ['/goals'];
      case 'RAFFLE_WON':
      case 'RAFFLE_INVITED':
        return ['/raffles'];
      case 'CALENDAR_NOTE':
        return ['/h', String(p['route'] ?? '').split('/')[2] ?? '', 'releases'];
      case 'LOAN_DUE':
        return ['/loans'];
      case 'SET_COMPLETED':
        return p['hobby'] ? ['/h', p['hobby'], 'lists', p['setKey']] : ['/notifications'];
      case 'ACCOUNT_CHANGED':
      case 'SET_ITEM_AVAILABLE':
      case 'LIST_SHARED':
      case 'DONATION_OFFERED':
      case 'DONATION_RECEIVED':
      case 'DONATION_CANCELLED':
        return [String(p['route'] ?? '/notifications')];
      case 'SHOP_RESERVATION':
      case 'SHOP_MESSAGE':
        return ['/reservations', p['reservationId']];
      case 'REVIEW_REPLY':
        return p['hobby'] ? ['/h', p['hobby'], 'items', p['itemId']] : ['/notifications'];
      default:
        return n.actor ? ['/u', n.actor.username] : ['/notifications'];
    }
  }

  protected respond(n: NotificationView, accept: boolean): void {
    const id = this.requestId(n);
    const call = accept
      ? this.api.invoke(acceptFriendRequest, { id })
      : this.api.invoke(declineFriendRequest, { id });
    call
      .then(() => {
        this.loadRequests();
        this.snack.open(
          this.i18n.translate(accept ? 'friends.accepted' : 'friends.declined'),
          undefined,
          {
            duration: 2500,
          },
        );
      })
      .catch((e) => {
        this.loadRequests();
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
      });
  }
}
