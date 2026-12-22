import { BackLink } from '../../shared/back-link';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { answerSupportTicket } from '../../api/fn/support-controller/answer-support-ticket';
import { getAdminSupportTicket } from '../../api/fn/support-controller/get-admin-support-ticket';
import { updateSupportTicket } from '../../api/fn/support-controller/update-support-ticket';
import { AdminSupportTicketView } from '../../api/models/admin-support-ticket-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { MessagesService } from '../../core/messages/messages.service';
import { NotificationService } from '../../core/notifications/notification.service';
import {
  isClosed,
  isIdea,
  SUPPORT_KINDS,
  SUPPORT_STATUSES,
  SupportBody,
  SupportKind,
  SupportStatus,
  SupportTags,
  SupportThread,
} from '../support/support-bits';

/** Atender una solicitud (/admin/support/:id, ADR-122): estado, respuesta visible y conversación. */
@Component({
  selector: 'hc-admin-support-ticket',
  imports: [
    BackLink,
    DatePipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    TranslocoDirective,
    SupportBody,
    SupportTags,
    SupportThread,
  ],
  template: `
    <ng-container *transloco="let t">
      <a mat-button class="back" hcBack="/admin/support">
        <mat-icon>arrow_back</mat-icon>{{ t('support.title') }}
      </a>
      @if (notFound()) {
        <h1 class="page-title">{{ t('notFound.title') }}</h1>
      } @else if (view(); as v) {
        <h1 class="page-title">{{ v.detail.ticket.title }}</h1>
        <div class="meta">
          <hc-support-tags [ticket]="v.detail.ticket" />
          @if (v.author) {
            <a [routerLink]="['/u', v.author]">&#64;{{ v.author }}</a>
          } @else {
            <span>{{ t('messages.unknownPerson') }}</span>
          }
          <time [attr.datetime]="v.detail.ticket.createdAt">{{
            v.detail.ticket.createdAt | date: 'medium' : undefined : language.current()
          }}</time>
          @if (idea()) {
            <span>{{ t('support.vote', { count: v.detail.ticket.votes }) }}</span>
          }
        </div>
        <hc-support-body [text]="v.detail.body" [images]="v.detail.imageUrls" />
        @if (v.context; as c) {
          <p class="context">
            {{ c.page }} · {{ c.screen }} · {{ c.language }} ·
            {{ t(c.app ? 'support.fromApp' : 'support.fromBrowser') }}<br />{{ c.browser }}
          </p>
        }

        <form class="manage" (ngSubmit)="save()">
          <h2>{{ t('support.admin.manage') }}</h2>
          @if (idea() && v.detail.ticket.status === 'NEW') {
            <p class="notice info">{{ t('support.admin.publishHint') }}</p>
          }
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('support.admin.status') }}</mat-label>
              <mat-select name="status" [(ngModel)]="status">
                @for (s of statuses; track s) {
                  <mat-option [value]="s">{{ t('support.statuses.' + s) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('support.kind') }}</mat-label>
              <mat-select name="kind" [(ngModel)]="kind">
                @for (k of kinds(); track k) {
                  <mat-option [value]="k">{{ t('support.kinds.' + k) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          </div>
          <mat-form-field>
            <mat-label>{{ t('support.admin.note') }}</mat-label>
            <textarea matInput name="note" [(ngModel)]="note" rows="2" maxlength="1000"></textarea>
            <mat-hint>{{
              t(idea() ? 'support.admin.noteHintPublic' : 'support.admin.noteHint')
            }}</mat-hint>
          </mat-form-field>
          <button mat-flat-button type="submit" [disabled]="busy()">{{ t('common.save') }}</button>
        </form>

        <hc-support-thread
          [messages]="v.detail.messages"
          [forStaff]="true"
          [closed]="closed()"
          [busy]="busy()"
          [(draft)]="draft"
          (send)="answer($event)"
        />
      } @else {
        <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
      max-width: 820px;
    }
    h1 {
      overflow-wrap: anywhere;
    }
    .back {
      margin-left: -12px;
    }
    .meta,
    .row {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 12px;
    }
    .meta,
    .context {
      color: var(--mat-sys-on-surface-variant);
    }
    .context {
      font: var(--mat-sys-body-small);
      overflow-wrap: anywhere;
    }
    .manage {
      display: flex;
      flex-direction: column;
      margin-top: 20px;
      padding: 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      h2 {
        font: var(--mat-sys-title-medium);
        margin: 0 0 12px;
      }
      button {
        align-self: flex-end;
        margin-top: 12px;
      }
    }
  `,
})
export class AdminSupportTicket {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly inbox = inject(MessagesService);
  private readonly notifications = inject(NotificationService);
  protected readonly language = inject(LanguageService);

  readonly id = input.required<string>();
  protected readonly statuses = SUPPORT_STATUSES;
  protected readonly view = signal<AdminSupportTicketView | null>(null);
  protected readonly notFound = signal(false);
  protected readonly busy = signal(false);
  protected readonly draft = signal('');
  protected status: SupportStatus = 'NEW';
  protected kind: SupportKind = 'HELP';
  protected note = '';

  constructor() {
    effect(() => {
      this.id();
      untracked(() => {
        this.view.set(null);
        void this.load(true);
      });
    });
    // Llega algo nuevo: se ve sin perder lo que se esté editando
    effect(() => {
      if (this.notifications.chats()) untracked(() => void this.load(false));
    });
  }

  protected idea(): boolean {
    const v = this.view();
    return !!v && isIdea(v.detail.ticket.kind);
  }

  protected closed(): boolean {
    const v = this.view();
    return !!v && isClosed(v.detail.ticket.status);
  }

  /** Algo enviado en privado no se puede convertir en una idea pública. */
  protected kinds(): SupportKind[] {
    return this.idea() ? SUPPORT_KINDS : SUPPORT_KINDS.filter((k) => !isIdea(k));
  }

  protected save(): Promise<void> {
    return this.run(async () => {
      await this.api.invoke(updateSupportTicket, {
        id: this.id(),
        body: { status: this.status, kind: this.kind, note: this.note.trim() },
      });
      this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2500 });
      await this.load(true);
    });
  }

  protected answer(body: string): Promise<void> {
    return this.run(async () => {
      const before = this.view()?.detail.ticket.status;
      await this.api.invoke(answerSupportTicket, { id: this.id(), body: { body } });
      this.draft.set('');
      await this.load(false);
      // Responder puede mover el estado; lo que se esté editando en el formulario no se pierde
      if (this.status === before) this.status = this.view()?.detail.ticket.status ?? this.status;
    });
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
    } finally {
      this.busy.set(false);
    }
  }

  private async load(resetForm: boolean): Promise<void> {
    try {
      const view = await this.api.invoke(getAdminSupportTicket, { id: this.id() });
      this.view.set(view);
      this.inbox.read('SUPPORT', view.detail.ticket.id);
      if (resetForm) {
        this.status = view.detail.ticket.status;
        this.kind = view.detail.ticket.kind;
        this.note = view.detail.ticket.note ?? '';
      }
    } catch {
      if (!this.view()) this.notFound.set(true);
    }
  }
}
