import { Component, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../api/api';
import { createReport } from '../api/fn/reports-controller/create-report';
import { ReportRequest } from '../api/models/report-request';
import { AuthService } from '../core/auth/auth.service';
import { problemKey } from '../core/errors/problem';

type Target = ReportRequest['targetType'];
const REASONS: ReportRequest['reason'][] = [
  'WRONG_DATA',
  'DUPLICATE',
  'SPAM',
  'ABUSE',
  'SPOILER',
  'ILLEGAL',
  'OTHER',
];

@Component({
  selector: 'hc-report-dialog',
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('report.title') }}</h2>
      <mat-dialog-content class="content">
        <mat-form-field>
          <mat-label>{{ t('report.reason') }}</mat-label>
          <mat-select [value]="reason()" (selectionChange)="reason.set($event.value)">
            @for (r of reasons; track r) {
              <mat-option [value]="r">{{ t('report.reasons.' + r) }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <mat-form-field>
          <mat-label>{{ t('report.details') }}</mat-label>
          <textarea
            matInput
            rows="3"
            maxlength="1000"
            (input)="details.set($any($event.target).value)"
          ></textarea>
        </mat-form-field>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button mat-dialog-close>{{ t('common.cancel') }}</button>
        <button mat-flat-button [disabled]="sending()" (click)="send()">
          {{ t('report.send') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      min-width: min(420px, 80vw);
      padding-top: 8px;
    }
  `,
})
export class ReportDialog {
  private readonly api = inject(Api);
  private readonly ref = inject(MatDialogRef<ReportDialog>);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  protected readonly data = inject<{ type: Target; id: string }>(MAT_DIALOG_DATA);
  protected readonly reasons = REASONS;
  protected readonly reason = signal<ReportRequest['reason']>(
    this.data.type === 'ITEM' ? 'WRONG_DATA' : 'ABUSE',
  );
  protected readonly details = signal('');
  protected readonly sending = signal(false);

  protected send(): void {
    this.sending.set(true);
    this.api
      .invoke(createReport, {
        body: {
          targetType: this.data.type,
          targetId: this.data.id,
          reason: this.reason(),
          details: this.details() || undefined,
        },
      })
      .then(() => {
        this.snack.open(this.transloco.translate('report.sent'), undefined, { duration: 4000 });
        this.ref.close(true);
      })
      .catch((e) =>
        this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 }),
      )
      .finally(() => this.sending.set(false));
  }
}

/** Botón «Reportar» para usuarios autenticados. */
@Component({
  selector: 'hc-report-button',
  imports: [MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    @if (auth.isAuthenticated()) {
      <button mat-button class="report" (click)="open()" *transloco="let t">
        <mat-icon>flag</mat-icon>{{ t('report.action') }}
      </button>
    }
  `,
  styles: `
    .report {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class ReportButton {
  private readonly dialog = inject(MatDialog);
  protected readonly auth = inject(AuthService);
  readonly targetType = input.required<Target>();
  readonly targetId = input.required<string>();

  protected open(): void {
    this.dialog.open(ReportDialog, { data: { type: this.targetType(), id: this.targetId() } });
  }
}
