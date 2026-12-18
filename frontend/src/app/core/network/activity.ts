import { HttpInterceptorFn } from '@angular/common/http';
import { computed, Injectable, inject, signal } from '@angular/core';
import { finalize } from 'rxjs';

/** Lo que tarda menos que esto no se enseña: un parpadeo molesta más que ayuda. */
const SHOW_AFTER_MS = 250;

/**
 * Guardados en curso (ADR-168): mientras se envía algo (crear, cambiar, borrar) se ve una barra
 * fina arriba, para que pulsar un botón siempre tenga respuesta aunque el servidor tarde. Las
 * lecturas no cuentan: hay muchas en segundo plano.
 */
@Injectable({ providedIn: 'root' })
export class Activity {
  private readonly pending = signal(0);
  private readonly late = signal(false);
  private timer: ReturnType<typeof setTimeout> | undefined;
  readonly busy = computed(() => this.pending() > 0 && this.late());

  start(): void {
    this.pending.update((n) => n + 1);
    if (this.pending() === 1) {
      clearTimeout(this.timer);
      this.timer = setTimeout(() => this.late.set(true), SHOW_AFTER_MS);
    }
  }

  end(): void {
    this.pending.update((n) => Math.max(0, n - 1));
    if (this.pending() === 0) {
      clearTimeout(this.timer);
      this.late.set(false);
    }
  }
}

const SAVING = new Set(['POST', 'PUT', 'PATCH', 'DELETE']);

export const activityInterceptor: HttpInterceptorFn = (req, next) => {
  if (!SAVING.has(req.method)) return next(req);
  const activity = inject(Activity);
  activity.start();
  return next(req).pipe(finalize(() => activity.end()));
};
