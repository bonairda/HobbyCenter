import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { updateMyPreferences } from '../../api/fn/me-controller/update-my-preferences';
import { updateMySettings } from '../../api/fn/me-controller/update-my-settings';
import { AppearanceView } from '../../api/models/appearance-view';
import {
  ACCENT_SWATCH,
  ACCENTS,
  AppearanceService,
  CORNERS,
  DENSITIES,
} from '../../core/theme/appearance.service';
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
      <mat-button-toggle-group
        formControlName="theme"
        [attr.aria-label]="t('settings.appearance.theme')"
      >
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
        <button mat-flat-button type="submit" [disabled]="saving() || form.pristine">
          {{ t('common.save') }}
        </button>
      </div>

      <h2 class="section">{{ t('settings.appearance.personal') }}</h2>
      <p class="muted">{{ t('settings.appearance.personalLead') }}</p>
      <label class="label">{{ t('settings.appearance.accent') }}</label>
      <div class="swatches" role="radiogroup" [attr.aria-label]="t('settings.appearance.accent')">
        @for (a of accents; track a) {
          <button
            type="button"
            class="swatch"
            role="radio"
            [attr.aria-checked]="look().accent === a"
            [class.selected]="look().accent === a"
            [style.background]="swatch[a]"
            [attr.aria-label]="t('settings.appearance.accents.' + a)"
            [title]="t('settings.appearance.accents.' + a)"
            (click)="setLook({ accent: a })"
          ></button>
        }
      </div>
      <label class="label">{{ t('settings.appearance.corners') }}</label>
      <mat-button-toggle-group
        [value]="look().corners"
        (change)="setLook({ corners: $event.value })"
        [attr.aria-label]="t('settings.appearance.corners')"
      >
        @for (c of corners; track c) {
          <mat-button-toggle [value]="c">{{
            t('settings.appearance.cornerStyles.' + c)
          }}</mat-button-toggle>
        }
      </mat-button-toggle-group>
      <label class="label spaced">{{ t('settings.appearance.density') }}</label>
      <mat-button-toggle-group
        [value]="look().density"
        (change)="setLook({ density: $event.value })"
        [attr.aria-label]="t('settings.appearance.density')"
      >
        @for (d of densities; track d) {
          <mat-button-toggle [value]="d">{{
            t('settings.appearance.densities.' + d)
          }}</mat-button-toggle>
        }
      </mat-button-toggle-group>
    </form>
  `,
  styles: `
    .section {
      font: var(--mat-sys-title-medium);
      margin: 32px 0 4px;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
      margin: 0 0 16px;
    }
    .swatches {
      display: flex;
      flex-wrap: wrap;
      gap: 10px;
      margin-bottom: 20px;
    }
    .swatch {
      width: 36px;
      height: 36px;
      border-radius: 50%;
      border: 3px solid transparent;
      cursor: pointer;
      box-shadow: 0 0 0 1px var(--mat-sys-outline-variant);
      &.selected {
        border-color: var(--mat-sys-surface);
        box-shadow: 0 0 0 3px var(--mat-sys-on-surface);
      }
    }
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
  private readonly appearance = inject(AppearanceService);
  protected readonly accents = ACCENTS;
  protected readonly corners = CORNERS;
  protected readonly densities = DENSITIES;
  protected readonly swatch = ACCENT_SWATCH;
  /** Apariencia personal: se aplica y se guarda al elegirla. */
  protected readonly look = signal<AppearanceView>(this.settings.appearance);

  protected async setLook(change: Partial<AppearanceView>): Promise<void> {
    const next = { ...this.look(), ...change };
    this.look.set(next);
    this.appearance.apply(next);
    try {
      const settings = await this.api.invoke(updateMyPreferences, { body: { appearance: next } });
      const me = this.auth.me();
      if (me) this.auth.me.set({ ...me, settings });
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    }
  }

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
