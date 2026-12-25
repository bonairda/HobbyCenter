import { inject } from '@angular/core';
import { CanActivateChildFn, CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';
import { safeReturnUrl } from './return-url';

/** Requiere sesión; si no, al login conservando la ruta pedida. */
export const authGuard: CanActivateFn = (_route, state) => {
  const auth = inject(AuthService);
  return (
    auth.isAuthenticated() ||
    inject(Router).createUrlTree(['/login'], { queryParams: { returnUrl: state.url } })
  );
};

/**
 * HobbyCenter solo se ve con cuenta (ADR-130): se aplica a todas las rutas, y solo se salvan las
 * marcadas con `data: OPEN` (entrar, registrarse, enlaces de los correos y textos legales).
 */
export const memberGuard: CanActivateChildFn = (route, state) =>
  route.data['open'] === true ||
  inject(AuthService).isAuthenticated() ||
  inject(Router).createUrlTree(['/login'], {
    queryParams: state.url === '/' ? {} : { returnUrl: state.url },
  });

/** Ruta que se ve sin sesión. */
export const OPEN = { open: true };

/** Pantallas de visitante (login, registro): con sesión se va a donde se iba, o al inicio. */
export const guestGuard: CanActivateFn = (route) =>
  !inject(AuthService).isAuthenticated() ||
  inject(Router).parseUrl(safeReturnUrl(route.queryParams['returnUrl']));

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
