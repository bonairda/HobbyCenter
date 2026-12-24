import { computed, effect, inject, Injectable, signal, untracked } from '@angular/core';
import { HttpClient, HttpContext, HttpErrorResponse, HttpRequest } from '@angular/common/http';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { MyItems } from '../collection/my-items.service';
import { ConnectionService } from './connection.service';
import { FROM_OUTBOX, OutboxStatus } from './outbox';
import { adoptUnsent } from './unsent';

const KEY = 'hc.outbox';
const MAX = 500;
const RETRY = 30_000;
export interface Pending {
  user: string;
  method: string;
  url: string;
  body: unknown;
}

/** Añade un cambio: el último sobre lo mismo manda, y dos cambios sueltos del mismo item van juntos. */
export function enqueue(queue: Pending[], next: Pending): Pending[] {
  const same = (p: Pending) => p.user === next.user && p.url === next.url;
  if (next.method === 'PATCH') {
    const last = queue.filter(same).at(-1);
    if (last?.method !== 'PATCH') return [...queue, next];
    const merged = { ...next, body: { ...(last.body as object), ...(next.body as object) } };
    return [...queue.filter((p) => p !== last), merged];
  }
  const unit = (p: Pending) => (p.body as { unit?: string } | null)?.unit;
  return [...queue.filter((p) => !same(p) || unit(p) !== unit(next)), next];
}

/**
 * Cambios de la colección hechos sin conexión (ADR-251): se guardan en el dispositivo y se envían solos, en
 * orden, cuando el servidor vuelve a contestar. Cada persona tiene los suyos.
 */
@Injectable({ providedIn: 'root' })
export class Outbox {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private readonly connection = inject(ConnectionService);
  private readonly mine = inject(MyItems);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly queue = signal<Pending[]>(read());
  private readonly own = computed(() => this.queue().filter((p) => p.user === this.auth.me()?.id));
  /** Cambios míos que faltan por enviar. */
  readonly waiting = computed(() => this.own().length);
  private readonly status = inject(OutboxStatus);
  private sending = false;
  private timer: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    const status = this.status;
    // Lo que no llegó a salir antes de cerrar la web (ADR-284)
    void adoptUnsent((left) => {
      const next = left.reduce(enqueue, this.queue());
      if (!write(next)) return false;
      this.queue.set(next);
      return true;
    });
    effect(() => status.waiting.set(this.waiting()));
    effect(() => {
      if (!this.connection.offline() && this.waiting()) untracked(() => void this.flush());
    });
  }

  /** @returns false si no se puede guardar (sin sesión, demasiados o sin sitio en el dispositivo) */
  add(req: HttpRequest<unknown>): boolean {
    const user = this.auth.me()?.id;
    if (!user || this.auth.impersonating() || this.waiting() >= MAX) return false;
    const next = enqueue(this.queue(), {
      user,
      method: req.method,
      url: req.url,
      body: req.body,
    });
    if (!write(next)) return false;
    this.queue.set(next);
    return true;
  }

  async flush(): Promise<void> {
    if (this.sending || !this.waiting()) return;
    this.sending = true;
    clearTimeout(this.timer);
    let saved = 0;
    let failed = 0;
    try {
      for (let next = this.own()[0]; next; next = this.own()[0]) {
        try {
          await firstValueFrom(
            this.http.request(next.method, next.url, {
              body: next.body,
              context: new HttpContext().set(FROM_OUTBOX, true),
            }),
            { defaultValue: null },
          );
          saved++;
        } catch (e) {
          // Sin servidor o sin sesión, a esperar; si no lo acepta, repetirlo no lo arregla
          const status = e instanceof HttpErrorResponse ? e.status : 0;
          if (status < 400 || status >= 500 || status === 401 || status === 429) break;
          failed++;
        }
        const sent = next;
        this.queue.update((q) => q.filter((p) => p !== sent));
        write(this.queue());
      }
    } finally {
      this.sending = false;
    }
    if (this.waiting()) this.timer = setTimeout(() => void this.flush(), RETRY);
    if (saved || failed) {
      void this.mine.reload();
      this.status.sent.update((n) => n + 1);
      // Recién abierta la web, los textos pueden no haber llegado
      const text = await firstValueFrom(
        this.i18n.selectTranslate<string>(failed ? 'outbox.partial' : 'outbox.sent', {
          count: saved,
          failed,
        }),
      );
      this.snack.open(text, undefined, { duration: 5000 });
    }
  }
}

function read(): Pending[] {
  try {
    const value = JSON.parse(localStorage.getItem(KEY) ?? '[]') as unknown;
    return Array.isArray(value) ? (value as Pending[]) : [];
  } catch {
    return [];
  }
}

function write(queue: Pending[]): boolean {
  try {
    if (queue.length) localStorage.setItem(KEY, JSON.stringify(queue));
    else localStorage.removeItem(KEY);
    return true;
  } catch {
    return false;
  }
}
