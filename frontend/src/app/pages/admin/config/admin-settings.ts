import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../../api/api';
import { listSystemSettings } from '../../../api/fn/admin-taxonomy-menu-controller/list-system-settings';
import { updateSystemSetting } from '../../../api/fn/admin-taxonomy-menu-controller/update-system-setting';
import { AuthService } from '../../../core/auth/auth.service';
import { problemCode } from '../../../core/errors/problem';

interface EditableSetting {
  key: string;
  description?: string;
  json: string;
  invalid: boolean;
}

/** Ajustes del sistema (system_settings): valores JSON por clave. */
@Component({
  selector: 'hc-admin-settings',
  imports: [FormsModule, MatButtonModule, MatFormFieldModule, MatInputModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.settings.title') }}</h1>
      <p class="muted">{{ t('admin.settings.lead') }}</p>
      @if (error(); as code) {
        <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
      }
      @for (s of settings(); track s.key) {
        <div class="setting">
          <mat-form-field class="full-width">
            <mat-label>{{ s.key }}</mat-label>
            <textarea
              matInput
              rows="2"
              class="mono"
              [(ngModel)]="s.json"
              (ngModelChange)="check(s)"
              [disabled]="!canWrite"
            ></textarea>
            @if (s.description) {
              <mat-hint>{{ s.description }}</mat-hint>
            }
            @if (s.invalid) {
              <mat-hint class="error">{{ t('admin.settings.invalidJson') }}</mat-hint>
            }
          </mat-form-field>
          @if (canWrite) {
            <button mat-stroked-button (click)="save(s)" [disabled]="s.invalid">
              {{ t('common.save') }}
            </button>
          }
        </div>
      }
    </ng-container>
  `,
  styles: `
    .setting {
      display: flex;
      gap: 12px;
      align-items: flex-start;
      max-width: 800px;
    }
    .mono {
      font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .error {
      color: var(--mat-sys-error);
    }
  `,
})
export class AdminSettings implements OnInit {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly canWrite = inject(AuthService).hasPermission('config.settings.write');
  protected readonly settings = signal<EditableSetting[]>([]);
  protected readonly error = signal<string | null>(null);

  async ngOnInit(): Promise<void> {
    const list = await this.api.invoke(listSystemSettings);
    this.settings.set(
      list.map((s) => ({
        key: s.key,
        description: s.description,
        json: JSON.stringify(s.value ?? null),
        invalid: false,
      })),
    );
  }

  check(s: EditableSetting): void {
    try {
      JSON.parse(s.json);
      s.invalid = false;
    } catch {
      s.invalid = true;
    }
  }

  async save(s: EditableSetting): Promise<void> {
    this.error.set(null);
    try {
      await this.api.invoke(updateSystemSetting, {
        key: s.key,
        body: { value: JSON.parse(s.json) },
      });
      this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2000 });
    } catch (e) {
      this.error.set(problemCode(e));
    }
  }
}
