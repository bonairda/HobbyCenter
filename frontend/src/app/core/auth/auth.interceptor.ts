import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, from, switchMap, throwError } from 'rxjs';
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
    value ? req.clone({ setHeaders: { Authorization: `Bearer ${value}` } }) : req;

  const outgoing = isApi && !isAuthEndpoint ? withToken(token) : req;

  return next(outgoing).pipe(
    catchError((error: unknown) => {
      const expired =
        error instanceof HttpErrorResponse &&
        error.status === 401 &&
        isApi &&
        !isAuthEndpoint &&
        token;
      if (!expired) {
        return throwError(() => error);
      }
      return from(auth.refresh()).pipe(
        switchMap((ok) => {
          if (!ok) {
            void auth.sessionExpired();
            return throwError(() => error);
          }
          return next(withToken(auth.accessToken()));
        }),
      );
    }),
  );
};
