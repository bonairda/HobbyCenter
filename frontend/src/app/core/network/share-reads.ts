import { HttpEvent, HttpInterceptorFn } from '@angular/common/http';
import { Observable, shareReplay, tap } from 'rxjs';

const KEEP_MS = 5 * 60_000;
/** Cómo es un hobby: lo piden la pantalla y sus tarjetas, es igual para todos y casi nunca cambia. */
const SHARED =
  /^\/api\/v1\/hobbies\/[^/]+(\/content-types\/[^/]+\/schema|\/tracking-states|\/categories)?(\?|$)|^\/api\/v1\/integrations\?/;
/** Lo que puede cambiarlo: la administración, y entrar con otra cuenta. */
const CHANGES = /^\/api\/v1\/(admin|auth)\//;

const asked = new Map<string, { at: number; answer: Observable<HttpEvent<unknown>> }>();

/** La misma lectura pedida varias veces se hace una sola (ADR-282) y sirve unos minutos (ADR-310). */
export const shareReadsInterceptor: HttpInterceptorFn = (req, next) => {
  if (req.method !== 'GET') {
    if (CHANGES.test(req.urlWithParams)) asked.clear();
    return next(req);
  }
  if (!SHARED.test(req.urlWithParams)) return next(req);
  const key = req.urlWithParams + ' ' + (req.headers.get('Accept-Language') ?? '');
  const before = asked.get(key);
  if (before && Date.now() - before.at < KEEP_MS) return before.answer;
  const answer = next(req).pipe(
    tap({ error: () => asked.delete(key) }),
    shareReplay({ bufferSize: 2, refCount: false }),
  );
  asked.set(key, { at: Date.now(), answer });
  return answer;
};
