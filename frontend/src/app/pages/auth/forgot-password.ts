import { Component, inject, signal, input } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { forgotPassword } from '../../api/fn/auth-controller/forgot-password';
import { keepReturn } from '../../core/auth/return-url';
import { problemCode } from '../../core/errors/problem';

@Component({
  selector: 'hc-forgot-password',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <section class="auth-card" *transloco="let t">
      <h1>{{ t('auth.forgot.title') }}</h1>
      @if (sent()) {
        <div class="notice success" role="status">{{ t('auth.forgot.sent') }}</div>
        <a mat-stroked-button routerLink="/login" [queryParams]="keepReturn(returnUrl())">{{
          t('auth.register.toLogin')
        }}</a>
      } @else {
        <p class="lead">{{ t('auth.forgot.subtitle') }}</p>
        @if (error(); as code) {
          <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
        }
        <form [formGroup]="form" (ngSubmit)="submit()">
          <mat-form-field>
            <mat-label>{{ t('auth.fields.email') }}</mat-label>
            <input matInput type="email" formControlName="email" autocomplete="email" required />
          </mat-form-field>
          <div class="actions">
            <button mat-flat-button type="submit" [disabled]="loading()">
              {{ t('auth.forgot.submit') }}
            </button>
          </div>
        </form>
        <div class="links">
          <a routerLink="/login" [queryParams]="keepReturn(returnUrl())">{{
            t('auth.register.toLogin')
          }}</a>
        </div>
      }
    </section>
  `,
})
export class ForgotPassword {
  private readonly api = inject(Api);
  /** A dónde iba quien abrió un enlace sin haber entrado (ADR-315). */
  readonly returnUrl = input<string>();
  protected readonly keepReturn = keepReturn;
  protected readonly form = inject(FormBuilder).nonNullable.group({
    email: ['', [Validators.required, Validators.email]],
  });
  protected readonly loading = signal(false);
  protected readonly sent = signal(false);
  protected readonly error = signal<string | null>(null);

  async submit(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.loading.set(true);
    try {
      await this.api.invoke(forgotPassword, {
        body: { ...this.form.getRawValue(), ...keepReturn(this.returnUrl()) },
      });
      this.sent.set(true);
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.loading.set(false);
    }
  }
}
