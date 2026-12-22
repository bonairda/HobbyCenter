import { BackLink } from '../../shared/back-link';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getSupportTicket } from '../../api/fn/support-controller/get-support-ticket';
import { replySupportTicket } from '../../api/fn/support-controller/reply-support-ticket';
import { solveSupportTicket } from '../../api/fn/support-controller/solve-support-ticket';
import { unvoteSupportIdea } from '../../api/fn/support-controller/unvote-support-idea';
import { voteSupportIdea } from '../../api/fn/support-controller/vote-support-idea';
import { SupportTicketView } from '../../api/models/support-ticket-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { MessagesService } from '../../core/messages/messages.service';
import { NotificationService } from '../../core/notifications/notification.service';
import { isClosed, isIdea, SupportBody, SupportTags, SupportThread } from './support-bits';

/** Una solicitud (/support/:id): su estado, la respuesta del equipo y la conversación (ADR-122). */
@Component({
  selector: 'hc-support-ticket',
  imports: [
    BackLink,
    DatePipe,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    RouterLink,
    TranslocoDirective,
    SupportBody,
    SupportTags,
    SupportThread,
  ],
  template: `
    <ng-container *transloco="let t">
      <a
        mat-button
        class="back"
        hcBack="/support"
        [hcBackQuery]="{ tab: view()?.ticket?.mine ? 'mine' : null }"
      >
        <mat-icon>arrow_back</mat-icon>{{ t('support.title') }}
      </a>
      @if (notFound()) {
        <h1 class="page-title">{{ t('notFound.title') }}</h1>
      } @else if (view(); as v) {
        <h1 class="page-title">{{ v.ticket.title }}</h1>
        <div class="meta">
          <hc-support-tags [ticket]="v.ticket" />
          <time [attr.datetime]="v.ticket.createdAt">{{
            v.ticket.createdAt | date: 'medium' : undefined : language.current()
          }}</time>
        </div>
        @if (v.ticket.mine && v.ticket.status === 'NEW') {
          <p class="notice info">
            {{ t(idea() ? 'support.pendingIdea' : 'support.pendingPrivate') }}
          </p>
        }
        @if (v.ticket.status === 'WAITING' && v.ticket.mine) {
          <p class="notice info">{{ t('support.waiting') }}</p>
        }
        @if (v.ticket.note) {
          <section class="note">
            <strong>{{ t('support.team') }}</strong>
            <p>{{ v.ticket.note }}</p>
          </section>
        }
        <hc-support-body [text]="v.body" [images]="v.imageUrls" />

        <div class="actions">
          @if (idea() && v.ticket.status !== 'NEW') {
            <button
              mat-stroked-button
              type="button"
              [attr.aria-pressed]="v.ticket.voted"
              [disabled]="closed() && !v.ticket.voted"
              (click)="vote(!v.ticket.voted)"
            >
              <mat-icon>{{ v.ticket.voted ? 'thumb_up' : 'thumb_up_off_alt' }}</mat-icon>{{
                t('support.vote', { count: v.ticket.votes })
              }}
            </button>
          }
          @if (v.ticket.mine && !idea() && !closed()) {
            <button mat-stroked-button type="button" (click)="solve()">
              <mat-icon>check_circle</mat-icon>{{ t('support.solve') }}
            </button>
          }
        </div>
        @if (v.ticket.mine) {
          <hc-support-thread
            [messages]="v.messages"
            [closed]="closed()"
            [busy]="busy()"
            [(draft)]="draft"
            (send)="reply($event)"
          >
            <a mat-stroked-button routerLink="/support/new" [queryParams]="{ kind: v.ticket.kind }">
              <mat-icon>add</mat-icon>{{ t('support.openAnother') }}
            </a>
          </hc-support-thread>
        }
      } @else {
        <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
      max-width: 760px;
    }
    h1 {
      overflow-wrap: anywhere;
    }
    .back {
      margin-left: -12px;
    }
    .meta,
    .actions {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 12px;
      color: var(--mat-sys-on-surface-variant);
    }
    .actions {
      margin-top: 16px;
    }
    .note {
      margin-top: 16px;
      padding: 12px 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      overflow-wrap: anywhere;
      p {
        margin: 4px 0 0;
        white-space: pre-wrap;
      }
    }
  `,
})
export class SupportTicket {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly inbox = inject(MessagesService);
  private readonly notifications = inject(NotificationService);
  protected readonly language = inject(LanguageService);

  readonly id = input.required<string>();
  protected readonly view = signal<SupportTicketView | null>(null);
  protected readonly notFound = signal(false);
  protected readonly busy = signal(false);
  protected readonly draft = signal('');

  constructor() {
    effect(() => {
      this.id();
      // Una respuesta o un cierre del equipo: se recarga
      this.notifications.chats();
      untracked(() => void this.load());
    });
  }

  protected idea(): boolean {
    const v = this.view();
    return !!v && isIdea(v.ticket.kind);
  }

  protected closed(): boolean {
    const v = this.view();
    return !!v && isClosed(v.ticket.status);
  }

  protected vote(on: boolean): Promise<void> {
    return this.run(() =>
      this.api.invoke(on ? voteSupportIdea : unvoteSupportIdea, { id: this.id() }),
    );
  }

  protected solve(): Promise<void> {
    return this.run(() => this.api.invoke(solveSupportTicket, { id: this.id() }));
  }

  protected reply(body: string): Promise<void> {
    return this.run(async () => {
      await this.api.invoke(replySupportTicket, { id: this.id(), body: { body } });
      this.draft.set('');
    });
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      await this.load();
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
    } finally {
      this.busy.set(false);
    }
  }

  private async load(): Promise<void> {
    const id = this.id();
    try {
      const view = await this.api.invoke(getSupportTicket, { id });
      if (id !== this.id()) return;
      this.view.set(view);
      this.notFound.set(false);
      if (view.ticket.mine) this.inbox.read('SUPPORT', id);
    } catch {
      if (id === this.id() && this.view()?.ticket.id !== id) this.notFound.set(true);
    }
  }
}
