import { NetworkQuality, SAVER_MODES } from '../../core/network/network-quality';
import { Component, computed, effect, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';
import { Api } from '../../api/api';
import { updateMyPreferences } from '../../api/fn/me-controller/update-my-preferences';
import { updateMySettings } from '../../api/fn/me-controller/update-my-settings';
import { AppearanceView } from '../../api/models/appearance-view';
import { SettingsView } from '../../api/models/settings-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { Lang } from '../../core/i18n/transloco-loader';
import { NavigationService } from '../../core/navigation/navigation.service';
import {
  ACCENT_SWATCH,
  ACCENTS,
  AppearanceService,
  BACKGROUNDS,
  BUTTON_STYLES,
  CARD_FIELDS,
  COLOR_VISIONS,
  CONTRASTS,
  CORNERS,
  DEFAULT_APPEARANCE,
  DENSITIES,
  FONT_SIZES,
  FONTS,
  LIST_VIEWS,
  CARD_SIZES,
  SCREEN_WIDTHS,
  MOTIONS,
  normalize,
  THEMES,
} from '../../core/theme/appearance.service';
import { Places } from '../../core/navigation/places.service';
import { ShortcutsService } from '../../core/navigation/shortcuts.service';
import { ThemeService } from '../../core/theme/theme.service';
import { Dialogs } from '../../shared/dialogs';

/** Grupos de opciones que se eligen con un selector de botones (clave de la apariencia → valores). */
const CHOICES = {
  buttons: BUTTON_STYLES,
  fontSize: FONT_SIZES,
  font: FONTS,
  background: BACKGROUNDS,
  listView: LIST_VIEWS,
  cardSize: CARD_SIZES,
  width: SCREEN_WIDTHS,
  contrast: CONTRASTS,
  colorVision: COLOR_VISIONS,
  motion: MOTIONS,
  corners: CORNERS,
  density: DENSITIES,
} as const;
type ChoiceKey = keyof typeof CHOICES;

/**
 * Ajustes → Apariencia (Fase 18 y ADR-098): tema claro u oscuro, idioma y zona horaria; y «Tu
 * estilo», que se aplica al momento (la propia página es la vista previa) y se guarda solo en la
 * cuenta: tema de color, color principal, color de cada hobby, botones, letra, fondo, listas y
 * tarjetas, accesibilidad, esquinas y densidad. «Lo de siempre» lo deja todo como venía.
 */
@Component({
  selector: 'hc-appearance-settings',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <!-- Como el resto de la apariencia, se guarda solo al elegir (ADR-306) -->
      <form class="form-grid" [formGroup]="form">
        <label class="label">{{ t('settings.appearance.theme') }}</label>
        <mat-button-toggle-group
          class="theme-mode"
          formControlName="theme"
          (change)="setMode($event.value)"
          [attr.aria-label]="t('settings.appearance.theme')"
        >
          @for (mode of modes; track mode) {
            <mat-button-toggle [value]="mode">{{
              t('settings.appearance.modes.' + mode)
            }}</mat-button-toggle>
          }
        </mat-button-toggle-group>
        <mat-form-field class="spaced">
          <mat-label>{{ t('shell.language') }}</mat-label>
          <mat-select formControlName="language" (selectionChange)="save()">
            @for (lang of language.available; track lang) {
              <mat-option [value]="lang">{{ t('lang.' + lang) }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <mat-form-field>
          <mat-label>{{ t('settings.appearance.timezone') }}</mat-label>
          <mat-select formControlName="timezone" (selectionChange)="save()">
            @for (tz of timezones; track tz) {
              <mat-option [value]="tz">{{ tz }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <mat-form-field>
          <mat-label>{{ t('shortcuts.open') }}</mat-label>
          <mat-select [value]="opening()" (valueChange)="setOpening($event)">
            <mat-option value="HOME">{{ t('nav.home') }}</mat-option>
            <mat-option value="LAST">{{ t('shortcuts.last') }}</mat-option>
            @for (h of places.hobbies(); track h.key) {
              <mat-option [value]="h.key">{{ h.label }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
      </form>

      <header class="style-head">
        <div>
          <h2 class="section">{{ t('settings.appearance.personal') }}</h2>
        </div>
        <button mat-stroked-button type="button" (click)="reset()" [disabled]="isDefault()">
          <mat-icon>restart_alt</mat-icon>{{ t('settings.appearance.reset') }}
        </button>
      </header>

      <!-- Vista previa: usa los mismos estilos que el resto de la app -->
      <section class="preview" aria-hidden="true">
        <div class="pv-bar">
          <span class="pv-dot"></span>{{ t('settings.appearance.previewTitle') }}
        </div>
        <div class="pv-body">
          <div class="pv-card card-sample">
            <div class="pv-cover"><mat-icon>sports_esports</mat-icon></div>
            <strong>{{ t('settings.appearance.previewItem') }}</strong>
            <small class="card-type">{{ t('settings.appearance.previewType') }}</small>
            <small class="card-rating"><mat-icon class="filled">star</mat-icon> 4,4</small>
            <small class="card-price">24,90 €</small>
          </div>
          <div class="pv-text">
            <p>{{ t('settings.appearance.previewText') }}</p>
            <div class="pv-actions">
              <button mat-flat-button type="button" tabindex="-1">
                <mat-icon>add</mat-icon>{{ t('settings.appearance.previewAdd') }}
              </button>
              <button mat-stroked-button type="button" tabindex="-1">
                <mat-icon>favorite_border</mat-icon>{{ t('settings.appearance.previewWish') }}
              </button>
            </div>
          </div>
        </div>
      </section>

      <h3 class="label">{{ t('settings.appearance.colorTheme') }}</h3>
      <div class="themes" role="radiogroup" [attr.aria-label]="t('settings.appearance.colorTheme')">
        @for (th of colorThemes; track th) {
          <button
            type="button"
            role="radio"
            class="theme-card"
            [class]="'tc-' + th.toLowerCase()"
            [class.selected]="look().theme === th"
            [attr.aria-checked]="look().theme === th"
            (click)="setColorTheme(th)"
          >
            <span class="tc-swatch" aria-hidden="true"></span>
            <strong>{{ t('settings.appearance.themes.' + th) }}</strong>
            <small>{{ t('settings.appearance.themeHints.' + th) }}</small>
          </button>
        }
      </div>

      <h3 class="label">{{ t('settings.appearance.accent') }}</h3>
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

      @if (hobbies().length) {
        <details class="fold">
          <summary>
            <h3>{{ t('settings.appearance.hobbyColors') }}</h3>
          </summary>
          <ul class="hobby-colors">
            @for (h of hobbies(); track h.slug) {
              @let color = look().hobbyColors[h.slug] ?? h.color ?? '#888888';
              <li>
                <input
                  type="color"
                  [value]="color"
                  (change)="setHobbyColor(h.slug, $any($event.target).value)"
                  [attr.aria-label]="t('settings.appearance.hobbyColorOf', { hobby: h.name })"
                />
                <span>{{ h.name }}</span>
                @if (look().hobbyColors[h.slug]) {
                  <button mat-button type="button" (click)="setHobbyColor(h.slug, null)">
                    {{ t('settings.appearance.hobbyColorReset') }}
                  </button>
                }
              </li>
            }
          </ul>
        </details>
      }

      <details class="fold">
        <summary>
          <h3>{{ t('settings.saver.title') }}</h3>
        </summary>
        <p class="muted">{{ t('settings.saver.hint') }}</p>
        <div class="choice">
          <span class="choice-name">{{ t('settings.saver.label') }}</span>
          <mat-button-toggle-group
            [value]="quality.mode()"
            (change)="quality.setMode($event.value)"
            [attr.aria-label]="t('settings.saver.label')"
          >
            @for (m of saverModes; track m) {
              <mat-button-toggle [value]="m">{{ t('settings.saver.' + m) }}</mat-button-toggle>
            }
          </mat-button-toggle-group>
          @if (quality.mode() === 'AUTO') {
            <span class="muted" role="status">{{
              t(quality.saver() ? 'settings.saver.on' : 'settings.saver.off')
            }}</span>
          }
        </div>
      </details>

      <!-- Lo que se toca de tarde en tarde, plegado (ADR-307) -->
      @for (group of groups; track group.title) {
        <details class="fold">
          <summary>
            <h3>{{ t('settings.appearance.' + group.title) }}</h3>
          </summary>
          @for (key of group.keys; track key) {
            <div class="choice">
              <span class="choice-name">{{ t('settings.appearance.choices.' + key) }}</span>
              <mat-button-toggle-group
                [value]="look()[key]"
                (change)="setChoice(key, $event.value)"
                [attr.aria-label]="t('settings.appearance.choices.' + key)"
              >
                @for (v of choices[key]; track v) {
                  <mat-button-toggle [value]="v">{{
                    t('settings.appearance.values.' + key + '.' + v)
                  }}</mat-button-toggle>
                }
              </mat-button-toggle-group>
            </div>
          }
          @if (group.title === 'lists') {
            <div class="choice">
              <span class="choice-name">{{ t('settings.appearance.choices.cardFields') }}</span>
              <div class="checks">
                @for (f of cardFields; track f) {
                  <mat-checkbox
                    [checked]="look().cardFields.includes(f)"
                    (change)="toggleField(f, $event.checked)"
                    >{{ t('settings.appearance.values.cardFields.' + f) }}</mat-checkbox
                  >
                }
              </div>
            </div>
          }
        </details>
      }
    </ng-container>
  `,
  styles: `
    /* Solo lo que ocupan sus tres opciones, no todo el ancho del formulario */
    .theme-mode {
      justify-self: start;
      width: fit-content;
    }
    .section {
      font: var(--mat-sys-title-medium);
      margin: 32px 0 4px;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
      margin: 0 0 12px;
    }
    .style-head {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      align-items: flex-end;
      gap: 8px;
      margin-bottom: 12px;
      .muted {
        margin: 0;
      }
    }
    .label {
      font: var(--mat-sys-title-small);
      margin: 24px 0 8px;
    }
    .spaced {
      margin-top: 16px;
    }
    .fold {
      max-width: 640px;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      &[open] {
        padding-bottom: 16px;
      }
      summary {
        display: flex;
        align-items: center;
        justify-content: space-between;
        min-height: 52px;
        cursor: pointer;
        list-style: none;
        &::-webkit-details-marker {
          display: none;
        }
        &::after {
          content: '';
          width: 8px;
          height: 8px;
          margin-right: 8px;
          border: solid var(--mat-sys-primary);
          border-width: 0 2px 2px 0;
          transform: rotate(45deg);
          transition: transform 0.2s;
        }
      }
      &[open] summary::after {
        transform: rotate(-135deg);
      }
      h3 {
        font: var(--mat-sys-title-small);
        margin: 0;
      }
    }
    .swatches {
      margin-bottom: 16px;
    }
    .preview {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      overflow: hidden;
      background: var(--mat-sys-surface);
      max-width: 640px;
    }
    .pv-bar {
      display: flex;
      align-items: center;
      gap: 8px;
      padding: 10px 14px;
      font: var(--mat-sys-title-small);
      background: var(--hc-toolbar-bg, var(--mat-sys-surface-container));
    }
    .pv-dot {
      width: 12px;
      height: 12px;
      border-radius: 50%;
      background: var(--mat-sys-primary);
    }
    .pv-body {
      display: flex;
      gap: 16px;
      padding: 16px;
      flex-wrap: wrap;
    }
    .pv-card {
      width: 130px;
      display: flex;
      flex-direction: column;
      gap: 2px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      padding-bottom: 8px;
      overflow: hidden;
      small,
      strong {
        padding: 0 8px;
      }
      mat-icon.filled {
        font-size: 14px;
        width: 14px;
        height: 14px;
        color: #f5b301;
        vertical-align: -2px;
      }
    }
    .pv-cover {
      height: 70px;
      display: grid;
      place-items: center;
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
      margin-bottom: 4px;
    }
    .pv-text {
      flex: 1;
      min-width: 200px;
    }
    .pv-actions,
    .checks {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
    .themes {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
      gap: 10px;
      max-width: 820px;
    }
    .theme-card {
      text-align: left;
      display: flex;
      flex-direction: column;
      gap: 4px;
      padding: 10px;
      border-radius: var(--hc-radius);
      border: 2px solid var(--mat-sys-outline-variant);
      background: var(--mat-sys-surface-container-low);
      color: var(--mat-sys-on-surface);
      cursor: pointer;
      small {
        color: var(--mat-sys-on-surface-variant);
      }
      &.selected {
        border-color: var(--mat-sys-primary);
        box-shadow: 0 0 0 2px var(--mat-sys-primary);
      }
    }
    .tc-swatch {
      height: 36px;
      border-radius: var(--hc-radius-sm);
    }
    .tc-vivid .tc-swatch {
      background: linear-gradient(100deg, #4f7dff, #c04de0, #ff8a3d);
    }
    .tc-calm .tc-swatch {
      background: linear-gradient(100deg, #dfe3eb, #c2c7d0);
    }
    .tc-pastel .tc-swatch {
      background: linear-gradient(100deg, #cfe3ff, #f6d6ef, #fff0c9);
    }
    .tc-retro .tc-swatch {
      background: linear-gradient(100deg, #e8d4ac, #c8834f, #6b4e2e);
    }
    .tc-deep .tc-swatch {
      background: linear-gradient(100deg, #09090d, #3a1d6e, #0b3a5c);
    }
    .swatches {
      display: flex;
      flex-wrap: wrap;
      gap: 10px;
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
    .hobby-colors {
      list-style: none;
      padding: 0;
      margin: 0;
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
      gap: 8px 16px;
      li {
        display: flex;
        align-items: center;
        gap: 10px;
      }
      input {
        width: 36px;
        height: 36px;
        border: none;
        padding: 0;
        background: none;
        cursor: pointer;
      }
    }
    .choice {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 16px;
      margin-bottom: 12px;
    }
    /* Con letra grande o pantalla estrecha los valores pasan a otra línea, no se cortan */
    .choice mat-button-toggle-group {
      flex-wrap: wrap;
      max-width: 100%;
    }
    .choice-name {
      min-width: 170px;
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class AppearanceSettings {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly theme = inject(ThemeService);
  private readonly navigation = inject(NavigationService);
  private readonly dialogs = inject(Dialogs);
  protected readonly language = inject(LanguageService);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly appearance = inject(AppearanceService);

  private readonly start = inject(ShortcutsService);
  protected readonly places = inject(Places);
  /** Con qué se abre la app (ADR-347): Inicio, el último hobby o uno concreto. */
  protected readonly opening = computed(() => {
    const s = this.start.start();
    return s.open === 'HOBBY' ? [s.hobby, s.section].filter(Boolean).join(':') : s.open;
  });

  protected readonly modes: SettingsView['theme'][] = ['SYSTEM', 'LIGHT', 'DARK'];
  protected readonly timezones = timezoneList(this.auth.me()!.settings.timezone);
  private readonly settings = this.auth.me()!.settings;
  protected readonly form = inject(FormBuilder).nonNullable.group({
    theme: [this.settings.theme],
    language: [this.settings.language],
    timezone: [this.settings.timezone],
  });

  protected readonly accents = ACCENTS;
  protected readonly swatch = ACCENT_SWATCH;
  protected readonly colorThemes = THEMES;
  protected readonly cardFields = CARD_FIELDS;
  protected readonly choices = CHOICES;
  /** De este dispositivo, no de la cuenta: depende de la red que use (ADR-283). */
  protected readonly quality = inject(NetworkQuality);
  protected readonly saverModes = SAVER_MODES;
  protected readonly groups: { title: string; keys: ChoiceKey[] }[] = [
    { title: 'buttonsAndText', keys: ['buttons', 'fontSize', 'font'] },
    { title: 'backgroundAndShape', keys: ['background', 'corners', 'density', 'width'] },
    { title: 'lists', keys: ['listView', 'cardSize'] },
    { title: 'accessibility', keys: ['contrast', 'colorVision', 'motion'] },
  ];
  protected readonly hobbies = this.navigation.hobbies;

  /** Apariencia personal: se aplica al momento y se guarda sola. */
  protected readonly look = signal<AppearanceView>(normalize(this.settings.appearance));
  protected readonly isDefault = computed(
    () => JSON.stringify(this.look()) === JSON.stringify(DEFAULT_APPEARANCE),
  );

  private touched = false;

  constructor() {
    // Con mala red la cuenta llega después de pintar la pantalla; lo que ya se ha tocado, manda
    effect(() => {
      const saved = this.auth.me()?.settings.appearance;
      if (saved && !this.touched) this.look.set(normalize(saved));
    });
  }

  protected async setLook(change: Partial<AppearanceView>): Promise<void> {
    this.touched = true;
    const next = normalize({ ...this.look(), ...change });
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

  protected setOpening(value: string): void {
    const place = this.places.hobbies().find((h) => h.key === value);
    this.start.save(
      place
        ? { open: 'HOBBY', hobby: place.slug, section: place.section }
        : { open: value, hobby: undefined, section: undefined },
    );
  }

  /** Claro, oscuro o el del sistema: al momento, como el resto de la apariencia (ADR-240). */
  protected async setMode(theme: SettingsView['theme']): Promise<void> {
    this.form.controls.theme.reset(theme);
    try {
      await this.auth.savePreferences({ theme });
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    }
  }

  /** «Oscuro intenso» no se ve en claro: al elegirlo se pasa a oscuro. */
  protected async setColorTheme(theme: string): Promise<void> {
    await this.setLook({ theme } as Partial<AppearanceView>);
    if (theme === 'DEEP' && this.theme.mode() === 'LIGHT') await this.setMode('DARK');
  }

  protected setChoice(key: ChoiceKey, value: string): void {
    void this.setLook({ [key]: value } as Partial<AppearanceView>);
  }

  protected setHobbyColor(slug: string, color: string | null): void {
    const colors = { ...this.look().hobbyColors };
    if (color) colors[slug] = color.toLowerCase();
    else delete colors[slug];
    void this.setLook({ hobbyColors: colors });
  }

  protected toggleField(field: string, on: boolean): void {
    const fields = new Set(this.look().cardFields);
    if (on) fields.add(field);
    else fields.delete(field);
    void this.setLook({ cardFields: [...fields] });
  }

  protected async reset(): Promise<void> {
    const ok = await this.dialogs.confirm(this.i18n.translate('settings.appearance.resetConfirm'));
    if (ok) await this.setLook(DEFAULT_APPEARANCE);
  }

  async save(): Promise<void> {
    try {
      const me = this.auth.me()!;
      const settings = await this.api.invoke(updateMySettings, {
        body: { ...me.settings, ...this.form.getRawValue() },
      });
      this.auth.me.set({ ...me, settings });
      this.theme.set(settings.theme);
      this.language.set(settings.language as Lang);
      this.form.markAsPristine();
      // Con otro idioma recién elegido sus textos aún pueden estar llegando
      const saved = await firstValueFrom(this.i18n.selectTranslate<string>('common.saved'));
      this.snack.open(saved, undefined, { duration: 2500 });
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    }
  }
}

function timezoneList(current: string): string[] {
  const intl = Intl as unknown as { supportedValuesOf?: (key: string) => string[] };
  const zones = intl.supportedValuesOf?.('timeZone') ?? ['Europe/Madrid', 'Europe/London', 'UTC'];
  return zones.includes(current) ? zones : [current, ...zones];
}
