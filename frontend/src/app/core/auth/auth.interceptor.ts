import { HttpErrorResponse, HttpEvent, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, from, Observable, switchMap, throwError } from 'rxjs';
import { AuthService } from './auth.service';

const AUTH_PREFIX = '/api/v1/auth/';

/**
 * Añade el Bearer a las llamadas a la API y, ante un 401, renueva el access token
 * una vez con /auth/refresh y reintenta la petición.
 */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(AuthService);
  const isApi = req.url.startsWith('/api/');
  const isAuthEndpoint = req.url.startsWith(AUTH_PREFIX);
  const token = auth.accessToken();

  const withToken = (value: string | null) =>
    value
      ? req.clone({
          setHeaders: {
            Authorization: `Bearer ${value}`,
            // El servidor contesta sin los permisos del equipo (ADR-292)
            ...(auth.viewAsUser() ? { 'X-View-As': 'user' } : {}),
          },
        })
      : req;

  // Al abrir con lo guardado, la sesión se está renovando: se espera en vez de recibir un 401
  const renewing = isApi && !isAuthEndpoint && !token ? auth.renewing() : null;
  const sent: Observable<HttpEvent<unknown>> = renewing
    ? from(renewing).pipe(switchMap(() => next(withToken(auth.accessToken()))))
    : next(isApi && !isAuthEndpoint ? withToken(token) : req);

  return sent.pipe(
    catchError((error: unknown) => {
      const expired =
        error instanceof HttpErrorResponse &&
        error.status === 401 &&
        isApi &&
        !isAuthEndpoint &&
        // Sin token pero con sesión: se abrió sin conexión con la copia guardada
        (token || auth.isAuthenticated());
      if (!expired) {
        // Panel o tienda sin la verificación en dos pasos (ADR-093)
        if (error instanceof HttpErrorResponse && error.status === 403 && isApi) {
          const body = error.error as { type?: string; enrolled?: boolean } | null;
          if (body?.type?.endsWith('/mfa-required')) void auth.mfaRequired(body.enrolled === true);
        }
        return throwError(() => error);
      }
      return from(auth.refresh()).pipe(
        switchMap((ok) => {
          if (!ok) {
            // Si solo no se llega al servidor, la sesión sigue
            if (!auth.isAuthenticated()) void auth.sessionExpired();
            return throwError(() => error);
          }
          return next(withToken(auth.accessToken()));
        }),
      );
    }),
  );
};
