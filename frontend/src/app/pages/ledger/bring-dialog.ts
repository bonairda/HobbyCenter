import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatRadioModule } from '@angular/material/radio';
import { TranslocoDirective } from '@jsverse/transloco';
import { LedgerImportPreview } from '../../api/models/ledger-import-preview';

/** Qué se trae de la colección (ADR-323): lo que tiene precio de compra o, además, lo demás a lo que vale hoy. */
@Component({
  selector: 'hc-bring-dialog',
  imports: [FormsModule, MatButtonModule, MatDialogModule, MatRadioModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('ledger.bring') }}</h2>
      <mat-dialog-content>
        <mat-radio-group
          class="options"
          [(ngModel)]="estimated"
          [attr.aria-label]="t('ledger.bring')"
        >
          <mat-radio-button [value]="false" [disabled]="!data.paid">
            <strong>{{ t('ledger.bringPaid', { count: data.paid }) }}</strong>
          </mat-radio-button>
          <mat-radio-button [value]="true" [disabled]="!data.estimated">
            <strong>{{ t('ledger.bringAll', { count: data.paid + data.estimated }) }}</strong>
            <small>{{ t('ledger.bringAllHint', { count: data.estimated }) }}</small>
          </mat-radio-button>
        </mat-radio-group>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button mat-dialog-close>{{ t('common.cancel') }}</button>
        <button mat-flat-button [mat-dialog-close]="{ estimated: estimated() }">
          {{ t('ledger.bringDo') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .options {
      display: grid;
      gap: 8px;
    }
    small {
      display: block;
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class BringDialog {
  protected readonly data = inject<LedgerImportPreview>(MAT_DIALOG_DATA);
  protected readonly estimated = signal(this.data.estimated > 0);
}
