import { Injectable, inject, signal } from '@angular/core';
import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { tap } from 'rxjs';

/** Sin pasar por el service worker, que contestaría él. */
const PING = '/actuator/health/liveness?ngsw-bypass=true';
const TIMEOUT = 8_000;
const RETRY = 10_000;

/**
 * Si se llega al servidor (ADR-145). `navigator.onLine` no basta: con una VPN (Tailscale), Android
 * puede decir que no hay red aunque la haya, y al revés. Aquí solo es la señal de que conviene
 * preguntar; lo que cuenta es que el servidor conteste. Sin conexión, se vuelve a probar solo.
 */
@Injectable({ providedIn: 'root' })
export class ConnectionService {
  readonly offline = signal(false);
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
    this.checking ??= this.reachable().then((ok) => {
      this.checking = null;
      this.offline.set(!ok);
      clearTimeout(this.timer);
      if (!ok) this.timer = setTimeout(() => this.retry(), RETRY);
    });
    return this.checking;
  }

  /** Con la app en segundo plano no se pregunta: al volver, sí. */
  private retry(): void {
    if (!document.hidden) void this.check();
  }

  private async reachable(): Promise<boolean> {
    const stop = new AbortController();
    const timer = setTimeout(() => stop.abort(), TIMEOUT);
    try {
      return (await fetch(PING, { cache: 'no-store', signal: stop.signal })).ok;
    } catch {
      return false;
    } finally {
      clearTimeout(timer);
    }
  }
}

/** Una llamada que no llega al servidor (o el 504 del service worker) hace comprobar la conexión. */
export const connectionInterceptor: HttpInterceptorFn = (req, next) => {
  const connection = inject(ConnectionService);
  return next(req).pipe(
    tap({
      error: (e: unknown) => {
        if (e instanceof HttpErrorResponse && [0, 502, 503, 504].includes(e.status)) {
          void connection.check();
        }
      },
    }),
  );
};
