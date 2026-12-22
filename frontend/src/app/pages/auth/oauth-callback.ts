import { Component, inject, input, OnInit } from '@angular/core';
import { Router } from '@angular/router';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';
import { AuthService } from '../../core/auth/auth.service';

/**
 * Vuelta del login con Google (/auth/callback): el backend ya dejó la cookie de refresh;
 * aquí se recupera la sesión y se va a la página de origen.
 */
@Component({
  selector: 'hc-oauth-callback',
  imports: [MatProgressBarModule, TranslocoDirective],
  template: `
    <section class="auth-card" *transloco="let t">
      <p>{{ t('auth.oauth.signingIn') }}</p>
      <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
    </section>
  `,
})
export class OAuthCallback implements OnInit {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  readonly returnUrl = input<string>();

  async ngOnInit(): Promise<void> {
    await this.auth.init(true);
    if (!this.auth.isAuthenticated()) {
      await this.router.navigate(['/login'], { queryParams: { oauthError: 'oauth-failed' } });
      return;
    }
    const url = this.returnUrl();
    await this.router.navigateByUrl(
      url && url.startsWith('/') && !url.startsWith('//') ? url : '/',
    );
  }
}
