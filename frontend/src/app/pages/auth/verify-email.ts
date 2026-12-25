import { Component, OnInit, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { verifyEmail } from '../../api/fn/auth-controller/verify-email';
import { keepReturn } from '../../core/auth/return-url';
import { problemCode } from '../../core/errors/problem';

@Component({
  selector: 'hc-verify-email',
  imports: [RouterLink, MatButtonModule, MatProgressSpinnerModule, TranslocoDirective],
  template: `
    <section class="auth-card" *transloco="let t">
      <h1>{{ t('auth.verify.title') }}</h1>
      @switch (state()) {
        @case ('loading') {
          <mat-spinner diameter="32" />
        }
        @case ('ok') {
          <div class="notice success" role="status">{{ t('auth.verify.ok') }}</div>
          <a mat-flat-button routerLink="/login" [queryParams]="keepReturn(returnUrl())">{{
            t('auth.login.submit')
          }}</a>
        }
        @default {
          <div class="notice error" role="alert">{{ t('errors.' + state()) }}</div>
          <a mat-stroked-button routerLink="/login" [queryParams]="keepReturn(returnUrl())">{{
            t('auth.register.toLogin')
          }}</a>
        }
      }
    </section>
  `,
})
export class VerifyEmail implements OnInit {
  private readonly api = inject(Api);
  readonly token = input<string>();
  /** A dónde iba quien abrió un enlace sin haber entrado (ADR-315). */
  readonly returnUrl = input<string>();
  protected readonly keepReturn = keepReturn;
  protected readonly state = signal<string>('loading');

  async ngOnInit(): Promise<void> {
    const token = this.token();
    if (!token) {
      this.state.set('invalid-token');
      return;
    }
    try {
      await this.api.invoke(verifyEmail, { body: { token } });
      this.state.set('ok');
    } catch (e) {
      this.state.set(problemCode(e));
    }
  }
}
