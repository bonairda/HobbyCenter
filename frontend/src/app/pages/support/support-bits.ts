import { RichText } from '../../shared/rich-text';
import { Component, inject, input, model, output } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';
import { SupportMessageView } from '../../api/models/support-message-view';
import { SupportTicketRow } from '../../api/models/support-ticket-row';
import { LanguageService } from '../../core/i18n/language.service';
import { continuesGroup, endsGroup } from '../../shared/chat-groups';

const author = (m: SupportMessageView) => `${m.staff}:${m.mine}:${m.author ?? ''}`;

export type SupportKind = SupportTicketRow['kind'];
export type SupportStatus = SupportTicketRow['status'];

export const SUPPORT_KINDS: SupportKind[] = ['FEATURE', 'IMPROVEMENT', 'BUG', 'HELP'];
export const SUPPORT_STATUSES: SupportStatus[] = [
  'NEW',
  'REVIEWING',
  'PLANNED',
  'IN_PROGRESS',
  'WAITING',
  'DONE',
  'DECLINED',
];
export const KIND_ICONS: Record<SupportKind, string> = {
  FEATURE: 'lightbulb',
  IMPROVEMENT: 'auto_fix_high',
  BUG: 'bug_report',
  HELP: 'help',
};

/** Las ideas se publican y se votan; los errores y la ayuda son privados (ADR-122). */
export function isIdea(kind: SupportKind): boolean {
  return kind === 'FEATURE' || kind === 'IMPROVEMENT';
}

export function isClosed(status: SupportStatus): boolean {
  return status === 'DONE' || status === 'DECLINED';
}

/** Tipo y estado de una solicitud. */
@Component({
  selector: 'hc-support-tags',
  imports: [MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <span class="tag">
        <mat-icon aria-hidden="true">{{ icons[ticket().kind] }}</mat-icon>{{
          t('support.kinds.' + ticket().kind)
        }}
      </span>
      <span class="tag status" [attr.data-status]="ticket().status">{{
        t('support.statuses.' + ticket().status)
      }}</span>
    </ng-container>
  `,
  styles: `
    :host {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
    }
    .tag {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      font: var(--mat-sys-label-medium);
      padding: 2px 10px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-surface-container-high);
      color: var(--mat-sys-on-surface);
      mat-icon {
        font-size: 16px;
        width: 16px;
        height: 16px;
      }
    }
    .status {
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
    .status[data-status='WAITING'] {
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
    }
    .status[data-status='DONE'] {
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
  `,
})
export class SupportTags {
  readonly ticket = input.required<Pick<SupportTicketRow, 'kind' | 'status'>>();
  protected readonly icons = KIND_ICONS;
}

/** Una solicitud en una lista, con su botón de votar si es una idea publicada. */
@Component({
  selector: 'hc-support-card',
  imports: [DatePipe, RouterLink, MatButtonModule, MatIconModule, TranslocoDirective, SupportTags],
  template: `
    <ng-container *transloco="let t">
      @if (votable()) {
        <button
          mat-stroked-button
          type="button"
          class="vote"
          [class.on]="ticket().voted"
          [attr.aria-pressed]="ticket().voted"
          [disabled]="closed()"
          (click)="vote.emit(!ticket().voted)"
        >
          <mat-icon>{{ ticket().voted ? 'thumb_up' : 'thumb_up_off_alt' }}</mat-icon>
          <span aria-hidden="true">{{ ticket().votes }}</span>
          <span class="cdk-visually-hidden">{{
            t('support.voteFor', { count: ticket().votes, title: ticket().title })
          }}</span>
        </button>
      }
      <div class="body">
        <a [routerLink]="[base(), ticket().id]">{{ ticket().title }}</a>
        <p>{{ ticket().excerpt }}</p>
        @if (ticket().note) {
          <p class="note"><mat-icon aria-hidden="true">reply</mat-icon>{{ ticket().note }}</p>
        }
        <div class="foot">
          <hc-support-tags [ticket]="ticket()" />
          @if (author(); as a) {
            <span>&#64;{{ a }}</span>
          }
          <time [attr.datetime]="ticket().createdAt">{{
            ticket().createdAt | date: 'mediumDate' : undefined : language.current()
          }}</time>
          <ng-content />
        </div>
      </div>
    </ng-container>
  `,
  styles: `
    :host {
      display: flex;
      gap: 16px;
      align-items: flex-start;
      padding: 16px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-lowest);
    }
    .vote {
      flex: none;
      min-width: 76px;
    }
    .vote.on {
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
    .body {
      flex: 1;
      min-width: 0;
      overflow-wrap: anywhere;
      a {
        font: var(--mat-sys-title-medium);
        color: inherit;
      }
      p {
        margin: 4px 0 8px;
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .note mat-icon {
      font-size: 16px;
      width: 16px;
      height: 16px;
      margin-right: 4px;
      vertical-align: text-bottom;
    }
    .foot {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class SupportCard {
  readonly ticket = input.required<SupportTicketRow>();
  readonly author = input<string | null | undefined>();
  /** Ruta de la ficha: la de la persona o la del equipo. */
  readonly base = input('/support');
  readonly votable = input(false);
  readonly vote = output<boolean>();
  protected readonly language = inject(LanguageService);
  protected closed(): boolean {
    return isClosed(this.ticket().status) && !this.ticket().voted;
  }
}

/** Conversación de una solicitud y el cuadro para responder. */
@Component({
  selector: 'hc-support-thread',
  imports: [
    RichText,
    DatePipe,
    FormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2>{{ t('support.conversation') }}</h2>
      <ol>
        @for (m of messages(); track m.id; let i = $index) {
          <li
            [class.right]="m.staff === forStaff()"
            [class.cont]="continues(i)"
            [title]="m.createdAt | date: 'medium' : undefined : language.current()"
          >
            @if (!continues(i)) {
              <strong [class.cdk-visually-hidden]="m.mine">{{
                m.mine
                  ? t('support.you')
                  : m.staff && !forStaff()
                    ? t('support.team')
                    : '@' + (m.author ?? '')
              }}</strong>
            }
            <p><hc-rich-text [text]="m.body" /></p>
            @if (ends(i)) {
              <time [attr.datetime]="m.createdAt">{{
                m.createdAt | date: 'short' : undefined : language.current()
              }}</time>
            }
          </li>
        } @empty {
          <li class="none">
            {{ t(forStaff() ? 'support.noMessagesStaff' : 'support.noMessages') }}
          </li>
        }
      </ol>
      @if (closed()) {
        <p class="closed">
          <mat-icon aria-hidden="true">lock</mat-icon
          >{{ t(forStaff() ? 'support.closedStaff' : 'support.closed') }}
        </p>
        <ng-content />
      } @else {
        <form (ngSubmit)="submit()">
          <mat-form-field subscriptSizing="dynamic">
            <mat-label>{{ t('support.write') }}</mat-label>
            <textarea matInput name="body" rows="3" maxlength="2000" [(ngModel)]="draft"></textarea>
          </mat-form-field>
          <button mat-flat-button type="submit" [disabled]="busy() || !draft().trim()">
            <mat-icon>send</mat-icon>{{ t('messages.send') }}
          </button>
        </form>
      }
    </ng-container>
  `,
  styles: `
    h2 {
      font: var(--mat-sys-title-medium);
      margin: 24px 0 8px;
    }
    ol {
      list-style: none;
      margin: 0 0 16px;
      padding: 0;
      display: flex;
      flex-direction: column;
      gap: 8px;
    }
    li {
      align-self: flex-start;
      max-width: 85%;
      padding: 8px 12px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-high);
      overflow-wrap: anywhere;
      p {
        margin: 2px 0;
        white-space: pre-wrap;
      }
      strong,
      time {
        font: var(--mat-sys-label-small);
      }
    }
    li.right {
      align-self: flex-end;
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
    li.cont {
      margin-top: -6px;
    }
    .closed {
      display: flex;
      align-items: center;
      gap: 8px;
      color: var(--mat-sys-on-surface-variant);
      mat-icon {
        flex: none;
      }
    }
    li.none {
      background: none;
      padding: 0;
      max-width: none;
      color: var(--mat-sys-on-surface-variant);
    }
    form {
      display: flex;
      flex-direction: column;
      align-items: flex-end;
      gap: 8px;
      mat-form-field {
        width: 100%;
      }
    }
  `,
})
export class SupportThread {
  readonly messages = input.required<SupportMessageView[]>();
  readonly forStaff = input(false);
  /** Cerrada: se lee, pero ya no se escribe (ADR-225). */
  readonly closed = input(false);
  readonly busy = input(false);
  /** La pantalla lo vacía cuando se ha enviado: si falla, no se pierde lo escrito. */
  readonly draft = model('');
  readonly send = output<string>();
  protected readonly language = inject(LanguageService);

  protected continues(i: number): boolean {
    return continuesGroup(this.messages(), i, author);
  }

  protected ends(i: number): boolean {
    return endsGroup(this.messages(), i, author);
  }

  protected submit(): void {
    const text = this.draft().trim();
    if (text && !this.busy()) this.send.emit(text);
  }
}

/** Texto y capturas de una solicitud. */
@Component({
  selector: 'hc-support-body',
  imports: [TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <p>{{ text() }}</p>
      @if (images().length) {
        <div class="images">
          @for (url of images(); track url) {
            <a [href]="url" target="_blank" rel="noopener">
              <img [src]="url + '?size=thumb'" [alt]="t('support.image', { n: $index + 1 })" />
            </a>
          }
        </div>
      }
    </ng-container>
  `,
  styles: `
    p {
      white-space: pre-wrap;
      overflow-wrap: anywhere;
    }
    .images {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      img {
        height: 160px;
        max-width: 100%;
        object-fit: contain;
        border: 1px solid var(--mat-sys-outline-variant);
        border-radius: var(--hc-radius-sm);
      }
    }
  `,
})
export class SupportBody {
  readonly text = input.required<string>();
  readonly images = input.required<string[]>();
}
