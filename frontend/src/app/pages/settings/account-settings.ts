import { Component, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { changePassword } from '../../api/functions';
import { AuthService } from '../../core/auth/auth.service';
import { LanguageService } from '../../core/i18n/language.service';
import { problemCode } from '../../core/errors/problem';
import { PASSWORD_MIN } from '../auth/register';

@Component({
  selector: 'hc-account-settings',
  imports: [DatePipe, ReactiveFormsModule, MatButtonModule, MatFormFieldModule, MatInputModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @let me = auth.me()!;
      <dl class="facts">
        <dt>{{ t('auth.fields.email') }}</dt>
        <dd>{{ me.email }}</dd>
        <dt>{{ t('auth.fields.username') }}</dt>
        <dd>&#64;{{ me.username }}</dd>
        <dt>{{ t('settings.account.plan') }}</dt>
        <dd>{{ me.entitlements.plan }}</dd>
        <dt>{{ t('settings.account.memberSince') }}</dt>
        <dd>{{ me.createdAt | date: 'longDate' : undefined : language.current() }}</dd>
      </dl>

      <h2>{{ t('settings.account.changePassword') }}</h2>
      @if (error(); as code) {
        <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
      }
      <form class="form-grid" [formGroup]="form" (ngSubmit)="save()">
        <mat-form-field>
          <mat-label>{{ t('settings.account.currentPassword') }}</mat-label>
          <input matInput type="password" formControlName="currentPassword" autocomplete="current-password" />
        </mat-form-field>
        <mat-form-field>
          <mat-label>{{ t('auth.reset.newPassword') }}</mat-label>
          <input matInput type="password" formControlName="newPassword" autocomplete="new-password" />
          <mat-hint>{{ t('validation.passwordMin', { min: passwordMin }) }}</mat-hint>
        </mat-form-field>
        <p class="hint">{{ t('settings.account.passwordHint') }}</p>
        <div>
          <button mat-flat-button type="submit" [disabled]="saving() || form.invalid">
            {{ t('settings.account.changePassword') }}
          </button>
        </div>
      </form>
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
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
  `,
})
export class AccountSettings {
  private readonly api = inject(Api);
  protected readonly auth = inject(AuthService);
  protected readonly language = inject(LanguageService);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);

  protected readonly passwordMin = PASSWORD_MIN;
  protected readonly form = inject(FormBuilder).nonNullable.group({
    currentPassword: ['', Validators.required],
    newPassword: ['', [Validators.required, Validators.minLength(PASSWORD_MIN), Validators.maxLength(128)]],
  });
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);

  async save(): Promise<void> {
    this.saving.set(true);
    this.error.set(null);
    try {
      const token = await this.api.invoke(changePassword, { body: this.form.getRawValue() });
      this.auth.setSession(token);
      this.form.reset();
      this.snack.open(this.i18n.translate('settings.account.passwordChanged'), undefined, { duration: 3000 });
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.saving.set(false);
    }
  }
}
