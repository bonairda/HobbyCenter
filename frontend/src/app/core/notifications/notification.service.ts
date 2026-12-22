import { DestroyRef, Injectable, effect, inject, signal, untracked } from '@angular/core';
import { Api } from '../../api/api';
import { countMyUnreadNotifications } from '../../api/fn/notification-controller/count-my-unread-notifications';
import { AuthService } from '../auth/auth.service';

/** Respaldo si el stream no está conectado. */
const POLL_MS = 5 * 60_000;
const MAX_BACKOFF_MS = 60_000;
// Sin pasar por el service worker: se queda esperando a que la respuesta acabe, y esta no acaba (ADR-225)
const STREAM_URL = '/api/v1/me/notifications/stream?ngsw-bypass=true';

/**
 * Contador de notificaciones sin leer (campana). Llega en tiempo real por Server-Sent
 * Events: se usa fetch (no EventSource) para poder enviar el token en la cabecera. Si
 * el stream se corta se reconecta con espera creciente; si el token caducó, se
 * renueva primero. Además, un sondeo cada 5 minutos por si el stream no conecta.
 */
@Injectable({ providedIn: 'root' })
export class NotificationService {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  readonly unread = signal(0);
  /** Se incrementa con cada aviso recibido (la bandeja lo usa para recargarse). */
  readonly pushes = signal(0);
  /** Hay algo nuevo en los chats, tenga o no los avisos activados (ADR-225). */
  readonly chats = signal(0);
  private timer: ReturnType<typeof setInterval> | undefined;
  private controller: AbortController | null = null;
  private backoff = 1000;
  private connected = false;

  constructor() {
    effect(() => {
      const logged = this.auth.isAuthenticated();
      untracked(() => {
        this.stop();
        if (!logged) {
          this.unread.set(0);
          return;
        }
        this.refresh();
        this.connect();
        this.timer = setInterval(() => {
          if (!this.connected && document.visibilityState === 'visible') this.refresh();
        }, POLL_MS);
      });
    });
    inject(DestroyRef).onDestroy(() => this.stop());
  }

  refresh(): void {
    this.api
      .invoke(countMyUnreadNotifications)
      .then((r) => this.unread.set(r.count))
      .catch(() => undefined);
  }

  private stop(): void {
    clearInterval(this.timer);
    this.controller?.abort();
    this.controller = null;
    this.connected = false;
  }

  private async connect(): Promise<void> {
    const controller = new AbortController();
    this.controller = controller;
    try {
      const response = await fetch(STREAM_URL, {
        headers: {
          Accept: 'text/event-stream',
          Authorization: `Bearer ${this.auth.accessToken() ?? ''}`,
        },
        signal: controller.signal,
      });
      if (response.status === 401 && (await this.auth.refresh())) {
        return this.retry(controller, 0);
      }
      if (!response.ok || !response.body) throw new Error(`stream ${response.status}`);
      this.connected = true;
      this.backoff = 1000;
      // Lo que haya llegado mientras no había conexión
      this.chats.update((n) => n + 1);
      const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
      let buffer = '';
      for (;;) {
        const { value, done } = await reader.read();
        if (done) break;
        buffer += value;
        let end: number;
        while ((end = buffer.indexOf('\n\n')) >= 0) {
          this.handle(buffer.slice(0, end));
          buffer = buffer.slice(end + 2);
        }
      }
    } catch {
      // red caída o abortado: se reintenta abajo si sigue siendo la conexión actual
    }
    this.connected = false;
    this.retry(controller, this.backoff);
    this.backoff = Math.min(this.backoff * 2, MAX_BACKOFF_MS);
  }

  private retry(controller: AbortController, delay: number): void {
    if (this.controller !== controller || controller.signal.aborted || !this.auth.isAuthenticated())
      return;
    setTimeout(() => {
      if (this.controller === controller && !controller.signal.aborted) this.connect();
    }, delay);
  }

  /** Un bloque SSE: líneas "event:" y "data:"; los comentarios (":ping") se ignoran. */
  private handle(block: string): void {
    let event = 'message';
    let data = '';
    for (const line of block.split('\n')) {
      if (line.startsWith('event:')) event = line.slice(6).trim();
      else if (line.startsWith('data:')) data += line.slice(5).trim();
    }
    if (event === 'chat') this.chats.update((n) => n + 1);
    if (event !== 'unread' || !data) return;
    try {
      const count = Number(JSON.parse(data).count);
      if (count > this.unread()) this.pushes.update((n) => n + 1);
      this.unread.set(count);
    } catch {
      // evento mal formado: se ignora
    }
  }
}
