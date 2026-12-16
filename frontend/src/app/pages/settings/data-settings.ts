import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { deleteAccount } from '../../api/fn/me-controller/delete-account';
import { exportMyData } from '../../api/fn/me-controller/export-my-data';
import { AuthService } from '../../core/auth/auth.service';
import { problemCode } from '../../core/errors/problem';

/** Derechos RGPD: exportar datos y borrar la cuenta. */
@Component({
  selector: 'hc-data-settings',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <section>
        <h2>{{ t('settings.data.exportTitle') }}</h2>
        <p>{{ t('settings.data.exportText') }}</p>
        <button mat-stroked-button type="button" (click)="export()" [disabled]="exporting()">
          <mat-icon>download</mat-icon> {{ t('settings.data.exportButton') }}
        </button>
      </section>

      <section class="danger">
        <h2>{{ t('settings.data.deleteTitle') }}</h2>
        <p>{{ t('settings.data.deleteText') }}</p>
        @if (error(); as code) {
          <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
        }
        @if (!confirming()) {
          <button mat-stroked-button color="warn" type="button" (click)="confirming.set(true)">
            {{ t('settings.data.deleteButton') }}
          </button>
        } @else {
          <form class="form-grid" [formGroup]="form" (ngSubmit)="delete()">
            @if (hasPassword) {
              <mat-form-field>
                <mat-label>{{ t('settings.data.confirmPassword') }}</mat-label>
                <input
                  matInput
                  type="password"
                  formControlName="password"
                  autocomplete="current-password"
                />
              </mat-form-field>
            }
            <div class="row">
              <button
                mat-flat-button
                class="warn"
                type="submit"
                [disabled]="form.invalid || deleting()"
              >
                {{ t('settings.data.deleteConfirm') }}
              </button>
              <button mat-button type="button" (click)="confirming.set(false)">
                {{ t('common.cancel') }}
              </button>
            </div>
          </form>
        }
      </section>
    </ng-container>
  `,
  styles: `
    section {
      max-width: 640px;
      margin-bottom: 32px;
    }
    h2 {
      font: var(--mat-sys-title-medium);
    }
    .danger {
      border: 1px solid var(--mat-sys-error);
      border-radius: var(--hc-radius);
      padding: 16px 20px;
      h2 {
        color: var(--mat-sys-error);
      }
    }
    .row {
      display: flex;
      gap: 8px;
    }
    .warn {
      background: var(--mat-sys-error);
      color: var(--mat-sys-on-error);
    }
  `,
})
export class DataSettings {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  protected readonly hasPassword = this.auth.me()?.hasPassword !== false;

  /** Sin contraseña (cuenta solo con Google) basta con la sesión. */
  protected readonly form = inject(FormBuilder).nonNullable.group({
    password: ['', this.hasPassword ? [Validators.required] : []],
  });
  protected readonly exporting = signal(false);
  protected readonly deleting = signal(false);
  protected readonly confirming = signal(false);
  protected readonly error = signal<string | null>(null);

  async export(): Promise<void> {
    this.exporting.set(true);
    try {
      const data = await this.api.invoke(exportMyData);
      const blob = new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'hobbycenter-export.json';
      a.click();
      URL.revokeObjectURL(url);
    } finally {
      this.exporting.set(false);
    }
  }

  async delete(): Promise<void> {
    this.deleting.set(true);
    this.error.set(null);
    try {
      await this.api.invoke(deleteAccount, { body: this.form.getRawValue() });
      await this.auth.logout();
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.deleting.set(false);
    }
  }
}
