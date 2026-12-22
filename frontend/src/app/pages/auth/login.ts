import { Component, effect, inject, input, signal, untracked } from '@angular/core';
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
      @if (mfaToken()) {
        <h1>{{ t('auth.login.mfaTitle') }}</h1>
        <p class="lead">
          {{ useRecovery() ? t('auth.login.mfaRecoveryLead') : t('auth.login.mfaLead') }}
        </p>
        @if (error(); as code) {
          <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
        }
        <form [formGroup]="mfaForm" (ngSubmit)="submitCode()">
          <mat-form-field>
            <mat-label>{{
              useRecovery() ? t('auth.login.mfaRecoveryCode') : t('auth.login.mfaCode')
            }}</mat-label>
            <input
              matInput
              formControlName="code"
              [attr.inputmode]="useRecovery() ? 'text' : 'numeric'"
              autocomplete="one-time-code"
              [attr.maxlength]="useRecovery() ? 11 : 6"
              required
              cdkFocusInitial
            />
          </mat-form-field>
          @if (loading()) {
            <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
          }
          <div class="actions">
            <button mat-flat-button type="submit" [disabled]="loading()">
              {{ t('auth.login.mfaSubmit') }}
            </button>
          </div>
        </form>
        <div class="links">
          <button mat-button type="button" (click)="cancelMfa()">
            {{ t('auth.login.mfaBack') }}
          </button>
          <button mat-button type="button" (click)="toggleRecovery()">
            {{ useRecovery() ? t('auth.login.mfaUseApp') : t('auth.login.mfaUseRecovery') }}
          </button>
        </div>
      } @else {
        <h1>{{ t('auth.login.title') }}</h1>
        <p class="lead">{{ t('auth.login.about') }}</p>
        <ul class="points">
          <li><mat-icon>inventory_2</mat-icon>{{ t('auth.login.points.collect') }}</li>
          <li><mat-icon>trending_up</mat-icon>{{ t('auth.login.points.follow') }}</li>
          <li><mat-icon>groups</mat-icon>{{ t('auth.login.points.share') }}</li>
        </ul>

        @if (reauth()) {
          <div class="notice info">{{ t('auth.login.mfaReauth') }}</div>
        }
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
            <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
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
      }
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
  /** Volviendo de Google con la verificación en dos pasos pendiente (token del reto). */
  readonly mfa = input<string>();
  /** Una sección pidió volver a entrar con el código. */
  readonly reauth = input<string>();

  protected readonly form = inject(FormBuilder).nonNullable.group({
    identifier: ['', Validators.required],
    password: ['', Validators.required],
  });
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly showPassword = signal(false);
  protected readonly resent = signal(false);
  protected readonly mfaToken = signal<string | null>(null);
  protected readonly useRecovery = signal(false);
  protected readonly mfaForm = inject(FormBuilder).nonNullable.group({
    code: ['', Validators.required],
  });

  constructor() {
    effect(() => {
      const token = this.mfa();
      if (token) untracked(() => this.mfaToken.set(token));
    });
  }

  async submitCode(): Promise<void> {
    const token = this.mfaToken();
    if (!token || this.mfaForm.invalid) {
      this.mfaForm.markAllAsTouched();
      return;
    }
    this.loading.set(true);
    this.error.set(null);
    try {
      await this.auth.completeMfa(token, this.mfaForm.getRawValue().code.trim());
      await this.router.navigateByUrl(this.safeReturnUrl());
    } catch (e) {
      const code = problemCode(e);
      this.error.set(code);
      this.mfaForm.reset();
      // Reto caducado o agotado: hay que volver a empezar
      if (code === 'mfa-challenge-expired') this.cancelMfa(code);
    } finally {
      this.loading.set(false);
    }
  }

  toggleRecovery(): void {
    this.useRecovery.update((v) => !v);
    this.mfaForm.reset();
    this.error.set(null);
  }

  cancelMfa(error: string | null = null): void {
    this.mfaToken.set(null);
    this.useRecovery.set(false);
    this.mfaForm.reset();
    this.error.set(error);
  }

  async submit(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.loading.set(true);
    this.error.set(null);
    try {
      const { identifier, password } = this.form.getRawValue();
      const step = await this.auth.login(identifier, password);
      if (step) {
        this.mfaToken.set(step.mfaToken);
        return;
      }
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
