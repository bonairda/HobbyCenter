import { NetworkQuality } from '../network/network-quality';
import { DestroyRef, Injectable, effect, inject, signal, untracked } from '@angular/core';
import { Api } from '../../api/api';
import { countMyUnreadThreads } from '../../api/fn/messaging-controller/count-my-unread-threads';
import { markInboxThreadRead } from '../../api/fn/messaging-controller/mark-inbox-thread-read';
import { AuthService } from '../auth/auth.service';
import { NotificationService } from '../notifications/notification.service';

// Lo nuevo llega por el aviso en directo; esto es solo por si se corta (ADR-272)
const POLL_MS = 5 * 60_000;

/**
 * Hilos con mensajes sin leer de la bandeja única (ADR-094), para el icono de la cabecera. Se
 * actualiza con cada aviso que llega, al abrir la bandeja y cada minuto con la pestaña visible.
 */
@Injectable({ providedIn: 'root' })
export class MessagesService {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly quality = inject(NetworkQuality);
  private readonly notifications = inject(NotificationService);
  readonly unread = signal(0);
  /** Se ha escrito o leído algo desde esta pestaña: la lista de chats se vuelve a pedir. */
  readonly touched = signal(0);
  private timer: ReturnType<typeof setInterval> | undefined;
  private soon: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    effect(() => {
      const logged = this.auth.isAuthenticated();
      // Cada aviso o mensaje nuevo vuelve a contar
      this.notifications.pushes();
      this.notifications.chats();
      untracked(() => {
        clearInterval(this.timer);
        clearTimeout(this.soon);
        if (!logged || this.auth.impersonating()) {
          this.unread.set(0);
          return;
        }
        // Varios avisos seguidos se cuentan una vez
        clearTimeout(this.soon);
        this.soon = setTimeout(() => this.quality.later(() => this.refresh()), 100);
        this.timer = setInterval(() => {
          if (document.visibilityState === 'visible') this.refresh();
        }, POLL_MS);
      });
    });
    inject(DestroyRef).onDestroy(() => clearInterval(this.timer));
  }

  /** Al abrir un hilo del mercado, de una reserva o de ayuda: queda leído en la bandeja. */
  read(source: 'MARKETPLACE' | 'RESERVATION' | 'SUPPORT', threadId: string): void {
    if (this.auth.impersonating()) return;
    this.api
      .invoke(markInboxThreadRead, { body: { source, threadId } })
      .then(() => this.refresh())
      .catch(() => undefined);
  }

  refresh(): void {
    this.api
      .invoke(countMyUnreadThreads)
      .then((r) => this.unread.set(r.count))
      .catch(() => undefined);
  }
}
