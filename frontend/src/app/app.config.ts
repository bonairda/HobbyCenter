import { delay, from, race, timer } from 'rxjs';
import { MAT_TABS_CONFIG } from '@angular/material/tabs';
import { AppearanceService } from './core/theme/appearance.service';
import { isNativeApp } from './core/native/platform';
import {
  ApplicationConfig,
  ApplicationRef,
  inject,
  Injector,
  isDevMode,
  provideAppInitializer,
  provideBrowserGlobalErrorListeners,
} from '@angular/core';
import { provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import {
  provideRouter,
  withComponentInputBinding,
  withNavigationErrorHandler,
  withViewTransitions,
} from '@angular/router';
import { openWithNewVersion } from './core/updates/stale-page';
import { MAT_FORM_FIELD_DEFAULT_OPTIONS } from '@angular/material/form-field';
import { provideServiceWorker } from '@angular/service-worker';
import { provideTransloco, provideTranslocoTranspiler } from '@jsverse/transloco';
import { PluralTranspiler } from './core/i18n/plural-transpiler';
import { activityInterceptor } from './core/network/activity';
import { NetworkQuality, qualityInterceptor } from './core/network/network-quality';
import { fromServerInterceptor } from './core/network/saved-copies';
import { shareReadsInterceptor } from './core/network/share-reads';
import { routes } from './app.routes';
import { AVAILABLE_LANGS, DEFAULT_LANG, TranslocoHttpLoader } from './core/i18n/transloco-loader';
import { LanguageService } from './core/i18n/language.service';
import { ThemeService } from './core/theme/theme.service';
import { provideApiConfiguration } from './api/api-configuration';
import { connectionInterceptor } from './core/network/connection.service';
import { outboxInterceptor } from './core/network/outbox';
import { authInterceptor } from './core/auth/auth.interceptor';
import { acceptLanguageInterceptor } from './core/i18n/accept-language.interceptor';
import { AuthService } from './core/auth/auth.service';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    // Transiciones suaves entre páginas (View Transitions del navegador)
    // Las pestañas se desplazan con el dedo, sin flechas (styles.scss, ADR-193)
    { provide: MAT_TABS_CONFIG, useValue: { disablePagination: true } },
    provideRouter(
      routes,
      withComponentInputBinding(),
      withNavigationErrorHandler((e) => openWithNewVersion(e)),
      withViewTransitions({ skipInitialTransition: true }),
    ),
    // Campos con contorno redondeado (encajan con los botones), sin hueco fijo para el texto de ayuda
    {
      provide: MAT_FORM_FIELD_DEFAULT_OPTIONS,
      useValue: { appearance: 'outline', subscriptSizing: 'dynamic' },
    },
    provideHttpClient(
      withFetch(),
      withInterceptors([
        acceptLanguageInterceptor,
        shareReadsInterceptor,
        fromServerInterceptor,
        // Antes que la sesión: si al renovarla tampoco se llega, el cambio se guarda igual (ADR-251)
        outboxInterceptor,
        authInterceptor,
        connectionInterceptor,
        activityInterceptor,
        qualityInterceptor,
      ]),
    ),
    provideApiConfiguration(''),
    provideTransloco({
      config: {
        availableLangs: [...AVAILABLE_LANGS],
        defaultLang: DEFAULT_LANG,
        fallbackLang: DEFAULT_LANG,
        reRenderOnLangChange: true,
        prodMode: !isDevMode(),
      },
      loader: TranslocoHttpLoader,
    }),
    // Plurales «{count, plural, one {…} other {…}}» (ADR-109)
    provideTranslocoTranspiler(PluralTranspiler),
    // App móvil: enlaces, botón atrás y avisos push (en el navegador no hace nada)
    // (los plugins nativos solo se cargan dentro de la app, no en la web)
    provideAppInitializer(() => {
      if (!isNativeApp()) return;
      const injector = inject(Injector);
      void import('./core/native/native-app').then((m) => injector.get(m.NativeApp).start());
    }),
    provideAppInitializer(() => {
      inject(ThemeService).init();
      inject(AppearanceService).init();
      inject(LanguageService).init();
      // Recupera la sesión (cookie de refresh) antes de resolver las rutas protegidas.
      const session = inject(AuthService).init();
      // Lo cambiado sin conexión (ADR-251) se carga aparte y envía lo que quedase. Después de la
      // sesión: si no, el menú se da por cargado estando vacío y se pierde la sección elegida
      const injector = inject(Injector);
      void session
        .then(() => import('./core/network/outbox.service'))
        .then((m) => injector.get(m.Outbox))
        .catch(() => undefined);
      return session;
    }),
    provideServiceWorker('ngsw-worker.js', {
      enabled: !isDevMode(),
      // Guarda la web entera en el dispositivo: con mala red, cuando ya se ve la pantalla (ADR-282)
      registrationStrategy: () => {
        const slow = inject(NetworkQuality).slow();
        return race(from(inject(ApplicationRef).whenStable()), timer(30_000)).pipe(
          delay(slow ? 120_000 : 3_000),
        );
      },
    }),
  ],
};
