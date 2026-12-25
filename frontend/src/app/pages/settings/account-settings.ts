import { Component, inject, input, OnInit, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { changePassword } from '../../api/fn/me-controller/change-password';
import { isNativeApp } from '../../core/native/platform';
import { createGoogleLinkToken } from '../../api/fn/o-auth-controller/create-google-link-token';
import { listAuthProviders } from '../../api/fn/o-auth-controller/list-auth-providers';
import { listMyLinkedAccounts } from '../../api/fn/o-auth-controller/list-my-linked-accounts';
import { unlinkMyAccount } from '../../api/fn/o-auth-controller/unlink-my-account';
import { LinkedAccountView } from '../../api/models/linked-account-view';
import { AuthService } from '../../core/auth/auth.service';
import { LanguageService } from '../../core/i18n/language.service';
import { problemCode } from '../../core/errors/problem';
import { PASSWORD_MIN } from '../auth/register';

@Component({
  selector: 'hc-account-settings',
  imports: [
    DatePipe,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @let me = auth.me()!;
      <dl class="facts">
        <dt>{{ t('auth.fields.email') }}</dt>
        <dd>{{ me.email }}</dd>
        <dt>{{ t('auth.fields.username') }}</dt>
        <dd>&#64;{{ me.username }}</dd>
        <dt>{{ t('settings.account.plan') }}</dt>
        <dd>{{ planName(me.entitlements.plan) }}</dd>
        <dt>{{ t('settings.account.memberSince') }}</dt>
        <dd>{{ me.createdAt | date: 'longDate' : undefined : language.current() }}</dd>
      </dl>

      <h2>
        {{ t(me.hasPassword ? 'settings.account.changePassword' : 'settings.account.setPassword') }}
      </h2>
      @if (!me.hasPassword) {
        <p class="hint">{{ t('settings.account.noPassword') }}</p>
      }
      @if (error(); as code) {
        <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
      }
      <form class="form-grid" [formGroup]="form" (ngSubmit)="save()">
        @if (me.hasPassword) {
          <mat-form-field>
            <mat-label>{{ t('settings.account.currentPassword') }}</mat-label>
            <input
              matInput
              type="password"
              formControlName="currentPassword"
              autocomplete="current-password"
            />
          </mat-form-field>
        }
        <mat-form-field>
          <mat-label>{{ t('auth.reset.newPassword') }}</mat-label>
          <input
            matInput
            type="password"
            formControlName="newPassword"
            autocomplete="new-password"
          />
          <mat-hint>{{ t('validation.passwordMin', { min: passwordMin }) }}</mat-hint>
        </mat-form-field>
        @if (form.dirty) {
          <p class="hint">{{ t('settings.account.passwordHint') }}</p>
          <div class="save-bar">
            <button mat-flat-button type="submit" [disabled]="saving() || !valid()">
              {{
                t(
                  me.hasPassword
                    ? 'settings.account.changePassword'
                    : 'settings.account.setPassword'
                )
              }}
            </button>
          </div>
        }
      </form>

      @if (googleEnabled()) {
        <h2>{{ t('settings.account.linked') }}</h2>
        @if (linkedNotice(); as notice) {
          <div class="notice" [class.error]="notice !== 'linked'" role="status">
            {{ notice === 'linked' ? t('settings.account.linkedOk') : t('errors.' + notice) }}
          </div>
        }
        <div class="linked">
          <span class="provider">Google</span>
          @if (google(); as g) {
            <span class="muted">{{ g.email }}</span>
            <button mat-stroked-button (click)="unlink()">
              {{ t('settings.account.unlink') }}
            </button>
          } @else {
            <span class="muted">{{ t('settings.account.notLinked') }}</span>
            <button mat-stroked-button (click)="link()">{{ t('settings.account.link') }}</button>
          }
        </div>
      }
    </ng-container>
  `,
  styles: `
    .facts {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 8px 24px;
      margin: 0 0 32px;
      dt {
        color: var(--mat-sys-on-surface-variant);
      }
      dd {
        margin: 0;
      }
    }
    h2 {
      font: var(--mat-sys-title-medium);
    }
    .linked {
      display: flex;
      align-items: center;
      gap: 12px;
      flex-wrap: wrap;
    }
    .provider {
      font-weight: 600;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
      flex: 1;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
  `,
})
export class AccountSettings implements OnInit {
  private readonly api = inject(Api);
  protected readonly auth = inject(AuthService);
  protected readonly language = inject(LanguageService);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);

  /** El nombre del plan, no su código; uno creado por el equipo sale tal cual. */
  protected planName(code = ''): string {
    const key = 'subscription.plan.' + code;
    const name = this.i18n.translate(key);
    return name === key ? code : name;
  }

  protected readonly passwordMin = PASSWORD_MIN;
  protected readonly form = inject(FormBuilder).nonNullable.group({
    currentPassword: [''],
    newPassword: [
      '',
      [Validators.required, Validators.minLength(PASSWORD_MIN), Validators.maxLength(128)],
    ],
  });
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly googleEnabled = signal(false);
  protected readonly google = signal<LinkedAccountView | null>(null);
  /** «linked» al volver de vincular, o el código de error de OAuth. */
  protected readonly linkedNotice = signal<string | null>(null);

  /** Query params de la vuelta desde Google. */
  readonly linked = input<string>();
  readonly oauthError = input<string>();

  ngOnInit(): void {
    this.linkedNotice.set(this.linked() ? 'linked' : (this.oauthError() ?? null));
    this.api.invoke(listAuthProviders).then((p) => this.googleEnabled.set(p.includes('GOOGLE')));
    this.loadLinked();
  }

  private loadLinked(): void {
    this.api
      .invoke(listMyLinkedAccounts)
      .then((list) => this.google.set(list.find((a) => a.provider === 'GOOGLE') ?? null));
  }

  protected valid(): boolean {
    const v = this.form.getRawValue();
    return (
      this.form.controls.newPassword.valid && (!this.auth.me()?.hasPassword || !!v.currentPassword)
    );
  }

  /** Pide un token de vinculación y navega a Google. */
  protected async link(): Promise<void> {
    try {
      const { token } = await this.api.invoke(createGoogleLinkToken);
      const url = '/api/v1/auth/oauth/google/start?link=' + encodeURIComponent(token);
      if (isNativeApp()) {
        // Google no admite entrar dentro de la app: se hace en el navegador y vuelve (ADR-129)
        const { Browser } = await import('@capacitor/browser');
        await Browser.open({ url: window.location.origin + url + '&client=app' });
      } else {
        window.location.href = url;
      }
    } catch (e) {
      this.linkedNotice.set(problemCode(e));
    }
  }

  protected async unlink(): Promise<void> {
    try {
      await this.api.invoke(unlinkMyAccount, { provider: 'google' });
      this.google.set(null);
      this.linkedNotice.set(null);
    } catch (e) {
      this.linkedNotice.set(problemCode(e));
    }
  }

  async save(): Promise<void> {
    this.saving.set(true);
    this.error.set(null);
    try {
      const { currentPassword, newPassword } = this.form.getRawValue();
      const token = await this.api.invoke(changePassword, {
        body: { currentPassword: currentPassword || undefined, newPassword },
      });
      this.auth.setSession(token);
      const me = this.auth.me();
      if (me && !me.hasPassword) this.auth.me.set({ ...me, hasPassword: true });
      this.form.reset();
      this.snack.open(this.i18n.translate('settings.account.passwordChanged'), undefined, {
        duration: 3000,
      });
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.saving.set(false);
    }
  }
}
