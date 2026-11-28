import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';

/** Requiere sesión; si no, al login conservando la ruta pedida. */
export const authGuard: CanActivateFn = (_route, state) => {
  const auth = inject(AuthService);
  return (
    auth.isAuthenticated() ||
    inject(Router).createUrlTree(['/login'], { queryParams: { returnUrl: state.url } })
  );
};

/** Pantallas de visitante (login, registro): con sesión se va al inicio. */
export const guestGuard: CanActivateFn = () =>
  !inject(AuthService).isAuthenticated() || inject(Router).createUrlTree(['/']);

/** Requiere un permiso RBAC (p.ej. admin.access). */
export const permissionGuard =
  (permission: string): CanActivateFn =>
  (route, state) => {
    const auth = inject(AuthService);
    const router = inject(Router);
    if (!auth.isAuthenticated()) {
      return router.createUrlTree(['/login'], { queryParams: { returnUrl: state.url } });
    }
    return auth.hasPermission(permission) || router.createUrlTree(['/forbidden']);
  };

/** Requiere un entitlement (ADR-006). Sin él se muestra la pantalla de mejora. */
export const entitlementGuard =
  (feature: string): CanActivateFn =>
  (route, state) => {
    const auth = inject(AuthService);
    const router = inject(Router);
    if (!auth.isAuthenticated()) {
      return router.createUrlTree(['/login'], { queryParams: { returnUrl: state.url } });
    }
    return (
      auth.hasFeature(feature) || router.createUrlTree(['/upgrade'], { queryParams: { feature } })
    );
  };
