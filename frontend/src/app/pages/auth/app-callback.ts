import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { takeAppReturn } from '../../api/fn/app-return-controller/take-app-return';
import { exchangeAppLoginCode } from '../../api/fn/o-auth-controller/exchange-app-login-code';
import { AuthService } from '../../core/auth/auth.service';
import { isNativeApp } from '../../core/native/platform';
import { Loading } from '../../shared/loading';

/** Lo que trae la vuelta. */
type Params = Partial<
  Record<
    'code' | 'mfa' | 'returnUrl' | 'error' | 'linked' | 'linkError' | 'steamCode' | 'steamError',
    string
  >
>;

/** Cuánto se espera a que el servidor termine: unos 12 segundos. */
const TRIES = 12;
const WAIT_MS = 1000;

/**
 * Esta misma dirección, para que la abra la app. Va con su paquete: ninguna otra app la recibe,
 * aunque el enlace lleve el código de un solo uso. Sin la app instalada se va a {@code fallback}.
 */
export function appIntent(
  location: Pick<Location, 'host' | 'pathname' | 'search'>,
  userAgent: string,
  fallback?: string,
): string | null {
  if (!/Android/i.test(userAgent)) return null;
  return `intent://${location.host}${location.pathname}${location.search}#Intent;scheme=https;package=app.hobbycenter;${
    fallback ? `S.browser_fallback_url=${encodeURIComponent(fallback)};` : ''
  }end`;
}

/**
 * Vuelta a la app del login con Google (/auth/app-callback?code=, ADR-058): el login se hizo
 * en el navegador del sistema; la app canjea el código de un solo uso por su sesión. Si este
 * enlace se abre en un navegador, un botón lo pasa a la app: Android solo lo hace solo si pudo verificar el
 * dominio, y un servidor en casa no se ve desde internet (ADR-129). Con {@code ?error=} (el login falló) se muestra el
 * error en la pantalla de login.
 */
@Component({
  selector: 'hc-app-callback',
  imports: [MatButtonModule, Loading, RouterLink, TranslocoDirective],
  template: `
    <section class="auth-card" *transloco="let t">
      @if (error()) {
        <p class="notice error">{{ t('auth.oauth.appFailed') }}</p>
        <a mat-flat-button routerLink="/login">{{ t('auth.login.title') }}</a>
      } @else if (!native) {
        <p>{{ t('auth.oauth.backToApp') }}</p>
        @if (appLink) {
          <a mat-flat-button [href]="appLink">{{ t('auth.oauth.openApp') }}</a>
        }
      } @else {
        <p>{{ t('auth.oauth.signingIn') }}</p>
        <hc-loading />
      }
    </section>
  `,
})
export class AppCallback {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  readonly code = input<string>();
  readonly mfa = input<string>();
  readonly returnUrl = input<string>();
  readonly error$ = input<string>(undefined, { alias: 'error' });
  protected readonly error = signal(false);
  protected readonly native = isNativeApp();
  protected readonly appLink = this.native ? null : appIntent(window.location, navigator.userAgent);
  /** Vuelta de vincular la cuenta: «google», o el código del error. */
  readonly linked = input<string>();
  readonly linkError = input<string>();
  /** Vuelta de Steam (ADR-133): lo termina su página, con la sesión de la app. */
  readonly steamCode = input<string>();
  readonly steamError = input<string>();

  /** Android abrió la app a mitad de camino: el intento por el que preguntar (ADR-229). */
  readonly state = input<string>();
  /** La última vuelta manda: pueden llegar dos a esta misma pantalla. */
  private turn = 0;

  constructor() {
    effect(() => {
      const params: Params = {
        code: this.code(),
        mfa: this.mfa(),
        returnUrl: this.returnUrl(),
        error: this.error$(),
        linked: this.linked(),
        linkError: this.linkError(),
        steamCode: this.steamCode(),
        steamError: this.steamError(),
      };
      const state = this.state();
      untracked(() => void this.start(params, state));
    });
  }

  private async start(params: Params, state?: string): Promise<void> {
    if (!this.native) {
      // En el navegador no se hace nada con el código: lo canjea la app
      if (this.appLink) window.location.href = this.appLink;
      return;
    }
    const turn = ++this.turn;
    this.error.set(false);
    const result = state ? await this.ask(state, turn) : params;
    if (turn !== this.turn) return;
    if (result) await this.finish(result);
    else this.error.set(true);
  }

  /** Cómo acabó; el servidor puede estar aún hablando con Google. */
  private async ask(state: string, turn: number): Promise<Params | null> {
    for (let i = 0; i < TRIES && turn === this.turn; i++) {
      if (i) await new Promise((r) => setTimeout(r, WAIT_MS));
      const path = await this.api
        .invoke(takeAppReturn, { body: { state } })
        .then((r) => r.path)
        .catch(() => null);
      if (path) return Object.fromEntries(new URL(path, window.location.origin).searchParams);
    }
    return null;
  }

  private async finish(p: Params): Promise<void> {
    if (p.linked || p.linkError) {
      await this.router.navigate(['/settings/account'], {
        queryParams: p.linkError ? { oauthError: p.linkError } : { linked: p.linked },
        replaceUrl: true,
      });
      return;
    }
    if (p.steamCode || p.steamError) {
      await this.router.navigate(['/h/gaming/steam'], {
        queryParams: p.steamError ? { steamError: p.steamError } : { steamCode: p.steamCode },
        replaceUrl: true,
      });
      return;
    }
    if (p.mfa) {
      // Verificación en dos pasos (ADR-093): el código se escribe en la pantalla de login de la app
      await this.router.navigate(['/login'], {
        queryParams: { mfa: p.mfa, returnUrl: p.returnUrl ?? '/' },
        replaceUrl: true,
      });
      return;
    }
    if (p.error) {
      await this.router.navigate(['/login'], {
        queryParams: { oauthError: p.error },
        replaceUrl: true,
      });
      return;
    }
    if (!p.code) {
      this.error.set(true);
      return;
    }
    let url: string | undefined;
    try {
      url = (await this.api.invoke(exchangeAppLoginCode, { body: { code: p.code } })).returnUrl;
      await this.auth.init(true);
    } catch {
      // Se mira abajo si hay sesión: el mismo código pudo llegar dos veces
    }
    // Sin sesión no se sigue: el inicio mandaría al login sin decir por qué
    if (!this.auth.isAuthenticated()) {
      this.error.set(true);
      return;
    }
    await this.router.navigateByUrl(
      url && url.startsWith('/') && !url.startsWith('//') ? url : '/',
    );
  }
}
