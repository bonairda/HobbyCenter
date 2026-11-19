import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { updateMySettings } from '../../api/functions';
import { SettingsView } from '../../api/models/settings-view';
import { AuthService } from '../../core/auth/auth.service';
import { LanguageService } from '../../core/i18n/language.service';
import { Lang } from '../../core/i18n/transloco-loader';
import { ThemeService } from '../../core/theme/theme.service';
import { problemKey } from '../../core/errors/problem';

@Component({
  selector: 'hc-appearance-settings',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <form class="form-grid" [formGroup]="form" (ngSubmit)="save()" *transloco="let t">
      <label class="label">{{ t('settings.appearance.theme') }}</label>
      <mat-button-toggle-group formControlName="theme" [attr.aria-label]="t('settings.appearance.theme')">
        @for (mode of themes; track mode) {
          <mat-button-toggle [value]="mode">{{ t('shell.theme.' + mode) }}</mat-button-toggle>
        }
      </mat-button-toggle-group>

      <mat-form-field class="spaced">
        <mat-label>{{ t('shell.language') }}</mat-label>
        <mat-select formControlName="language">
          @for (lang of language.available; track lang) {
            <mat-option [value]="lang">{{ t('lang.' + lang) }}</mat-option>
          }
        </mat-select>
      </mat-form-field>

      <mat-form-field>
        <mat-label>{{ t('settings.appearance.timezone') }}</mat-label>
        <mat-select formControlName="timezone">
          @for (tz of timezones; track tz) {
            <mat-option [value]="tz">{{ tz }}</mat-option>
          }
        </mat-select>
      </mat-form-field>

      <div>
        <button mat-flat-button type="submit" [disabled]="saving() || form.pristine">{{ t('common.save') }}</button>
      </div>
    </form>
  `,
  styles: `
    .label {
      font: var(--mat-sys-label-large);
      margin-bottom: 8px;
    }
    .spaced {
      margin-top: 24px;
    }
  `,
})
export class AppearanceSettings {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly theme = inject(ThemeService);
  protected readonly language = inject(LanguageService);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);

  protected readonly themes: SettingsView['theme'][] = ['SYSTEM', 'LIGHT', 'DARK'];
  protected readonly timezones = timezoneList(this.auth.me()!.settings.timezone);
  private readonly settings = this.auth.me()!.settings;
  protected readonly form = inject(FormBuilder).nonNullable.group({
    theme: [this.settings.theme],
    language: [this.settings.language],
    timezone: [this.settings.timezone],
  });
  protected readonly saving = signal(false);

  async save(): Promise<void> {
    this.saving.set(true);
    try {
      const me = this.auth.me()!;
      const settings = await this.api.invoke(updateMySettings, {
        body: { ...me.settings, ...this.form.getRawValue() },
      });
      this.auth.me.set({ ...me, settings });
      this.theme.set(settings.theme);
      this.language.set(settings.language as Lang);
      this.form.markAsPristine();
      this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2500 });
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    } finally {
      this.saving.set(false);
    }
  }
}

function timezoneList(current: string): string[] {
  const intl = Intl as unknown as { supportedValuesOf?: (key: string) => string[] };
  const zones = intl.supportedValuesOf?.('timeZone') ?? ['Europe/Madrid', 'Europe/London', 'UTC'];
  return zones.includes(current) ? zones : [current, ...zones];
}
