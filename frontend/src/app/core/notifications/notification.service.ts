import { DestroyRef, Injectable, effect, inject, signal, untracked } from '@angular/core';
import { Api } from '../../api/api';
import { countMyUnreadNotifications } from '../../api/functions';
import { AuthService } from '../auth/auth.service';

const POLL_MS = 60_000;

/**
 * Contador de notificaciones sin leer para la campana de la cabecera. Se consulta al
 * iniciar sesión, cada minuto mientras la pestaña está visible y al volver a ella.
 */
@Injectable({ providedIn: 'root' })
export class NotificationService {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  readonly unread = signal(0);
  private timer: ReturnType<typeof setInterval> | undefined;

  constructor() {
    effect(() => {
      const logged = this.auth.isAuthenticated();
      untracked(() => {
        clearInterval(this.timer);
        if (!logged) {
          this.unread.set(0);
          return;
        }
        this.refresh();
        this.timer = setInterval(() => {
          if (document.visibilityState === 'visible') this.refresh();
        }, POLL_MS);
      });
    });
    const onVisible = () => {
      if (document.visibilityState === 'visible' && this.auth.isAuthenticated()) this.refresh();
    };
    document.addEventListener('visibilitychange', onVisible);
    inject(DestroyRef).onDestroy(() => {
      clearInterval(this.timer);
      document.removeEventListener('visibilitychange', onVisible);
    });
  }

  refresh(): void {
    this.api
      .invoke(countMyUnreadNotifications)
      .then((r) => this.unread.set(r.count))
      .catch(() => undefined);
  }
}
