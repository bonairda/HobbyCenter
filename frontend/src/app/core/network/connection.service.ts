import { Injectable, inject, signal } from '@angular/core';
import { HttpErrorResponse, HttpInterceptorFn, HttpResponse } from '@angular/common/http';
import { tap } from 'rxjs';

/** Sin pasar por el service worker, que contestaría él. */
const PING = '/actuator/health/liveness?ngsw-bypass=true';
const TIMEOUT = 8_000;
const RETRY = 10_000;
/** Un corte suelto no quita la pantalla: se pregunta otra vez antes de darlo por caído. */
const SECOND_TRY = 1_500;
/** Lo que se pide nada más abrir una pantalla es lo que enseña: aún no hay nada escrito que perder. */
const OPENING = 3_000;

/** SERVER: contesta, pero con un error. NETWORK: el dispositivo dice que no tiene red. UNKNOWN: una de las dos. */
export type OfflineReason = 'SERVER' | 'NETWORK' | 'UNKNOWN';

/**
 * Si se llega al servidor (ADR-145). `navigator.onLine` no basta: con una VPN (Tailscale), Android
 * puede decir que no hay red aunque la haya, y al revés. Aquí solo es la señal de que conviene
 * preguntar; lo que cuenta es que el servidor conteste. Sin conexión, se vuelve a probar solo.
 */
@Injectable({ providedIn: 'root' })
export class ConnectionService {
  readonly offline = signal(false);
  readonly reason = signal<OfflineReason>('UNKNOWN');
  /** Ha contestado alguna vez desde que se abrió la web. */
  private reached = false;
  /** Se quedó a medias una pantalla que se estaba abriendo. */
  private incomplete = false;
  private openedAt = -OPENING;
  private checking: Promise<void> | null = null;
  private timer: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    const check = () => void this.check();
    window.addEventListener('online', check);
    window.addEventListener('offline', check);
    document.addEventListener('visibilitychange', () => {
      if (!document.hidden && this.offline()) check();
    });
    if (!navigator.onLine) check();
  }

  /** Pregunta al servidor. Las llamadas a la vez comparten la misma pregunta. */
  check(): Promise<void> {
    this.checking ??= this.ask().then((problem) => {
      this.checking = null;
      clearTimeout(this.timer);
      if (problem) {
        this.reason.set(problem);
        this.offline.set(true);
        this.timer = setTimeout(() => this.retry(), RETRY);
        return;
      }
      // Lo que no llegó a cargar (la sesión o la pantalla que se abría) se carga de nuevo
      if (this.offline() && (!this.reached || this.incomplete)) this.restart();
      else this.offline.set(false);
      this.reached = true;
      this.incomplete = false;
    });
    return this.checking;
  }

  /** Una llamada ha llegado al servidor. */
  answered(): void {
    this.reached = true;
  }

  /** Se acaba de abrir una pantalla. */
  opened(): void {
    this.openedAt = performance.now();
  }

  opening(): boolean {
    return performance.now() - this.openedAt < OPENING;
  }

  missed(): void {
    this.incomplete = true;
  }

  protected restart(): void {
    location.reload();
  }

  /** Con la app en segundo plano no se pregunta: al volver, sí. */
  private retry(): void {
    if (!document.hidden) void this.check();
  }

  private async ask(): Promise<OfflineReason | null> {
    const first = await this.problem();
    if (!first || this.offline()) return first;
    await new Promise((r) => setTimeout(r, SECOND_TRY));
    return this.problem();
  }

  private async problem(): Promise<OfflineReason | null> {
    const stop = new AbortController();
    const timer = setTimeout(() => stop.abort(), TIMEOUT);
    try {
      const answer = await fetch(PING, { cache: 'no-store', signal: stop.signal });
      return answer.ok ? null : 'SERVER';
    } catch {
      return navigator.onLine ? 'UNKNOWN' : 'NETWORK';
    } finally {
      clearTimeout(timer);
    }
  }
}

/** Una llamada que no llega al servidor (o el 504 del service worker) hace comprobar la conexión. */
export const connectionInterceptor: HttpInterceptorFn = (req, next) => {
  const connection = inject(ConnectionService);
  const opening = req.method === 'GET' && connection.opening();
  return next(req).pipe(
    tap({
      next: (e) => {
        // Una lectura puede contestarla el service worker con lo guardado
        if (e instanceof HttpResponse && req.method !== 'GET') connection.answered();
      },
      error: (e: unknown) => {
        if (e instanceof HttpErrorResponse && [0, 502, 503, 504].includes(e.status)) {
          if (opening) connection.missed();
          void connection.check();
        }
      },
    }),
  );
};
