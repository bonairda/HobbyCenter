import { inject, Injectable, Injector, signal } from '@angular/core';
import { HttpContextToken, HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { catchError, from, map } from 'rxjs';

/** Cuántos cambios faltan por enviar: lo pone {@link Outbox}, que se carga aparte. */
@Injectable({ providedIn: 'root' })
export class OutboxStatus {
  readonly waiting = signal(0);
  /** Sube al enviar lo que faltaba: lo que se esté viendo se vuelve a pedir. */
  readonly sent = signal(0);
}

/** Lo que envía la propia cola no vuelve a entrar en ella. */
export const FROM_OUTBOX = new HttpContextToken<boolean>(() => false);

const ITEM = /^\/api\/v1\/me\/items\/[0-9a-f-]{36}$/;
const PROGRESS = /^\/api\/v1\/me\/items\/[0-9a-f-]{36}\/progress$/;
const LIST_ITEM = /^\/api\/v1\/me\/lists\/[0-9a-f-]{36}\/items\/[0-9a-f-]{36}$/;

/** Solo lo que da igual repetir: el estado de un item, por dónde va y meterlo o sacarlo de una lista. */
export function canWait(method: string, url: string): boolean {
  return (
    (ITEM.test(url) && ['PUT', 'PATCH', 'DELETE'].includes(method)) ||
    (PROGRESS.test(url) && method !== 'GET') ||
    (LIST_ITEM.test(url) && method !== 'GET')
  );
}

/** El cambio no se ha enviado, pero está guardado en el dispositivo: no hay que deshacerlo. */
export function isSavedForLater(error: unknown): boolean {
  return (
    error instanceof HttpErrorResponse &&
    (error.error as { type?: string } | null)?.type === '/problems/saved-for-later'
  );
}

/** Guarda para luego un cambio de la colección que no llega al servidor. */
export const outboxInterceptor: HttpInterceptorFn = (req, next) => {
  if (req.context.get(FROM_OUTBOX) || !canWait(req.method, req.url)) return next(req);
  const injector = inject(Injector);
  return next(req).pipe(
    catchError((e: unknown) => {
      if (!(e instanceof HttpErrorResponse && [0, 502, 503, 504].includes(e.status))) throw e;
      // La cola se carga aparte: el arranque de la web no la necesita (se pide ya al entrar)
      return from(
        import('./outbox.service').then(
          (m) => injector.get(m.Outbox).add(req),
          () => false,
        ),
      ).pipe(
        map((saved) => {
          throw saved
            ? new HttpErrorResponse({
                status: 503,
                url: req.url,
                error: { type: '/problems/saved-for-later' },
              })
            : e;
        }),
      );
    }),
  );
};
