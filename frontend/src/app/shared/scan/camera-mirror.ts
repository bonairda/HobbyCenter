import { inject, Injectable, signal } from '@angular/core';
import { AuthService } from '../../core/auth/auth.service';

// Sin pasar por el service worker: quien mira se queda esperando la siguiente imagen
const URL_ = '/api/v1/me/scan-camera';
const STREAM = URL_ + '/stream';
const BYPASS = 'ngsw-bypass=true';
/** Unas ocho imágenes por segundo, si la red da para ello: la siguiente sale al llegar la anterior. */
const EVERY_MS = 120;
/** Sin imagen nueva en este tiempo, la cámara se ha cerrado. */
const GONE_MS = 4_000;
const RETRY_MS = 3_000;
const TRIES = 5;

const wait = (ms: number) => new Promise<void>((r) => setTimeout(r, ms));

/**
 * La cámara del móvil, en otra pantalla de la misma cuenta (ADR-359). El móvil solo envía mientras
 * alguien mira, y lo dice; las imágenes no se guardan en ningún sitio.
 */
@Injectable({ providedIn: 'root' })
export class CameraMirror {
  private readonly auth = inject(AuthService);
  /** Se está viendo en otra pantalla. */
  readonly sending = signal(false);
  /** Se ha dicho que no, hasta volver a abrir la app. */
  private refused = false;
  private busy = false;
  /** Han vuelto a mirar mientras se terminaba de enviar. */
  private again = false;

  refuse(): void {
    this.refused = true;
    this.sending.set(false);
  }

  /** Envía lo que da {@code frame} mientras alguien mira y la cámara siga {@code on}. */
  async send(on: () => boolean, frame: () => Promise<Blob | null>): Promise<void> {
    if (this.refused) return;
    if (this.busy) {
      this.again = true;
      return;
    }
    this.busy = true;
    this.again = false;
    try {
      let watching = await this.ask(URL_ + '?' + BYPASS);
      let failed = 0;
      while (watching && on() && !this.refused) {
        const started = performance.now();
        const body = await frame();
        if (body) {
          const answer = await this.ask(STREAM + '?' + BYPASS, {
            method: 'PUT',
            headers: { 'Content-Type': 'image/jpeg' },
            body,
          });
          failed = answer === null ? failed + 1 : 0;
          if (answer === null && failed < TRIES) await wait(RETRY_MS);
          else watching = answer;
        }
        this.sending.set(!!watching && !this.refused && failed === 0);
        await wait(Math.max(body ? 20 : 500, EVERY_MS - (performance.now() - started)));
      }
    } finally {
      this.busy = false;
      this.sending.set(false);
    }
    if (this.again && on()) await this.send(on, frame);
  }

  /** Mira la cámara del otro dispositivo: cada imagen, o null si no hay. @returns para dejar de mirar */
  watch(show: (image: Blob | null) => void): () => void {
    const stop = new AbortController();
    let gone: ReturnType<typeof setTimeout> | undefined;
    const run = async () => {
      let seen = '0';
      while (!stop.signal.aborted) {
        if (document.hidden) {
          await wait(500);
          continue;
        }
        try {
          const response = await this.fetch(`${STREAM}?seen=${seen}&${BYPASS}`, {
            signal: stop.signal,
          });
          if (response.status === 200) {
            seen = response.headers.get('X-Frame') ?? '0';
            const image = await response.blob();
            if (stop.signal.aborted) return;
            clearTimeout(gone);
            gone = setTimeout(() => show(null), GONE_MS);
            show(image);
          } else if (response.status !== 204) {
            await wait(RETRY_MS);
          }
        } catch {
          if (!stop.signal.aborted) await wait(RETRY_MS);
        }
      }
    };
    void run();
    return () => {
      stop.abort();
      clearTimeout(gone);
    };
  }

  /** ¿Mira alguien? null si no se ha podido preguntar. */
  private async ask(url: string, init: RequestInit = {}): Promise<boolean | null> {
    try {
      const response = await this.fetch(url, init);
      if (!response.ok) return null;
      return ((await response.json()) as { watching: boolean }).watching;
    } catch {
      return null;
    }
  }

  private async fetch(url: string, init: RequestInit): Promise<Response> {
    const go = () =>
      fetch(url, {
        ...init,
        headers: { ...init.headers, Authorization: `Bearer ${this.auth.accessToken() ?? ''}` },
      });
    const response = await go();
    return response.status === 401 && (await this.auth.refresh()) ? go() : response;
  }
}
