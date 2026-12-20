import {
  booleanAttribute,
  Component,
  effect,
  inject,
  input,
  signal,
  untracked,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../api/api';
import { getMessagingAvailability } from '../api/fn/messaging-controller/get-messaging-availability';
import { sendDirectMessage } from '../api/fn/messaging-controller/send-direct-message';
import { MessagingAvailabilityView } from '../api/models/messaging-availability-view';
import { problemCode } from '../core/errors/problem';

/** Primer mensaje a una persona. Devuelve el id de la conversación al enviarlo. */
@Component({
  selector: 'hc-new-message-dialog',
  imports: [
    FormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('messages.newTitle', { username: data.username }) }}</h2>
      <mat-dialog-content>
        @if (error(); as code) {
          <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
        }
        <mat-form-field class="full">
          <mat-label>{{ t('messages.write') }}</mat-label>
          <textarea
            matInput
            [(ngModel)]="body"
            maxlength="2000"
            rows="4"
            cdkFocusInitial
          ></textarea>
        </mat-form-field>
        <p class="hint">{{ t('messages.newHint') }}</p>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button mat-dialog-close>{{ t('common.cancel') }}</button>
        <button mat-flat-button (click)="send()" [disabled]="sending() || !body.trim()">
          {{ t('messages.send') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .full {
      width: 100%;
      min-width: min(420px, 80vw);
    }
  `,
})
export class NewMessageDialog {
  private readonly api = inject(Api);
  private readonly ref = inject(MatDialogRef<NewMessageDialog, string>);
  protected readonly data = inject<{ username: string; text?: string }>(MAT_DIALOG_DATA);
  protected body = this.data.text ?? '';
  protected readonly sending = signal(false);
  protected readonly error = signal<string | null>(null);

  protected async send(): Promise<void> {
    this.sending.set(true);
    this.error.set(null);
    try {
      const r = await this.api.invoke(sendDirectMessage, {
        body: { username: this.data.username, body: this.body.trim() },
      });
      this.ref.close(r.conversationId);
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.sending.set(false);
    }
  }
}

/**
 * «Enviar mensaje» en el perfil de una persona (ADR-094). Si ya hablaron, abre la conversación;
 * si su privacidad no lo permite, el botón queda desactivado con el motivo.
 */
@Component({
  selector: 'hc-message-button',
  imports: [MatButtonModule, MatIconModule, MatTooltipModule, TranslocoDirective],
  template: `
    @if (availability(); as a) {
      <ng-container *transloco="let t">
        <span [matTooltip]="a.allowed ? '' : t('messages.notAllowed.' + a.reason)">
          @if (compact()) {
            <button
              mat-icon-button
              type="button"
              [disabled]="!a.allowed"
              (click)="open(a)"
              [attr.aria-label]="t('messages.sendMessage')"
            >
              <mat-icon>chat_bubble_outline</mat-icon>
            </button>
          } @else {
            <button mat-stroked-button type="button" [disabled]="!a.allowed" (click)="open(a)">
              <mat-icon>chat_bubble_outline</mat-icon>{{ t('messages.sendMessage') }}
            </button>
          }
        </span>
      </ng-container>
    }
  `,
})
export class MessageButton {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  readonly username = input.required<string>();
  /** Texto del que partir en el primer mensaje. */
  readonly text = input<string>();
  /** Solo el icono (en una lista). */
  readonly compact = input(false, { transform: booleanAttribute });
  protected readonly availability = signal<MessagingAvailabilityView | null>(null);

  constructor() {
    effect(() => {
      const username = this.username();
      untracked(() =>
        this.api
          .invoke(getMessagingAvailability, { username })
          .then((a) => this.availability.set(a))
          .catch(() => this.availability.set(null)),
      );
    });
  }

  protected open(a: MessagingAvailabilityView): void {
    if (a.conversationId) {
      void this.router.navigate(['/messages', a.conversationId]);
      return;
    }
    this.dialog
      .open<NewMessageDialog, { username: string; text?: string }, string>(NewMessageDialog, {
        data: { username: this.username(), text: this.text() },
      })
      .afterClosed()
      .subscribe((id) => id && void this.router.navigate(['/messages', id]));
  }
}
