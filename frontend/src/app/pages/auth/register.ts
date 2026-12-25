import { Component, inject, signal, input } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  AbstractControl,
  FormBuilder,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { GoogleButton } from '../../shared/google-button';
import { register } from '../../api/fn/auth-controller/register';
import { resendVerification } from '../../api/fn/auth-controller/resend-verification';
import { LanguageService } from '../../core/i18n/language.service';
import { keepReturn } from '../../core/auth/return-url';
import { problemCode } from '../../core/errors/problem';

export const PASSWORD_MIN = 10;
export const USERNAME_PATTERN = /^[A-Za-z0-9_.]{3,30}$/;

/** La contraseña repetida, igual que la primera. */
function sameAsPassword(confirm: AbstractControl): ValidationErrors | null {
  const password = confirm.parent?.get('password')?.value;
  return !confirm.value || confirm.value === password ? null : { mismatch: true };
}

@Component({
  selector: 'hc-register',
  imports: [
    GoogleButton,
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    TranslocoDirective,
  ],
  template: `
    <section class="auth-card" *transloco="let t">
      @if (registeredEmail(); as email) {
        <h1>{{ t('auth.register.doneTitle') }}</h1>
        <div class="notice success" role="status">{{ t('auth.register.doneText', { email }) }}</div>
        <div class="actions">
          <button mat-stroked-button type="button" (click)="resend(email)" [disabled]="resent()">
            {{ resent() ? t('auth.verify.resent') : t('auth.verify.resend') }}
          </button>
          <a mat-button routerLink="/login" [queryParams]="keepReturn(returnUrl())">{{
            t('auth.register.toLogin')
          }}</a>
        </div>
      } @else {
        <h1>{{ t('auth.register.title') }}</h1>
        @if (error(); as code) {
          <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
        }
        <form [formGroup]="form" (ngSubmit)="submit()">
          <mat-form-field>
            <mat-label>{{ t('auth.fields.email') }}</mat-label>
            <input matInput type="email" formControlName="email" autocomplete="email" required />
            @if (form.controls.email.invalid) {
              <mat-error>{{ t('validation.email') }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('auth.fields.username') }}</mat-label>
            <input matInput formControlName="username" autocomplete="username" required />
            <mat-hint>{{ t('auth.fields.usernameHint') }}</mat-hint>
            @if (form.controls.username.invalid) {
              <mat-error>{{ t('auth.fields.usernameHint') }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('auth.fields.password') }}</mat-label>
            <input
              matInput
              [type]="showPassword() ? 'text' : 'password'"
              formControlName="password"
              autocomplete="new-password"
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
            <mat-hint>{{ t('validation.passwordMin', { min: passwordMin }) }}</mat-hint>
            @if (form.controls.password.invalid) {
              <mat-error>{{ t('validation.passwordMin', { min: passwordMin }) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('auth.fields.confirmPassword') }}</mat-label>
            <input
              matInput
              [type]="showPassword() ? 'text' : 'password'"
              formControlName="confirm"
              autocomplete="new-password"
              required
            />
            @if (form.controls.confirm.invalid) {
              <mat-error>{{
                t(
                  form.controls.confirm.hasError('mismatch')
                    ? 'validation.passwordMismatch'
                    : 'validation.passwordRepeat'
                )
              }}</mat-error>
            }
          </mat-form-field>
          <mat-checkbox formControlName="acceptTerms">
            {{ t('auth.register.accept') }}
            <a routerLink="/legal/terms" target="_blank">{{ t('legal.terms.title') }}</a> ·
            <a routerLink="/legal/privacy" target="_blank">{{ t('legal.privacy.title') }}</a>
          </mat-checkbox>
          @if (form.controls.acceptTerms.touched && form.controls.acceptTerms.invalid) {
            <div class="notice error">{{ t('validation.acceptTerms') }}</div>
          }
          @if (loading()) {
            <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
          }
          <div class="actions">
            <button mat-flat-button type="submit" [disabled]="loading()">
              {{ t('auth.register.submit') }}
            </button>
          </div>
        </form>
        <hc-google-button [returnUrl]="returnUrl()" />
        <div class="links">
          <a routerLink="/login" [queryParams]="keepReturn(returnUrl())">{{
            t('auth.register.haveAccount')
          }}</a>
        </div>
      }
    </section>
  `,
})
export class Register {
  private readonly api = inject(Api);
  private readonly language = inject(LanguageService);

  /** A dónde iba quien abrió un enlace sin haber entrado (ADR-315). */
  readonly returnUrl = input<string>();
  protected readonly keepReturn = keepReturn;
  protected readonly passwordMin = PASSWORD_MIN;
  protected readonly form = inject(FormBuilder).nonNullable.group({
    email: ['', [Validators.required, Validators.email]],
    username: ['', [Validators.required, Validators.pattern(USERNAME_PATTERN)]],
    password: [
      '',
      [Validators.required, Validators.minLength(PASSWORD_MIN), Validators.maxLength(128)],
    ],
    confirm: ['', [Validators.required, sameAsPassword]],
    acceptTerms: [false, Validators.requiredTrue],
  });
  protected readonly showPassword = signal(false);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly registeredEmail = signal<string | null>(null);
  protected readonly resent = signal(false);

  constructor() {
    // Si se corrige la primera después, la repetida se vuelve a mirar
    this.form.controls.password.valueChanges
      .pipe(takeUntilDestroyed())
      .subscribe(() => this.form.controls.confirm.updateValueAndValidity());
  }

  async submit(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.loading.set(true);
    this.error.set(null);
    try {
      const { email, username, password, acceptTerms } = this.form.getRawValue();
      const res = await this.api.invoke(register, {
        body: {
          email,
          username,
          password,
          acceptTerms,
          language: this.language.current(),
          ...keepReturn(this.returnUrl()),
        },
      });
      this.registeredEmail.set(res.email);
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.loading.set(false);
    }
  }

  async resend(email: string): Promise<void> {
    await this.api
      .invoke(resendVerification, { body: { email, ...keepReturn(this.returnUrl()) } })
      .catch(() => undefined);
    this.resent.set(true);
  }
}
