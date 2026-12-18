import { Component, inject, OnInit, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getAiSettings } from '../../api/fn/ai-controller/get-ai-settings';
import { testAiProvider } from '../../api/fn/ai-controller/test-ai-provider';
import { updateAiSettings } from '../../api/fn/ai-controller/update-ai-settings';
import { AiSettingsView } from '../../api/models/ai-settings-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';

interface AiForm {
  provider: string;
  baseUrl: string;
  model: string;
  apiKey: string;
  priceInputPerMtok: number | null;
  priceOutputPerMtok: number | null;
  monthlyBudgetUsd: number | null;
  features: string[];
}

const FEATURES = ['AUTOCOMPLETE', 'NEWS_SUMMARY'];

/**
 * Inteligencia artificial (/admin/ai, ADR-061): proveedor (Claude o uno compatible con OpenAI),
 * modelo, clave, precios para estimar el coste, presupuesto mensual, funciones activas y uso
 * del mes. Cambiar de IA es cambiar estos datos: no hace falta tocar código.
 */
@Component({
  selector: 'hc-admin-ai',
  imports: [
    DecimalPipe,
    FormsModule,
    MatButtonModule,
    MatCardModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.ai.title') }}</h1>
      <p class="muted">{{ t('admin.ai.lead') }}</p>

      @if (view(); as v) {
        <mat-card appearance="outlined" class="card">
          <mat-card-content>
            <div class="row">
              <mat-form-field>
                <mat-label>{{ t('admin.ai.provider') }}</mat-label>
                <mat-select [(ngModel)]="form.provider">
                  @for (p of v.providers; track p) {
                    <mat-option [value]="p">{{ t('admin.ai.providers.' + p) }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
              <mat-form-field class="grow">
                <mat-label>{{ t('admin.ai.model') }}</mat-label>
                <input matInput [(ngModel)]="form.model" maxlength="100" />
                <mat-hint>{{ t('admin.ai.modelHint') }}</mat-hint>
              </mat-form-field>
            </div>
            <mat-form-field class="full">
              <mat-label>{{ t('admin.ai.baseUrl') }}</mat-label>
              <input matInput type="url" [(ngModel)]="form.baseUrl" maxlength="300" />
              <mat-hint>{{
                form.provider === 'OPENAI_COMPATIBLE'
                  ? t('admin.ai.baseUrlOpenAi')
                  : t('admin.ai.baseUrlAnthropic')
              }}</mat-hint>
            </mat-form-field>
            <mat-form-field class="full">
              <mat-label>{{ t('admin.ai.apiKey') }}</mat-label>
              <input matInput type="password" autocomplete="off" [(ngModel)]="form.apiKey" />
              <mat-hint>{{
                v.hasApiKey ? t('admin.ai.apiKeySaved') : t('admin.ai.apiKeyMissing')
              }}</mat-hint>
            </mat-form-field>
            @if (v.hasApiKey) {
              <button mat-button class="remove" (click)="save('')" [disabled]="busy()">
                {{ t('admin.ai.removeKey') }}
              </button>
            }
            <div class="row">
              <mat-form-field>
                <mat-label>{{ t('admin.ai.priceInput') }}</mat-label>
                <input
                  matInput
                  type="number"
                  min="0"
                  step="0.01"
                  [(ngModel)]="form.priceInputPerMtok"
                />
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('admin.ai.priceOutput') }}</mat-label>
                <input
                  matInput
                  type="number"
                  min="0"
                  step="0.01"
                  [(ngModel)]="form.priceOutputPerMtok"
                />
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('admin.ai.budget') }}</mat-label>
                <input
                  matInput
                  type="number"
                  min="0"
                  step="1"
                  [(ngModel)]="form.monthlyBudgetUsd"
                />
                <mat-hint>{{ t('admin.ai.budgetHint') }}</mat-hint>
              </mat-form-field>
            </div>
            <h3>{{ t('admin.ai.features') }}</h3>
            <p class="muted">{{ t('admin.ai.featuresHint') }}</p>
            @for (f of features; track f) {
              <mat-checkbox
                [checked]="form.features.includes(f)"
                (change)="toggle(f, $event.checked)"
              >
                {{ t('admin.ai.feature.' + f) }}
              </mat-checkbox>
            }
            <div class="save-bar">
              <button mat-stroked-button (click)="test()" [disabled]="busy()">
                <mat-icon>network_check</mat-icon>{{ t('admin.ai.test') }}
              </button>
              <button mat-flat-button (click)="save()" [disabled]="busy()">
                {{ t('common.save') }}
              </button>
            </div>
          </mat-card-content>
        </mat-card>

        <h2>{{ t('admin.ai.usage') }}</h2>
        <p>
          {{
            t('admin.ai.monthCost', {
              cost: (v.monthCost | number: '1.2-4' : lang.current()),
              budget: v.monthlyBudgetUsd ?? '∞',
            })
          }}
        </p>
        @if (v.usage.length) {
          <div class="hc-table-scroll" tabindex="0">
            <table class="usage">
              <thead>
                <tr>
                  <th>{{ t('admin.ai.featureCol') }}</th>
                  <th>{{ t('admin.ai.requests') }}</th>
                  <th>{{ t('admin.ai.tokens') }}</th>
                  <th>{{ t('admin.ai.cost') }}</th>
                </tr>
              </thead>
              <tbody>
                @for (u of v.usage; track u.feature) {
                  <tr>
                    <td>{{ t('admin.ai.feature.' + u.feature) }}</td>
                    <td>{{ u.requests }}</td>
                    <td>{{ u.inputTokens + u.outputTokens | number: '1.0-0' : lang.current() }}</td>
                    <td>{{ u.cost | number: '1.2-4' : lang.current() }} $</td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        } @else {
          <p class="muted">{{ t('admin.ai.noUsage') }}</p>
        }
      }
    </ng-container>
  `,
  styles: `
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .card {
      margin: 16px 0;
      max-width: 820px;
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: 0 12px;
    }
    .grow {
      flex: 1;
      min-width: 220px;
    }
    .full {
      width: 100%;
    }
    mat-checkbox {
      display: block;
    }
    .actions {
      display: flex;
      justify-content: flex-end;
      gap: 8px;
      margin-top: 16px;
    }
    .usage {
      border-collapse: collapse;
      th,
      td {
        text-align: left;
        padding: 6px 16px 6px 0;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
      }
    }
  `,
})
export class AdminAi implements OnInit {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly lang = inject(LanguageService);

  protected readonly features = FEATURES;
  protected readonly view = signal<AiSettingsView | null>(null);
  protected readonly busy = signal(false);
  protected form: AiForm = {
    provider: 'ANTHROPIC',
    baseUrl: '',
    model: '',
    apiKey: '',
    priceInputPerMtok: null,
    priceOutputPerMtok: null,
    monthlyBudgetUsd: null,
    features: [],
  };

  ngOnInit(): void {
    void this.api.invoke(getAiSettings, {}).then((v) => this.show(v));
  }

  protected toggle(feature: string, on: boolean): void {
    this.form.features = on
      ? [...this.form.features, feature]
      : this.form.features.filter((f) => f !== feature);
  }

  /** @param apiKey '' = quitar la clave guardada; sin valor, la del formulario (vacía = mantener). */
  protected async save(apiKey?: string): Promise<void> {
    this.busy.set(true);
    try {
      const v = await this.api.invoke(updateAiSettings, {
        body: {
          provider: this.form.provider,
          baseUrl: this.form.baseUrl.trim() || undefined,
          model: this.form.model.trim(),
          // Vacío = mantener la clave guardada
          apiKey: apiKey ?? (this.form.apiKey.trim() || undefined),
          priceInputPerMtok: this.form.priceInputPerMtok ?? undefined,
          priceOutputPerMtok: this.form.priceOutputPerMtok ?? undefined,
          monthlyBudgetUsd: this.form.monthlyBudgetUsd ?? undefined,
          features: this.form.features,
        },
      });
      this.show(v);
      this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2000 });
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
    } finally {
      this.busy.set(false);
    }
  }

  protected async test(): Promise<void> {
    this.busy.set(true);
    try {
      await this.api.invoke(testAiProvider, {});
      this.snack.open(this.i18n.translate('admin.ai.testOk'), undefined, { duration: 3000 });
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 6000 });
    } finally {
      this.busy.set(false);
    }
  }

  private show(v: AiSettingsView): void {
    this.view.set(v);
    this.form = {
      provider: v.provider,
      baseUrl: v.baseUrl ?? '',
      model: v.model,
      apiKey: '',
      priceInputPerMtok: v.priceInputPerMtok ?? null,
      priceOutputPerMtok: v.priceOutputPerMtok ?? null,
      monthlyBudgetUsd: v.monthlyBudgetUsd ?? null,
      features: [...v.features],
    };
  }
}
