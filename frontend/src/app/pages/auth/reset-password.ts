import { Component, inject, input, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { resetPassword } from '../../api/fn/auth-controller/reset-password';
import { keepReturn } from '../../core/auth/return-url';
import { problemCode } from '../../core/errors/problem';
import { PASSWORD_MIN } from './register';

@Component({
  selector: 'hc-reset-password',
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
      <h1>{{ t('auth.reset.title') }}</h1>
      @if (done()) {
        <div class="notice success" role="status">{{ t('auth.reset.done') }}</div>
        <a mat-flat-button routerLink="/login" [queryParams]="keepReturn(returnUrl())">{{
          t('auth.login.submit')
        }}</a>
      } @else {
        @if (error(); as code) {
          <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
        }
        <form [formGroup]="form" (ngSubmit)="submit()">
          <mat-form-field>
            <mat-label>{{ t('auth.reset.newPassword') }}</mat-label>
            <input
              matInput
              type="password"
              formControlName="password"
              autocomplete="new-password"
              required
            />
            <mat-hint>{{ t('validation.passwordMin', { min: passwordMin }) }}</mat-hint>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('auth.reset.confirm') }}</mat-label>
            <input
              matInput
              type="password"
              formControlName="confirm"
              autocomplete="new-password"
              required
            />
          </mat-form-field>
          @if (mismatch()) {
            <div class="notice error">{{ t('validation.passwordMismatch') }}</div>
          }
          <div class="actions">
            <button mat-flat-button type="submit" [disabled]="loading()">
              {{ t('auth.reset.submit') }}
            </button>
          </div>
        </form>
      }
    </section>
  `,
})
export class ResetPassword {
  private readonly api = inject(Api);
  readonly token = input<string>();
  /** A dónde iba quien abrió un enlace sin haber entrado (ADR-315). */
  readonly returnUrl = input<string>();
  protected readonly keepReturn = keepReturn;
  protected readonly passwordMin = PASSWORD_MIN;
  protected readonly form = inject(FormBuilder).nonNullable.group({
    password: [
      '',
      [Validators.required, Validators.minLength(PASSWORD_MIN), Validators.maxLength(128)],
    ],
    confirm: ['', Validators.required],
  });
  protected readonly loading = signal(false);
  protected readonly done = signal(false);
  protected readonly mismatch = signal(false);
  protected readonly error = signal<string | null>(null);

  async submit(): Promise<void> {
    const { password, confirm } = this.form.getRawValue();
    this.mismatch.set(password !== confirm);
    if (this.form.invalid || this.mismatch()) {
      this.form.markAllAsTouched();
      return;
    }
    this.loading.set(true);
    this.error.set(null);
    try {
      await this.api.invoke(resetPassword, { body: { token: this.token() ?? '', password } });
      this.done.set(true);
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.loading.set(false);
    }
  }
}
