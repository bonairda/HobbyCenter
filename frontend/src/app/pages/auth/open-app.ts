import { Component, inject, input, OnInit } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { Router } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { safeReturnUrl } from '../../core/auth/return-url';
import { isNativeApp } from '../../core/native/platform';
import { appIntent } from './app-callback';

/**
 * Lo que abre un QR (/open?to=, ADR-360). Si Android tiene verificado el dominio, este enlace ya abre la
 * app y se sigue a su sitio; si no, se ofrece abrirla. En otro dispositivo se sigue en la web.
 */
@Component({
  selector: 'hc-open-app',
  imports: [MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    @if (app) {
      <section class="auth-card" *transloco="let t">
        <a mat-flat-button [href]="app">
          <mat-icon>smartphone</mat-icon>{{ t('auth.oauth.openApp') }}
        </a>
        <button mat-stroked-button (click)="go()">{{ t('auth.oauth.stayOnWeb') }}</button>
      </section>
    }
  `,
  styles: `
    section {
      display: grid;
      gap: 12px;
    }
  `,
})
export class OpenApp implements OnInit {
  private readonly router = inject(Router);
  readonly to = input<string>();
  protected app: string | null = null;

  ngOnInit(): void {
    if (!isNativeApp()) {
      const to = new URL(safeReturnUrl(this.to()), location.origin);
      this.app = appIntent(to, navigator.userAgent, to.href);
    }
    if (!this.app) this.go();
  }

  protected go(): void {
    void this.router.navigateByUrl(safeReturnUrl(this.to()), { replaceUrl: true });
  }
}
