import {
  booleanAttribute,
  Component,
  effect,
  inject,
  input,
  signal,
  untracked,
} from '@angular/core';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../api/api';
import { getMessagingAvailability } from '../api/fn/messaging-controller/get-messaging-availability';
import { MessagingAvailabilityView } from '../api/models/messaging-availability-view';

/**
 * «Enviar mensaje» en el perfil de una persona (ADR-094). Abre el chat, también si aún
 * no han hablado (ADR-313); si su privacidad no lo permite, el botón queda desactivado con el motivo.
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
  private readonly router = inject(Router);
  readonly username = input.required<string>();
  /** Texto del que partir. */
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
    const to = a.conversationId ? [a.conversationId] : ['to', this.username()];
    void this.router.navigate(['/messages', ...to], { state: { text: this.text() } });
  }
}
