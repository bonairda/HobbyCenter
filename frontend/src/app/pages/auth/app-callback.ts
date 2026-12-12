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
 * Vuelta a la app del login con Google (/auth/app-callback?code=, ADR-058): el login se hizo
 * en el navegador del sistema; la app canjea el código de un solo uso por su sesión. Si este
 * enlace se abre en un navegador (la app no está instalada o Android no verificó el dominio),
 * se explica que hay que volver a la app. Con {@code ?error=} (el login falló) se muestra el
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
      } @else {
        <p>{{ t('auth.oauth.signingIn') }}</p>
        <mat-progress-bar mode="indeterminate" />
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

  async ngOnInit(): Promise<void> {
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
    if (!this.native) return;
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
