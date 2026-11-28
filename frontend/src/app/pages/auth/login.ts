import { Component, inject, input, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { GoogleButton } from '../../shared/google-button';
import { resendVerification } from '../../api/fn/auth-controller/resend-verification';
import { AuthService } from '../../core/auth/auth.service';
import { problemCode } from '../../core/errors/problem';

@Component({
  selector: 'hc-login',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatIconModule,
    MatProgressBarModule,
    TranslocoDirective,
    GoogleButton,
  ],
  template: `
    <section class="auth-card" *transloco="let t">
      <h1>{{ t('auth.login.title') }}</h1>
      <p class="lead">{{ t('auth.login.subtitle') }}</p>

      @if (expired()) {
        <div class="notice info">{{ t('auth.login.expired') }}</div>
      }
      @if (oauthError(); as code) {
        <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
      }
      @if (error(); as code) {
        <div class="notice error" role="alert">
          <span>
            {{ t('errors.' + code) }}
            @if (code === 'email-not-verified') {
              <br />
              <button mat-button type="button" (click)="resend()" [disabled]="resent()">
                {{ resent() ? t('auth.verify.resent') : t('auth.verify.resend') }}
              </button>
            }
          </span>
        </div>
      }

      <form [formGroup]="form" (ngSubmit)="submit()">
        <mat-form-field>
          <mat-label>{{ t('auth.fields.identifier') }}</mat-label>
          <input matInput formControlName="identifier" autocomplete="username" required />
        </mat-form-field>
        <mat-form-field>
          <mat-label>{{ t('auth.fields.password') }}</mat-label>
          <input
            matInput
            formControlName="password"
            [type]="showPassword() ? 'text' : 'password'"
            autocomplete="current-password"
            required
          />
          <button
            mat-icon-button
            matSuffix
            type="button"
            (click)="showPassword.set(!showPassword())"
            [attr.aria-label]="t('auth.fields.togglePassword')"
          >
            <mat-icon>{{ showPassword() ? 'visibility_off' : 'visibility' }}</mat-icon>
          </button>
        </mat-form-field>
        @if (loading()) {
          <mat-progress-bar mode="indeterminate" />
        }
        <div class="actions">
          <button mat-flat-button type="submit" [disabled]="loading()">
            {{ t('auth.login.submit') }}
          </button>
        </div>
      </form>

      <hc-google-button [returnUrl]="returnUrl()" />

      <div class="links">
        <a routerLink="/forgot-password">{{ t('auth.login.forgot') }}</a>
        <a routerLink="/register">{{ t('auth.login.noAccount') }}</a>
      </div>
    </section>
  `,
})
export class Login {
  private readonly auth = inject(AuthService);
  private readonly api = inject(Api);
  private readonly router = inject(Router);

  /** Query params (withComponentInputBinding). */
  readonly returnUrl = input<string>();
  readonly expired = input<string>();
  /** Código de error al volver de Google (p.ej. oauth-cancelled). */
  readonly oauthError = input<string>();

  protected readonly form = inject(FormBuilder).nonNullable.group({
    identifier: ['', Validators.required],
    password: ['', Validators.required],
  });
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly showPassword = signal(false);
  protected readonly resent = signal(false);

  async submit(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.loading.set(true);
    this.error.set(null);
    try {
      const { identifier, password } = this.form.getRawValue();
      await this.auth.login(identifier, password);
      await this.router.navigateByUrl(this.safeReturnUrl());
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.loading.set(false);
    }
  }

  async resend(): Promise<void> {
    const identifier = this.form.controls.identifier.value;
    if (identifier.includes('@')) {
      await this.api
        .invoke(resendVerification, { body: { email: identifier } })
        .catch(() => undefined);
    }
    this.resent.set(true);
  }

  /** Solo rutas internas (evita redirecciones abiertas). */
  private safeReturnUrl(): string {
    const url = this.returnUrl();
    return url && url.startsWith('/') && !url.startsWith('//') ? url : '/';
  }
}
