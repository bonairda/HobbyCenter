import {
  Component,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../../api/api';
import { setHobbyModule } from '../../../api/fn/admin-config-controller/set-hobby-module';
import { AdminContentTypeView } from '../../../api/models/admin-content-type-view';
import { AdminHobbyView } from '../../../api/models/admin-hobby-view';
import { ModuleSettingView } from '../../../api/models/module-setting-view';
import { problemKey } from '../../../core/errors/problem';
import { LanguageService } from '../../../core/i18n/language.service';
import { I18nInput, I18nText } from '../../../shared/i18n-input';

/** Un estado tal como se guarda en la configuración del módulo TRACKING (ADR-163). */
export interface StateDraft {
  code: string;
  label: I18nText;
  /** Tipos a los que vale; vacío = a todos. */
  types: string[];
  /** Nombre propio para un tipo («Viendo» en el anime, «Leyendo» en el manga). */
  labels: Record<string, I18nText>;
}

/** Los de un hobby que no ha configurado los suyos (los mismos que `HobbyRules.DEFAULT_STATES`). */
export const DEFAULT_STATES: StateDraft[] = [
  ['BACKLOG', 'Pendiente', 'Backlog'],
  ['IN_PROGRESS', 'En curso', 'In progress'],
  ['ON_HOLD', 'En pausa', 'On hold'],
  ['COMPLETED', 'Terminado', 'Completed'],
  ['DROPPED', 'Abandonado', 'Dropped'],
].map(([code, es, en]) => ({ code, label: { es, en }, types: [], labels: {} }));

/** Lee los estados de la configuración (lista vacía si el hobby no tiene los suyos). */
export function readStates(config: Record<string, unknown> | undefined): StateDraft[] {
  const raw = config?.['states'];
  if (!Array.isArray(raw)) return [];
  return raw
    .filter((s): s is Record<string, unknown> => !!s && typeof s === 'object')
    .map((s) => ({
      code: String(s['code'] ?? ''),
      label: { ...((s['label'] as I18nText | undefined) ?? {}) },
      types: Array.isArray(s['types']) ? (s['types'] as string[]) : [],
      labels: { ...((s['labels'] as Record<string, I18nText> | undefined) ?? {}) },
    }));
}

/** Lo que se guarda: sin campos vacíos, y solo los nombres de tipos a los que vale el estado. */
export function writeStates(states: StateDraft[]): Record<string, unknown>[] {
  return states.map((s) => {
    const out: Record<string, unknown> = {
      code: s.code.trim().toUpperCase(),
      label: clean(s.label),
    };
    if (s.types.length) out['types'] = s.types;
    const labels: Record<string, I18nText> = {};
    for (const [type, text] of Object.entries(s.labels)) {
      const t = clean(text);
      if (t['es'] && (!s.types.length || s.types.includes(type))) labels[type] = t;
    }
    if (Object.keys(labels).length) out['labels'] = labels;
    return out;
  });
}

function clean(text: I18nText): I18nText {
  const out: I18nText = {};
  for (const [lang, value] of Object.entries(text ?? {})) {
    if (value?.trim()) out[lang] = value.trim();
  }
  return out;
}

/**
 * Estados de seguimiento de un hobby (ADR-169): nombre, tipos de contenido a los que valen (un anime
 * no se «juega») y un nombre propio por tipo. Se guardan en la configuración del módulo TRACKING.
 */
@Component({
  selector: 'hc-tracking-states-editor',
  imports: [
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
    I18nInput,
  ],
  template: `
    <section class="states" *transloco="let t">
      <h3>{{ t('admin.trackingStates.title') }}</h3>
      <p class="muted">{{ t('admin.trackingStates.lead') }}</p>
      @for (s of states(); track $index; let i = $index, last = $last) {
        <div class="state">
          <div class="row">
            <mat-form-field subscriptSizing="dynamic" class="code">
              <mat-label>{{ t('admin.trackingStates.code') }}</mat-label>
              <input
                matInput
                [value]="s.code"
                [readonly]="!canWrite()"
                (input)="patch(i, { code: $any($event.target).value.toUpperCase() })"
              />
            </mat-form-field>
            <mat-form-field subscriptSizing="dynamic" class="types">
              <mat-label>{{ t('admin.trackingStates.types') }}</mat-label>
              <mat-select
                multiple
                [value]="s.types"
                [disabled]="!canWrite()"
                [placeholder]="t('admin.trackingStates.allTypes')"
                (selectionChange)="patch(i, { types: $event.value })"
              >
                @for (ty of trackable(); track ty.code) {
                  <mat-option [value]="ty.code">{{ name(ty.name) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
            @if (canWrite()) {
              <button
                mat-icon-button
                type="button"
                (click)="move(i, -1)"
                [disabled]="i === 0"
                [attr.aria-label]="t('admin.hobbyMenu.up')"
              >
                <mat-icon>arrow_upward</mat-icon>
              </button>
              <button
                mat-icon-button
                type="button"
                (click)="move(i, 1)"
                [disabled]="last"
                [attr.aria-label]="t('admin.hobbyMenu.down')"
              >
                <mat-icon>arrow_downward</mat-icon>
              </button>
              <button
                mat-icon-button
                type="button"
                (click)="remove(i)"
                [attr.aria-label]="t('admin.trackingStates.remove')"
              >
                <mat-icon>delete</mat-icon>
              </button>
            }
          </div>
          <hc-i18n-input
            [label]="t('admin.trackingStates.label')"
            [value]="s.label"
            (valueChange)="patch(i, { label: $event })"
          />
          @if (trackable().length > 1) {
            <details>
              <summary>{{ t('admin.trackingStates.perType') }}</summary>
              @for (ty of typesOf(s); track ty.code) {
                <hc-i18n-input
                  [label]="t('admin.trackingStates.nameFor', { type: name(ty.name) })"
                  [required]="false"
                  [value]="s.labels[ty.code] ?? {}"
                  (valueChange)="setTypeLabel(i, ty.code, $event)"
                />
              }
            </details>
          }
        </div>
      }
      @if (canWrite()) {
        <div class="actions">
          <button mat-stroked-button type="button" (click)="add()">
            <mat-icon>add</mat-icon>{{ t('admin.trackingStates.add') }}
          </button>
          <button mat-flat-button type="button" [disabled]="saving()" (click)="save()">
            <mat-icon>save</mat-icon>{{ t('common.save') }}
          </button>
        </div>
      }
    </section>
  `,
  styles: `
    .states {
      margin-top: 24px;
    }
    h3 {
      font: var(--mat-sys-title-medium);
      margin: 0 0 4px;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .state {
      padding: 12px 0;
      border-top: 1px solid var(--mat-sys-outline-variant);
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;
      margin-bottom: 8px;
      .code {
        width: 180px;
      }
      .types {
        flex: 1;
        min-width: 200px;
      }
    }
    details {
      margin-top: 4px;
      summary {
        cursor: pointer;
        color: var(--mat-sys-primary);
        margin-bottom: 8px;
      }
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin-top: 12px;
    }
  `,
})
export class TrackingStatesEditor {
  readonly hobbyId = input.required<string>();
  readonly setting = input<ModuleSettingView | undefined>();
  readonly types = input<AdminContentTypeView[]>([]);
  readonly canWrite = input(false);
  readonly saved = output<AdminHobbyView>();
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly language = inject(LanguageService);
  protected readonly states = signal<StateDraft[]>([]);
  protected readonly saving = signal(false);
  protected readonly trackable = computed(() => this.types().filter((t) => t.trackable));

  constructor() {
    effect(() => {
      const config = this.setting()?.config;
      untracked(() => {
        const states = readStates(config);
        this.states.set(states.length ? states : DEFAULT_STATES.map((d) => ({ ...d })));
      });
    });
  }

  protected name(text: { [lang: string]: string }): string {
    return text[this.language.current()] || text['es'] || '';
  }

  /** Los tipos a los que vale un estado (todos los que se siguen si no se ha elegido ninguno). */
  protected typesOf(s: StateDraft): AdminContentTypeView[] {
    return s.types.length
      ? this.trackable().filter((t) => s.types.includes(t.code))
      : this.trackable();
  }

  protected patch(index: number, changes: Partial<StateDraft>): void {
    this.states.update((all) => all.map((s, i) => (i === index ? { ...s, ...changes } : s)));
  }

  protected setTypeLabel(index: number, type: string, text: I18nText): void {
    const s = this.states()[index];
    this.patch(index, { labels: { ...s.labels, [type]: text } });
  }

  protected add(): void {
    this.states.update((all) => [...all, { code: '', label: {}, types: [], labels: {} }]);
  }

  protected remove(index: number): void {
    this.states.update((all) => all.filter((_, i) => i !== index));
  }

  protected move(index: number, delta: number): void {
    this.states.update((all) => {
      const next = [...all];
      [next[index], next[index + delta]] = [next[index + delta], next[index]];
      return next;
    });
  }

  protected async save(): Promise<void> {
    const current = this.setting();
    this.saving.set(true);
    try {
      const hobby = await this.api.invoke(setHobbyModule, {
        id: this.hobbyId(),
        code: 'TRACKING',
        body: {
          enabled: current?.enabled ?? true,
          config: { ...(current?.config ?? {}), states: writeStates(this.states()) },
          requiredFeature: current?.requiredFeature,
        },
      });
      this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2500 });
      this.saved.emit(hobby);
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
    } finally {
      this.saving.set(false);
    }
  }
}
