import { isNativeApp } from '../core/native/platform';
import { Component, inject, input, OnInit, signal } from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../api/api';
import { listAuthProviders } from '../api/fn/o-auth-controller/list-auth-providers';

/**
 * «Continuar con Google» (ADR-046). Es un enlace normal al backend, que redirige a
 * Google; solo aparece si el proveedor está configurado.
 */
@Component({
  selector: 'hc-google-button',
  imports: [TranslocoDirective],
  template: `
    @if (enabled()) {
      <div class="oauth" *transloco="let t">
        <div class="divider">
          <span>{{ t('auth.oauth.or') }}</span>
        </div>
        <a class="google" [href]="href()" (click)="openNative($event)">
          <svg width="18" height="18" viewBox="0 0 48 48" aria-hidden="true">
            <path
              fill="#EA4335"
              d="M24 9.5c3.5 0 6.6 1.2 9.1 3.6l6.8-6.8C35.8 2.4 30.3 0 24 0 14.6 0 6.6 5.4 2.6 13.3l7.9 6.1C12.4 13.7 17.7 9.5 24 9.5z"
            />
            <path
              fill="#4285F4"
              d="M46.5 24.5c0-1.6-.1-3.1-.4-4.5H24v9h12.7c-.6 3-2.3 5.5-4.8 7.2l7.7 6c4.5-4.2 6.9-10.3 6.9-17.7z"
            />
            <path
              fill="#FBBC05"
              d="M10.5 28.6c-.5-1.4-.8-3-.8-4.6s.3-3.2.8-4.6l-7.9-6.1C.9 16.6 0 20.2 0 24s.9 7.4 2.6 10.7l7.9-6.1z"
            />
            <path
              fill="#34A853"
              d="M24 48c6.5 0 11.9-2.1 15.9-5.8l-7.7-6c-2.2 1.5-5 2.3-8.2 2.3-6.3 0-11.6-4.2-13.5-10l-7.9 6.1C6.6 42.6 14.6 48 24 48z"
            />
          </svg>
          {{ t('auth.oauth.google') }}
        </a>
        <p class="terms">{{ t('auth.oauth.terms') }}</p>
      </div>
    }
  `,
  styles: `
    .oauth {
      margin-top: 16px;
    }
    .divider {
      display: flex;
      align-items: center;
      gap: 12px;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
      margin-bottom: 12px;
      &::before,
      &::after {
        content: '';
        flex: 1;
        border-top: 1px solid var(--mat-sys-outline-variant);
      }
    }
    .google {
      display: flex;
      align-items: center;
      justify-content: center;
      gap: 10px;
      min-height: 40px;
      border: 1px solid var(--mat-sys-outline);
      border-radius: var(--hc-control-radius);
      color: var(--mat-sys-on-surface);
      text-decoration: none;
      font: var(--mat-sys-label-large);
    }
    .google:hover {
      background: var(--mat-sys-surface-container);
    }
    .terms {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
      text-align: center;
    }
  `,
})
export class GoogleButton implements OnInit {
  private readonly api = inject(Api);
  /** Ruta de la web a la que volver tras entrar. */
  readonly returnUrl = input<string | undefined>();
  protected readonly enabled = signal(false);

  ngOnInit(): void {
    this.api
      .invoke(listAuthProviders)
      .then((p) => this.enabled.set(p.includes('GOOGLE')))
      .catch(() => this.enabled.set(false));
  }

  /**
   * En la app móvil Google no permite el login dentro del WebView: se abre en el navegador del
   * sistema y vuelve a la app con un código de un solo uso (/auth/app-callback, ADR-058).
   */
  protected openNative(event: Event): void {
    if (!isNativeApp()) return;
    event.preventDefault();
    const url = window.location.origin + this.href() + '&client=app';
    void import('@capacitor/browser').then(({ Browser }) => Browser.open({ url }));
  }

  protected href(): string {
    const url = this.returnUrl();
    const safe = url && url.startsWith('/') && !url.startsWith('//') ? url : '/';
    return '/api/v1/auth/oauth/google/start?returnUrl=' + encodeURIComponent(safe);
  }
}
