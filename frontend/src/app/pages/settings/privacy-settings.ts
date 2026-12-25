import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { Component, inject } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { updateMySettings } from '../../api/fn/me-controller/update-my-settings';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { autoSave } from '../../shared/auto-save';

@Component({
  selector: 'hc-privacy-settings',
  imports: [
    ReactiveFormsModule,
    MatFormFieldModule,
    MatSelectModule,
    MatSlideToggleModule,
    TranslocoDirective,
  ],
  template: `
    <form class="form-grid" [formGroup]="form" *transloco="let t">
      @for (key of keys; track key) {
        <mat-slide-toggle [formControlName]="key">{{
          t('settings.privacy.' + key)
        }}</mat-slide-toggle>
      }
      <mat-form-field class="messages">
        <mat-label>{{ t('settings.privacy.messages') }}</mat-label>
        <mat-select formControlName="messages">
          @for (option of messageOptions; track option) {
            <mat-option [value]="option">{{
              t('settings.privacy.messagesOptions.' + option)
            }}</mat-option>
          }
        </mat-select>
        <mat-hint>{{ t('settings.privacy.messagesHint') }}</mat-hint>
      </mat-form-field>
    </form>
  `,
  styles: `
    .lead {
      color: var(--mat-sys-on-surface-variant);
    }
    mat-slide-toggle {
      margin: 8px 0;
    }
    .messages {
      margin-top: 16px;
      max-width: 420px;
    }
  `,
})
export class PrivacySettings {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);

  protected readonly keys = [
    'showCollection',
    'showWishlist',
    'showLists',
    'showActivity',
  ] as const;
  /** Quién puede escribirte (ADR-094). */
  protected readonly messageOptions = ['EVERYONE', 'FOLLOWING', 'FRIENDS', 'NOBODY'] as const;
  protected readonly form = inject(FormBuilder).nonNullable.group({
    ...this.auth.me()!.settings.privacy,
    messages: this.auth.me()!.settings.privacy.messages ?? 'EVERYONE',
  });

  constructor() {
    this.form.valueChanges.pipe(takeUntilDestroyed()).subscribe(autoSave(() => this.save()));
  }

  private async save(): Promise<void> {
    try {
      const me = this.auth.me()!;
      const settings = await this.api.invoke(updateMySettings, {
        body: { ...me.settings, privacy: this.form.getRawValue() },
      });
      this.auth.me.set({ ...me, settings });
      this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2500 });
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    }
  }
}
