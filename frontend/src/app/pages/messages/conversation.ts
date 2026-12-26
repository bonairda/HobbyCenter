import { Avatar } from '../../shared/avatar';
import { SmallImage } from '../../shared/small-image';
import {
  Component,
  computed,
  DestroyRef,
  ElementRef,
  effect,
  inject,
  input,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { TextFieldModule } from '@angular/cdk/text-field';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getMessagingAvailability } from '../../api/fn/messaging-controller/get-messaging-availability';
import { sendDirectMessage } from '../../api/fn/messaging-controller/send-direct-message';
import { deleteDirectMessage } from '../../api/fn/messaging-controller/delete-direct-message';
import { getConversation } from '../../api/fn/messaging-controller/get-conversation';
import { replyInConversation } from '../../api/fn/messaging-controller/reply-in-conversation';
import { DirectConversationView } from '../../api/models/direct-conversation-view';
import { DirectMessageView } from '../../api/models/direct-message-view';
import { ItemSuggestionView } from '../../api/models/item-suggestion-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { LINK_ICONS, LinkCardsService, sayLinks } from '../../core/links/link-cards.service';
import { MessagesService } from '../../core/messages/messages.service';
import { NotificationService } from '../../core/notifications/notification.service';
import { continuesGroup, endsGroup } from '../../shared/chat-groups';
import { Dialogs } from '../../shared/dialogs';
import { LinkCard } from '../../shared/link-card';
import { RichText, textParts } from '../../shared/rich-text';
import { ReportDialog } from '../../shared/report-button';
import { EmptyState } from '../../shared/states';
import { SendDialog, Sending } from './send-dialog';

// Lo nuevo llega por el aviso en directo; esto es solo por si se corta (ADR-272)
const POLL_MS = 60_000;
/** Direcciones de un mensaje (las de un spoiler no se adelantan). */
const urlsOf = (body: string) => textParts(body).flatMap((p) => (p.kind === 'link' ? [p.url] : []));
const side = (m: DirectMessageView) => String(m.mine);

/**
 * Chat con otra persona (/messages/:id, ADR-094) o con alguien a quien aún no se ha escrito
 * (/messages/to/:username, ADR-313): la conversación se crea al enviar el primer mensaje. Los nuevos
 * llegan al momento. Se puede responder a uno concreto y enviar un item del catálogo o cualquier otra
 * cosa de la app, que va como enlace y sale con su título (ADR-315).
 */
@Component({
  selector: 'hc-conversation',
  imports: [
    Avatar,
    SmallImage,
    EmptyState,
    LinkCard,
    RichText,
    DatePipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    MatProgressBarModule,
    MatTooltipModule,
    TextFieldModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (notFound()) {
        <hc-empty-state icon="forum" [title]="t('notFound.title')">
          <a mat-flat-button routerLink="/messages">{{ t('messages.back') }}</a>
        </hc-empty-state>
      } @else if (c(); as conv) {
        <header class="with">
          @if (conv.other; as o) {
            <a class="who" [routerLink]="['/u', o.username]">
              <hc-avatar
                [url]="o.avatarUrl"
                [name]="o.displayName || o.username"
                [frame]="o.avatarFrame"
                [size]="40"
              />
              <span>
                <h1>{{ o.displayName || '@' + o.username }}</h1>
                <small>&#64;{{ o.username }}</small>
              </span>
            </a>
          } @else {
            <h1>{{ t('messages.unknownPerson') }}</h1>
          }
        </header>

        <div class="log" #log role="log" tabindex="0" [attr.aria-label]="t('messages.log')">
          @if (conv.hasMore) {
            <button mat-button type="button" class="older" (click)="loadOlder()">
              {{ t('messages.older') }}
            </button>
          }
          @for (m of conv.messages; track m.id; let i = $index) {
            @if (newDay(conv.messages, i)) {
              <p class="day">
                @switch (daysAgo(m.createdAt)) {
                  @case (0) {
                    {{ t('messages.today') }}
                  }
                  @case (1) {
                    {{ t('messages.yesterday') }}
                  }
                  @default {
                    {{ m.createdAt | date: 'mediumDate' : undefined : language.current() }}
                  }
                }
              </p>
            }
            <div
              class="msg"
              [id]="'m-' + m.id"
              [class.mine]="m.mine"
              [class.cont]="continues(conv.messages, i)"
              [class.found]="found() === m.id"
            >
              <div
                class="bubble"
                [class.deleted]="m.deleted"
                [class.last]="ends(conv.messages, i)"
                [title]="m.createdAt | date: 'medium' : undefined : language.current()"
              >
                @if (m.replyTo; as q) {
                  <button type="button" class="quote" (click)="goTo(q.id)">
                    <strong>{{ q.mine ? t('messages.me') : name(conv) }}</strong>
                    <span>{{ q.deleted ? t('messages.deleted') : say(q.text) }}</span>
                  </button>
                }
                @if (m.item; as item) {
                  <a class="item" [routerLink]="['/h', item.hobby, 'items', item.id]">
                    @if (item.coverUrl) {
                      <img [src]="item.coverUrl" alt="" />
                    } @else {
                      <mat-icon aria-hidden="true">image</mat-icon>
                    }
                    <span>
                      <strong>{{ item.title }}</strong>
                      @if (item.year) {
                        <small>{{ item.year }}</small>
                      }
                    </span>
                  </a>
                } @else if (m.itemGone) {
                  <em>{{ t('messages.itemGone') }}</em>
                }
                @if (m.deleted) {
                  <em>{{ t('messages.deleted') }}</em>
                } @else if (shown().get(m.id); as s) {
                  @if (s.text) {
                    <p><hc-rich-text [text]="s.text" [titles]="titles()" /></p>
                  }
                  @for (l of s.cards; track l.url) {
                    <hc-link-card class="linked" [link]="l" />
                  }
                }
                @if (ends(conv.messages, i)) {
                  <time [attr.datetime]="m.createdAt">{{
                    m.createdAt | date: 'shortTime' : undefined : language.current()
                  }}</time>
                }
              </div>
              @if (!m.deleted) {
                <button
                  mat-icon-button
                  class="more"
                  [matMenuTriggerFor]="menu"
                  [attr.aria-label]="t('messages.actions')"
                >
                  <mat-icon>more_vert</mat-icon>
                </button>
                <mat-menu #menu="matMenu">
                  @if (conv.canReply) {
                    <button mat-menu-item (click)="replyTo(m)">
                      <mat-icon>reply</mat-icon>{{ t('messages.reply') }}
                    </button>
                  }
                  @if (m.mine) {
                    <button mat-menu-item (click)="remove(m)">
                      <mat-icon>delete</mat-icon>{{ t('messages.delete') }}
                    </button>
                  } @else {
                    <button mat-menu-item (click)="report(m)">
                      <mat-icon>flag</mat-icon>{{ t('report.action') }}
                    </button>
                  }
                </mat-menu>
              }
            </div>
          }
        </div>

        @if (conv.canReply) {
          @if (replying(); as q) {
            <div class="attached">
              <mat-icon aria-hidden="true">reply</mat-icon>
              <span class="what">
                <strong>{{ q.mine ? t('messages.me') : name(conv) }}</strong>
                <span>{{ say(q.body) || q.item?.title }}</span>
              </span>
              <button
                mat-icon-button
                type="button"
                (click)="replying.set(null)"
                [attr.aria-label]="t('messages.dropReply')"
              >
                <mat-icon>close</mat-icon>
              </button>
            </div>
          }
          @if (item(); as i) {
            <div class="attached">
              @if (i.coverUrl) {
                <img [src]="i.coverUrl | smallImage" alt="" />
              } @else {
                <mat-icon aria-hidden="true">image</mat-icon>
              }
              <span class="what">
                <strong>{{ i.title }}</strong>
                <span>{{ i.detail || i.contentTypeName }}</span>
              </span>
              <button
                mat-icon-button
                type="button"
                (click)="item.set(null)"
                [attr.aria-label]="t('messages.dropItem')"
              >
                <mat-icon>close</mat-icon>
              </button>
            </div>
          }
          @if (link(); as route) {
            <div class="attached">
              @if (cards.cards().get(route); as l) {
                @if (l.card.imageUrl; as url) {
                  <img [src]="url | smallImage" alt="" />
                } @else {
                  <mat-icon aria-hidden="true">{{ icons[l.card.kind] ?? 'link' }}</mat-icon>
                }
                <span class="what">
                  <strong>{{ l.card.title }}</strong>
                  <span>{{ t('links.kinds.' + l.card.kind) }}</span>
                </span>
              } @else {
                <mat-icon aria-hidden="true">link</mat-icon>
                <span class="what">{{ say(origin + route) }}</span>
              }
              <button
                mat-icon-button
                type="button"
                (click)="link.set(null)"
                [attr.aria-label]="t('links.drop')"
              >
                <mat-icon>close</mat-icon>
              </button>
            </div>
          }
          <form class="composer" (ngSubmit)="send()">
            <button
              mat-icon-button
              type="button"
              (click)="pick()"
              [matTooltip]="t('links.send')"
              [attr.aria-label]="t('links.send')"
            >
              <mat-icon>add</mat-icon>
            </button>
            <textarea
              #box
              name="body"
              cdkTextareaAutosize
              cdkAutosizeMinRows="1"
              cdkAutosizeMaxRows="6"
              [(ngModel)]="draft"
              maxlength="2000"
              [placeholder]="t('messages.write')"
              [attr.aria-label]="t('messages.write')"
              [title]="t('messages.enterHint')"
              (keydown.enter)="onEnter($event)"
            ></textarea>
            <button
              type="submit"
              class="send"
              [disabled]="sending() || (!draft.trim() && !item() && !link())"
              [attr.aria-label]="t('messages.send')"
            >
              <mat-icon>send</mat-icon>
            </button>
          </form>
        } @else {
          <p class="notice info">
            {{
              t(
                (conv.id ? 'messages.cannotReply.' : 'messages.notAllowed.') +
                  (conv.blockedReason ?? 'user-blocked')
              )
            }}
          </p>
        }
      } @else {
        <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
      }
    </ng-container>
  `,
  styles: `
    :host {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
    }
    .with {
      padding-bottom: 10px;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .who {
      display: inline-flex;
      align-items: center;
      gap: 10px;
      max-width: 100%;
      color: inherit;
      text-decoration: none;
    }
    .who > span:last-child {
      min-width: 0;
    }
    h1 {
      margin: 0;
      font-size: 1.1rem;
      line-height: 1.3;
      overflow-wrap: anywhere;
    }
    .who small {
      color: var(--mat-sys-on-surface-variant);
    }
    .log {
      flex: 1;
      min-height: 0;
      display: flex;
      flex-direction: column;
      gap: 8px;
      padding: 8px 4px;
      overflow-y: auto;
      overflow-x: hidden;
    }
    /* Con pocos mensajes, abajo, junto a donde se escribe */
    .log > :first-child {
      margin-top: auto;
    }
    .log > * {
      flex-shrink: 0;
    }
    .older {
      align-self: center;
    }
    .day {
      align-self: center;
      margin: 8px 0 4px;
      padding: 2px 10px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-surface-container);
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-label-medium);
    }
    .msg {
      display: flex;
      align-items: center;
      gap: 2px;
      max-width: min(88%, 560px);
    }
    .msg.cont {
      margin-top: -5px;
    }
    .msg.mine {
      align-self: flex-end;
      flex-direction: row-reverse;
    }
    .bubble {
      min-width: 0;
      padding: 8px 12px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-high);
    }
    .mine .bubble {
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
    /* La esquina que apunta a quien escribe */
    .bubble.last {
      border-end-start-radius: 0;
    }
    .mine .bubble.last {
      border-end-start-radius: var(--hc-radius);
      border-end-end-radius: 0;
    }
    .found .bubble {
      outline: 2px solid var(--mat-sys-primary);
    }
    .bubble p {
      margin: 0;
      white-space: pre-wrap;
      overflow-wrap: anywhere;
    }
    .bubble time {
      display: block;
      margin-top: 2px;
      font-size: 0.72rem;
      text-align: end;
      opacity: 0.8;
    }
    .bubble.deleted {
      opacity: 0.7;
    }
    .quote {
      display: flex;
      flex-direction: column;
      width: 100%;
      margin-bottom: 6px;
      padding: 4px 8px;
      border: 0;
      border-inline-start: 3px solid var(--mat-sys-primary);
      border-radius: var(--hc-radius-sm);
      background: color-mix(in srgb, currentColor 9%, transparent);
      color: inherit;
      font: inherit;
      font-size: 0.85rem;
      text-align: start;
      cursor: pointer;
    }
    .quote span,
    .what span {
      display: -webkit-box;
      -webkit-box-orient: vertical;
      -webkit-line-clamp: 2;
      overflow: hidden;
      overflow-wrap: anywhere;
    }
    .item {
      display: flex;
      align-items: center;
      gap: 12px;
      margin-bottom: 4px;
      color: inherit;
      text-decoration: none;
    }
    .item img {
      flex: none;
      width: 84px;
      height: 112px;
      object-fit: contain;
    }
    .item span {
      min-width: 0;
      display: flex;
      flex-direction: column;
      overflow-wrap: anywhere;
    }
    .item:hover strong {
      text-decoration: underline;
    }
    .linked + .linked,
    p + .linked {
      display: block;
      margin-top: 6px;
    }
    .more {
      flex: none;
      opacity: 0.6;
    }
    .attached {
      display: flex;
      align-items: center;
      gap: 10px;
      margin-top: 8px;
      padding: 4px 4px 4px 12px;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface-container);
      font-size: 0.9rem;
    }
    .attached > mat-icon {
      flex: none;
      color: var(--mat-sys-primary);
    }
    .attached img {
      flex: none;
      width: 32px;
      height: 44px;
      object-fit: contain;
    }
    .what {
      flex: 1;
      min-width: 0;
    }
    .what > span {
      -webkit-line-clamp: 1;
      color: var(--mat-sys-on-surface-variant);
    }
    /* Todo en una pieza: añadir, escribir y enviar */
    .composer {
      display: flex;
      align-items: flex-end;
      gap: 4px;
      margin-top: 8px;
      padding: 4px;
      border-radius: var(--hc-radius);
      background: var(--hc-field);
      box-shadow: var(--hc-field-edge);
    }
    .composer:focus-within {
      box-shadow: inset 0 0 0 2px var(--mat-sys-primary);
    }
    .composer textarea {
      flex: 1;
      min-width: 0;
      /* cdkTextareaAutosize mide el alto sin el margen interior */
      box-sizing: content-box;
      padding: 12px 4px;
      border: 0;
      outline: none;
      resize: none;
      background: none;
      color: inherit;
      font: var(--mat-sys-body-large);
    }
    .composer textarea::placeholder {
      color: var(--mat-sys-on-surface-variant);
      opacity: 1;
    }
    .send {
      flex: none;
      display: grid;
      place-items: center;
      width: 44px;
      height: 44px;
      margin: 2px;
      border: 0;
      border-radius: var(--hc-control-radius);
      background: var(--hc-spark);
      color: var(--mat-sys-on-primary);
      cursor: pointer;
    }
    .send:disabled {
      background: none;
      color: var(--mat-sys-on-surface-variant);
      opacity: 0.6;
      cursor: default;
    }
    .send:focus-visible {
      outline: 2px solid var(--mat-sys-primary);
      outline-offset: 2px;
    }
    .notice {
      margin: 8px 0 0;
    }
  `,
})
export class Conversation {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);
  private readonly dialog = inject(MatDialog);
  private readonly inbox = inject(MessagesService);
  protected readonly language = inject(LanguageService);

  private readonly notifications = inject(NotificationService);
  private readonly router = inject(Router);

  readonly id = input<string>();
  /** Alguien con quien aún no hay conversación. */
  readonly username = input<string>();
  /** Mensaje al que ir (`?m=`), si se llega desde una búsqueda (ADR-341). */
  readonly m = input<string>();
  protected readonly c = signal<DirectConversationView | null>(null);
  protected readonly notFound = signal(false);
  protected readonly sending = signal(false);
  /** Mensaje al que se responde e item que se va a enviar. */
  protected readonly replying = signal<DirectMessageView | null>(null);
  protected readonly item = signal<ItemSuggestionView | null>(null);
  /** Ruta de la app que se va a enviar como enlace. */
  protected readonly link = signal<string | null>(null);
  protected readonly cards = inject(LinkCardsService);
  protected readonly icons = LINK_ICONS;
  protected readonly origin = location.origin;
  protected readonly titles = computed(
    () => new Map([...this.cards.cards()].map(([url, l]) => [url, l.card.title])),
  );
  /** Cada mensaje con las tarjetas de sus enlaces a la app; un enlace que va solo en su línea ya lo dice la tarjeta. */
  protected readonly shown = computed(() => {
    const cards = this.cards.cards();
    return new Map(
      (this.c()?.messages ?? []).map((m) => [
        m.id,
        {
          cards: [...new Set(urlsOf(m.body))].flatMap((u) => cards.get(u) ?? []),
          text: m.body
            .split('\n')
            .filter((line) => !cards.has(line.trim()))
            .join('\n')
            .trim(),
        },
      ]),
    );
  });
  /** Mensaje citado al que se acaba de ir. */
  protected readonly found = signal<string | null>(null);
  protected draft: string = (history.state as { text?: string } | null)?.text ?? '';
  private readonly box = viewChild<ElementRef<HTMLTextAreaElement>>('box');
  private readonly log = viewChild<ElementRef<HTMLElement>>('log');

  constructor() {
    effect(() => {
      const id = this.id();
      const username = this.username();
      untracked(() => {
        this.c.set(null);
        this.notFound.set(false);
        this.replying.set(null);
        this.item.set(null);
        this.attach((history.state as { link?: string } | null)?.link ?? null);
        if (id) void this.load(id, true);
        else if (username) void this.start(username);
      });
    });
    effect(() => {
      const m = this.m();
      if (m && this.c()?.id === this.id()) untracked(() => void this.seek(m));
    });
    effect(() => this.cards.load((this.c()?.messages ?? []).flatMap((m) => urlsOf(m.body))));
    // Un mensaje nuevo llega al momento; con la pestaña oculta, al volver a ella (si no, quedaría leído)
    const refresh = () => {
      const id = this.id();
      if (id && document.visibilityState === 'visible' && this.c()) void this.load(id, false);
    };
    effect(() => {
      this.notifications.chats();
      untracked(refresh);
    });
    const timer = setInterval(refresh, POLL_MS);
    document.addEventListener('visibilitychange', refresh);
    inject(DestroyRef).onDestroy(() => {
      clearInterval(timer);
      document.removeEventListener('visibilitychange', refresh);
    });
  }

  /** Chat con alguien nuevo: vacío, o el que ya hubiera. */
  private async start(username: string): Promise<void> {
    try {
      const a = await this.api.invoke(getMessagingAvailability, { username });
      if (this.username() !== username) return;
      if (a.conversationId) return void this.open(a.conversationId);
      this.c.set({
        id: '',
        other: a.other,
        canReply: a.allowed,
        blockedReason: a.reason,
        messages: [],
        hasMore: false,
      });
      this.focus();
    } catch {
      this.notFound.set(true);
    }
  }

  private open(id: string): Promise<boolean> {
    return this.router.navigate(['/messages', id], {
      replaceUrl: true,
      state: { text: this.draft, link: this.link() ?? undefined },
    });
  }

  protected name(conv: DirectConversationView): string {
    return conv.other?.displayName || conv.other?.username || '';
  }

  protected newDay(list: DirectMessageView[], i: number): boolean {
    return (
      i === 0 ||
      new Date(list[i].createdAt).toDateString() !== new Date(list[i - 1].createdAt).toDateString()
    );
  }

  protected daysAgo(at: string): number {
    const day = (d: Date) => new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime();
    return Math.round((day(new Date()) - day(new Date(at))) / 86_400_000);
  }

  protected replyTo(m: DirectMessageView): void {
    this.replying.set(m);
    this.focus();
  }

  protected pick(): void {
    this.dialog
      .open<SendDialog, void, Sending>(SendDialog)
      .afterClosed()
      .subscribe((s) => {
        if (!s) return;
        if (s.item) this.item.set(s.item);
        if (s.route) this.attach(s.route);
        this.focus();
      });
  }

  private attach(route: string | null): void {
    this.link.set(route);
    if (route) this.cards.load([route]);
  }

  /** Los enlaces a la app, dichos con palabras. */
  protected say(text: string | undefined): string {
    return sayLinks(text ?? '', (kind) => this.i18n.translate('links.kinds.' + kind));
  }

  /** Al mensaje citado, si está cargado. */
  protected goTo(id: string): void {
    const el = document.getElementById('m-' + id);
    if (!el) return;
    el.scrollIntoView({ block: 'center' });
    this.found.set(id);
    setTimeout(() => this.found.set(null), 1500);
  }

  private sought: string | undefined;

  /** A un mensaje que puede ser antiguo: se cargan los anteriores hasta llegar a él. */
  private async seek(id: string): Promise<void> {
    if (this.sought === id) return;
    this.sought = id;
    try {
      while (this.m() === id && this.c()?.hasMore && this.c()!.messages[0]?.id > id)
        await this.loadOlder();
    } catch {
      // Sin conexión: se queda donde haya llegado
    }
    setTimeout(() => this.m() === id && this.goTo(id));
  }

  private focus(): void {
    setTimeout(() => this.box()?.nativeElement.focus());
  }

  protected continues(list: DirectMessageView[], i: number): boolean {
    return continuesGroup(list, i, side);
  }

  protected ends(list: DirectMessageView[], i: number): boolean {
    return endsGroup(list, i, side);
  }

  /** Carga los últimos mensajes; al refrescar conserva los antiguos ya cargados. */
  private async load(id: string, scroll: boolean): Promise<void> {
    try {
      const latest = await this.api.invoke(getConversation, { id });
      if (this.id() !== id) return;
      const current = this.c();
      const before = current?.messages.length ?? 0;
      if (current && current.id === latest.id) {
        const known = new Set(latest.messages.map((m) => m.id));
        const older = current.messages.filter(
          (m) => !known.has(m.id) && m.id < (latest.messages[0]?.id ?? ''),
        );
        this.c.set({
          ...latest,
          messages: [...older, ...latest.messages],
          hasMore: current.hasMore,
        });
      } else {
        this.c.set(latest);
      }
      this.inbox.refresh();
      const more = (this.c()?.messages.length ?? 0) > before;
      if (scroll ? !this.m() : more) this.scrollToEnd();
      if (more) this.inbox.touched.update((n) => n + 1);
    } catch {
      if (!this.c()) this.notFound.set(true);
    }
  }

  protected async loadOlder(): Promise<void> {
    const current = this.c();
    if (!current?.messages.length) return;
    const page = await this.api.invoke(getConversation, {
      id: current.id,
      before: current.messages[0].id,
    });
    this.c.set({
      ...current,
      messages: [...page.messages, ...current.messages],
      hasMore: page.hasMore,
    });
  }

  protected onEnter(event: Event): void {
    const e = event as KeyboardEvent;
    if (e.shiftKey) return;
    e.preventDefault();
    void this.send();
  }

  protected async send(): Promise<void> {
    const link = this.link();
    const body = [this.draft.trim(), link && location.origin + link].filter(Boolean).join('\n');
    const item = this.item();
    const current = this.c();
    if ((!body && !item) || !current || this.sending()) return;
    this.sending.set(true);
    try {
      if (!current.id) {
        const r = await this.api.invoke(sendDirectMessage, {
          body: { username: current.other!.username, body, itemId: item?.id },
        });
        this.draft = '';
        this.link.set(null);
        await this.open(r.conversationId);
        return;
      }
      const m = await this.api.invoke(replyInConversation, {
        id: current.id,
        body: { body, itemId: item?.id, replyTo: this.replying()?.id },
      });
      this.draft = '';
      this.item.set(null);
      this.replying.set(null);
      // Enviado: al recargar no vuelve a salir
      if (link) history.replaceState({ ...history.state, link: undefined }, '');
      this.link.set(null);
      // Lo que haya llegado mientras tanto se queda
      this.c.update((c) =>
        c && c.id === current.id && !c.messages.some((x) => x.id === m.id)
          ? { ...c, messages: [...c.messages, m] }
          : c,
      );
      this.inbox.touched.update((n) => n + 1);
      this.scrollToEnd();
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
    } finally {
      this.sending.set(false);
    }
  }

  protected async remove(m: DirectMessageView): Promise<void> {
    const ok = await this.dialogs.confirm(this.i18n.translate('messages.deleteConfirm'), {
      danger: true,
      confirmKey: 'messages.delete',
    });
    if (!ok) return;
    try {
      await this.api.invoke(deleteDirectMessage, { id: m.id });
      const current = this.c();
      if (current) {
        this.c.set({
          ...current,
          messages: current.messages.map((x) =>
            x.id === m.id
              ? { ...x, deleted: true, body: '', item: undefined, replyTo: undefined }
              : x,
          ),
        });
      }
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
    }
  }

  protected report(m: DirectMessageView): void {
    this.dialog.open(ReportDialog, { data: { type: 'MESSAGE', id: m.id } });
  }

  private scrollToEnd(): void {
    setTimeout(() => {
      const el = this.log()?.nativeElement;
      if (el) el.scrollTop = el.scrollHeight;
    });
  }
}
