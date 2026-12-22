import { Component, inject, input, OnInit, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { exchangeAppLoginCode } from '../../api/fn/o-auth-controller/exchange-app-login-code';
import { AuthService } from '../../core/auth/auth.service';
import { isNativeApp } from '../../core/native/platform';

/**
 * Esta misma dirección, para que la abra la app. Va con su paquete: ninguna otra app la recibe,
 * aunque el enlace lleve el código de un solo uso.
 */
export function appIntent(
  location: Pick<Location, 'host' | 'pathname' | 'search'>,
  userAgent: string,
): string | null {
  if (!/Android/i.test(userAgent)) return null;
  return `intent://${location.host}${location.pathname}${location.search}#Intent;scheme=https;package=app.hobbycenter;end`;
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
  imports: [MatButtonModule, MatProgressBarModule, RouterLink, TranslocoDirective],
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
        <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
      }
    </section>
  `,
})
export class AppCallback implements OnInit {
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

  async ngOnInit(): Promise<void> {
    if (!this.native) {
      // En el navegador no se hace nada con el código: lo canjea la app
      if (this.appLink) window.location.href = this.appLink;
      return;
    }
    if (this.linked() || this.linkError()) {
      await this.router.navigate(['/settings/account'], {
        queryParams: this.linkError()
          ? { oauthError: this.linkError() }
          : { linked: this.linked() },
        replaceUrl: true,
      });
      return;
    }
    if (this.steamCode() || this.steamError()) {
      await this.router.navigate(['/steam'], {
        queryParams: this.steamError()
          ? { steamError: this.steamError() }
          : { steamCode: this.steamCode() },
        replaceUrl: true,
      });
      return;
    }
    const code = this.code();
    const failure = this.error$();
    const mfa = this.mfa();
    if (mfa) {
      // Verificación en dos pasos (ADR-093): el código se escribe en la pantalla de login de la app
      await this.router.navigate(['/login'], {
        queryParams: { mfa, returnUrl: this.returnUrl() ?? '/' },
        replaceUrl: true,
      });
      return;
    }
    if (failure) {
      await this.router.navigate(['/login'], {
        queryParams: { oauthError: failure },
        replaceUrl: true,
      });
      return;
    }
    if (!code) {
      this.error.set(true);
      return;
    }
    try {
      const result = await this.api.invoke(exchangeAppLoginCode, { body: { code } });
      await this.auth.init(true);
      const url = result.returnUrl;
      await this.router.navigateByUrl(
        url && url.startsWith('/') && !url.startsWith('//') ? url : '/',
      );
    } catch {
      this.error.set(true);
    }
  }
}
