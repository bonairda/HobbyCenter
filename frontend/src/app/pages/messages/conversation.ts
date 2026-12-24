import { SmallImage } from '../../shared/small-image';
import { BackLink } from '../../shared/back-link';
import {
  Component,
  DestroyRef,
  ElementRef,
  effect,
  inject,
  input,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule } from '@angular/material/menu';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { deleteDirectMessage } from '../../api/fn/messaging-controller/delete-direct-message';
import { getConversation } from '../../api/fn/messaging-controller/get-conversation';
import { replyInConversation } from '../../api/fn/messaging-controller/reply-in-conversation';
import { DirectConversationView } from '../../api/models/direct-conversation-view';
import { DirectMessageView } from '../../api/models/direct-message-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { MessagesService } from '../../core/messages/messages.service';
import { continuesGroup, endsGroup } from '../../shared/chat-groups';
import { Dialogs } from '../../shared/dialogs';
import { RichText } from '../../shared/rich-text';
import { ReportDialog } from '../../shared/report-button';

const POLL_MS = 10_000;
const side = (m: DirectMessageView) => String(m.mine);

/**
 * Conversación con otra persona (/messages/:id, ADR-094). Los mensajes nuevos llegan cada 10 s
 * con la pestaña visible. Los propios se pueden borrar y los de la otra persona, reportar.
 */
@Component({
  selector: 'hc-conversation',
  imports: [
    SmallImage,
    BackLink,
    RichText,
    DatePipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatMenuModule,
    MatProgressBarModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (notFound()) {
        <h1>{{ t('notFound.title') }}</h1>
        <a mat-button hcBack="/messages">{{ t('messages.back') }}</a>
      } @else if (c(); as conv) {
        <header class="head">
          @if (conv.other; as o) {
            <a class="who" [routerLink]="['/u', o.username]">
              @if (o.avatarUrl) {
                <img class="avatar" [src]="o.avatarUrl | smallImage" alt="" />
              }
              <span>
                <h1>{{ o.displayName || '@' + o.username }}</h1>
                <small>&#64;{{ o.username }}</small>
              </span>
            </a>
          } @else {
            <h1>{{ t('messages.unknownPerson') }}</h1>
          }
        </header>

        <div class="log" #log role="log" [attr.aria-label]="t('messages.log')">
          @if (conv.hasMore) {
            <button mat-button type="button" class="older" (click)="loadOlder()">
              {{ t('messages.older') }}
            </button>
          }
          @for (m of conv.messages; track m.id; let i = $index) {
            <div class="msg" [class.mine]="m.mine" [class.cont]="continues(conv.messages, i)">
              <div
                class="bubble"
                [class.deleted]="m.deleted"
                [title]="m.createdAt | date: 'medium' : undefined : language.current()"
              >
                @if (m.deleted) {
                  <em>{{ t('messages.deleted') }}</em>
                } @else {
                  <p><hc-rich-text [text]="m.body" /></p>
                }
                @if (ends(conv.messages, i)) {
                  <time [attr.datetime]="m.createdAt">{{
                    m.createdAt | date: 'short' : undefined : language.current()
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
          <form class="composer" (ngSubmit)="send()">
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('messages.write') }}</mat-label>
              <textarea
                matInput
                name="body"
                [(ngModel)]="draft"
                maxlength="2000"
                rows="2"
                (keydown.enter)="onEnter($event)"
              ></textarea>
            </mat-form-field>
            <button
              mat-flat-button
              type="submit"
              [disabled]="sending() || !draft.trim()"
              [attr.aria-label]="t('messages.send')"
            >
              <mat-icon>send</mat-icon>
            </button>
          </form>
          <p class="hint small keys">{{ t('messages.enterHint') }}</p>
        } @else {
          <p class="notice info">
            {{ t('messages.cannotReply.' + (conv.blockedReason ?? 'user-blocked')) }}
          </p>
        }
      } @else {
        <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
    }
    .head {
      display: flex;
      align-items: center;
      gap: 8px;
      margin-bottom: 8px;
    }
    .who {
      display: flex;
      align-items: center;
      gap: 10px;
      color: inherit;
      text-decoration: none;
    }
    .who h1 {
      margin: 0;
      font-size: 1.2rem;
    }
    .who small {
      color: var(--mat-sys-on-surface-variant);
    }
    .avatar {
      width: 40px;
      height: 40px;
      border-radius: 50%;
      object-fit: cover;
    }
    .log {
      display: flex;
      flex-direction: column;
      gap: 8px;
      padding: 8px 0;
      min-height: 200px;
      max-height: 60vh;
      overflow-y: auto;
    }
    .older {
      align-self: center;
    }
    .msg {
      display: flex;
      align-items: center;
      gap: 2px;
      max-width: min(85%, 640px);
    }
    .msg.cont {
      margin-top: -6px;
    }
    .msg.mine {
      align-self: flex-end;
      flex-direction: row-reverse;
    }
    .bubble {
      padding: 8px 12px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-high);
    }
    .mine .bubble {
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
    .bubble p {
      margin: 0;
      white-space: pre-wrap;
      overflow-wrap: anywhere;
    }
    .bubble time {
      display: block;
      font-size: 0.72rem;
      opacity: 0.75;
      margin-top: 2px;
    }
    .bubble.deleted {
      opacity: 0.7;
    }
    .more {
      opacity: 0.6;
    }
    .composer {
      display: flex;
      gap: 8px;
      align-items: flex-end;
      margin-top: 8px;
    }
    .composer mat-form-field {
      flex: 1;
    }
    .small {
      font-size: 0.8rem;
    }
    /* En el móvil no hay «Mayús + Intro» */
    @media (pointer: coarse) {
      .keys {
        display: none;
      }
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

  readonly id = input.required<string>();
  protected readonly c = signal<DirectConversationView | null>(null);
  protected readonly notFound = signal(false);
  protected readonly sending = signal(false);
  protected draft = '';
  private readonly log = viewChild<ElementRef<HTMLElement>>('log');

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => {
        this.c.set(null);
        this.notFound.set(false);
        void this.load(id, true);
      });
    });
    const timer = setInterval(() => {
      if (document.visibilityState === 'visible' && this.c()) void this.load(this.id(), false);
    }, POLL_MS);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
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
      if (scroll || (this.c()?.messages.length ?? 0) > before) this.scrollToEnd();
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
    const body = this.draft.trim();
    const current = this.c();
    if (!body || !current || this.sending()) return;
    this.sending.set(true);
    try {
      const m = await this.api.invoke(replyInConversation, { id: current.id, body: { body } });
      this.draft = '';
      this.c.set({ ...current, messages: [...current.messages, m] });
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
            x.id === m.id ? { ...x, deleted: true, body: '' } : x,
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
