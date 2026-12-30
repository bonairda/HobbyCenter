import { NetworkQuality } from '../network/network-quality';
import { DestroyRef, Injectable, effect, inject, signal, untracked } from '@angular/core';
import { Api } from '../../api/api';
import { countMyUnreadNotifications } from '../../api/fn/notification-controller/count-my-unread-notifications';
import { AuthService } from '../auth/auth.service';

/** Respaldo si el stream no está conectado. */
const POLL_MS = 5 * 60_000;
const MAX_BACKOFF_MS = 60_000;
/** El servidor da señales cada 25 s: sin nada en este tiempo, la conexión está muerta aunque no lo diga. */
const SILENCE_MS = 60_000;
const CHECK_MS = 20_000;
// Sin pasar por el service worker: se queda esperando a que la respuesta acabe, y esta no acaba (ADR-225)
const STREAM_URL = '/api/v1/me/notifications/stream?ngsw-bypass=true';

/**
 * Una tanda del escáner que ha cambiado; {@code added}, con una carta más; {@code chosen}, de cuál se acaba
 * de decir qué carta es (ADR-377).
 */
export interface ScanNews {
  session: string;
  hobby: string;
  section: string | null;
  added: boolean;
  chosen?: string | null;
}

/**
 * Contador de notificaciones sin leer (campana). Llega en tiempo real por Server-Sent
 * Events: se usa fetch (no EventSource) para poder enviar el token en la cabecera. Si
 * el stream se corta se reconecta con espera creciente; si el token caducó, se
 * renueva primero. Un móvil que se suspende deja la conexión muerta sin avisar: si lleva
 * un rato callada, o al volver a la app, se abre otra (ADR-273). Además, un sondeo cada
 * 5 minutos por si el stream no conecta.
 */
@Injectable({ providedIn: 'root' })
export class NotificationService {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly quality = inject(NetworkQuality);
  readonly unread = signal(0);
  /** Se incrementa con cada aviso recibido (la bandeja lo usa para recargarse). */
  readonly pushes = signal(0);
  /** Hay algo nuevo en los chats, tenga o no los avisos activados (ADR-225). */
  readonly chats = signal(0);
  /** Lo último escaneado con cualquier dispositivo de la cuenta (ADR-358). */
  readonly scans = signal<ScanNews | null>(null);
  /** Alguien ha abierto en otra pantalla la vista de la cámara (ADR-359). */
  readonly cameraWatched = signal(0);
  /** Veces que ha vuelto la conexión: lo que se ve en directo se pide otra vez. */
  readonly reconnected = signal(0);
  private timer: ReturnType<typeof setInterval> | undefined;
  private controller: AbortController | null = null;
  private backoff = 1000;
  private connected = false;
  private reconnecting = false;
  private lastSignal = 0;
  private lastCount = 0;

  constructor() {
    effect(() => {
      const logged = this.auth.isAuthenticated();
      untracked(() => {
        this.stop();
        if (!logged) {
          this.unread.set(0);
          return;
        }
        this.quality.later(() => {
          if (!this.auth.isAuthenticated()) return;
          this.refresh();
          void this.connect();
        });
        this.timer = setInterval(() => this.check(), CHECK_MS);
      });
    });
    // Al volver a la app o a la pestaña no se espera: si la conexión murió, se abre otra ya
    const back = () => this.check(true);
    document.addEventListener('visibilitychange', back);
    inject(DestroyRef).onDestroy(() => {
      document.removeEventListener('visibilitychange', back);
      this.stop();
    });
  }

  private check(back = false): void {
    if (document.visibilityState !== 'visible' || !this.controller) return;
    const silent = this.connected && Date.now() - this.lastSignal > SILENCE_MS;
    if (silent || (back && !this.connected)) {
      this.controller.abort();
      this.connected = false;
      this.backoff = 1000;
      void this.connect();
    } else if (!this.connected && Date.now() - this.lastCount > POLL_MS) this.refresh();
  }

  refresh(): void {
    this.lastCount = Date.now();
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
    // Al abrir con lo guardado, la sesión aún se está renovando
    await this.auth.renewing?.();
    if (this.controller !== controller) return;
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
      this.lastSignal = Date.now();
      this.backoff = 1000;
      // Lo que haya llegado mientras no había conexión
      if (this.reconnecting) {
        this.chats.update((n) => n + 1);
        this.reconnected.update((n) => n + 1);
      }
      this.reconnecting = true;
      const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
      let buffer = '';
      for (;;) {
        const { value, done } = await reader.read();
        if (done) break;
        this.lastSignal = Date.now();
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
    // Cortada para abrir otra: la nueva es la que cuenta
    if (this.controller !== controller) return;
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
    if (event === 'camera') this.cameraWatched.update((n) => n + 1);
    if ((event !== 'unread' && event !== 'scan') || !data) return;
    try {
      if (event === 'scan') {
        this.scans.set(JSON.parse(data) as ScanNews);
        return;
      }
      const count = Number(JSON.parse(data).count);
      if (count > this.unread()) this.pushes.update((n) => n + 1);
      this.unread.set(count);
    } catch {
      // evento mal formado: se ignora
    }
  }
}
