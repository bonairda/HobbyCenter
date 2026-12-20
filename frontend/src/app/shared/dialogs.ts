import { Component, inject, Injectable } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

export interface ConfirmOptions {
  /** Texto ya traducido. */
  message: string;
  title?: string;
  /** Clave i18n del botón de confirmar (por defecto `common.confirm`). */
  confirmKey?: string;
  /** Clave i18n del botón de no seguir: «Cancelar» confunde cuando lo que se hace es cancelar. */
  cancelKey?: string;
  /** Botón en color de error (borrados, bloqueos). */
  danger?: boolean;
}

export interface PromptOptions {
  /** Etiqueta del campo, ya traducida. */
  label: string;
  title?: string;
  value?: string;
  type?: 'text' | 'number';
  maxLength?: number;
  /** Se puede dejar vacío: resuelve ''. */
  optional?: boolean;
  /** Explicación encima del campo, ya traducida. */
  message?: string;
  danger?: boolean;
  /** Texto pequeño a la derecha del campo (p. ej. la moneda). */
  suffix?: string;
  confirmKey?: string;
  cancelKey?: string;
}

@Component({
  selector: 'hc-confirm-dialog',
  imports: [MatButtonModule, MatDialogModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @if (data.title) {
        <h2 mat-dialog-title>{{ data.title }}</h2>
      }
      <mat-dialog-content class="message">{{ data.message }}</mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button [mat-dialog-close]="false">
          {{ t(data.cancelKey ?? 'common.cancel') }}
        </button>
        <button
          mat-flat-button
          cdkFocusInitial
          [class.danger]="data.danger"
          [mat-dialog-close]="true"
        >
          {{ t(data.confirmKey ?? 'common.confirm') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .message {
      white-space: pre-line;
      max-width: 480px;
    }
    .danger {
      background: var(--mat-sys-error);
      color: var(--mat-sys-on-error);
    }
  `,
})
export class ConfirmDialog {
  protected readonly data = inject<ConfirmOptions>(MAT_DIALOG_DATA);
}

@Component({
  selector: 'hc-prompt-dialog',
  imports: [
    FormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (data.title) {
        <h2 mat-dialog-title>{{ data.title }}</h2>
      }
      <form (submit)="$event.preventDefault(); accept()">
        <mat-dialog-content class="content">
          @if (data.message) {
            <p class="lead">{{ data.message }}</p>
          }
          <mat-form-field>
            <mat-label>{{ data.label }}</mat-label>
            <input
              matInput
              name="value"
              cdkFocusInitial
              [type]="data.type ?? 'text'"
              [attr.step]="data.type === 'number' ? 'any' : null"
              [attr.maxlength]="data.maxLength ?? null"
              [(ngModel)]="value"
            />
            @if (data.suffix) {
              <span matTextSuffix>{{ data.suffix }}</span>
            }
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button mat-button type="button" [mat-dialog-close]="null">
            {{ t(data.cancelKey ?? 'common.cancel') }}
          </button>
          <button mat-flat-button type="submit" [class.danger]="data.danger" [disabled]="!valid()">
            {{ t(data.confirmKey ?? 'common.accept') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      min-width: min(380px, 75vw);
    }
    .lead {
      margin: 0 0 12px;
      max-width: 440px;
    }
    .danger:not(:disabled) {
      background: var(--mat-sys-error);
      color: var(--mat-sys-on-error);
    }
  `,
})
export class PromptDialog {
  private readonly ref = inject(MatDialogRef<PromptDialog, string | null>);
  protected readonly data = inject<PromptOptions>(MAT_DIALOG_DATA);
  protected value: string | number | null = this.data.value ?? '';

  protected valid(): boolean {
    return !!this.data.optional || (this.value !== null && String(this.value).trim() !== '');
  }

  protected accept(): void {
    if (this.valid()) this.ref.close(String(this.value ?? '').trim());
  }
}

/** Diálogos de confirmación y de texto con Material (en lugar de `confirm()` / `prompt()` del navegador). */
@Injectable({ providedIn: 'root' })
export class Dialogs {
  private readonly dialog = inject(MatDialog);

  /** Resuelve `true` si se confirma; `false` al cancelar o cerrar. */
  confirm(message: string, options: Omit<ConfirmOptions, 'message'> = {}): Promise<boolean> {
    const ref = this.dialog.open<ConfirmDialog, ConfirmOptions, boolean>(ConfirmDialog, {
      data: { message, ...options },
      autoFocus: 'dialog',
    });
    return firstValueFrom(ref.afterClosed()).then((r) => r === true);
  }

  /** Resuelve el texto escrito (sin espacios a los lados) o `null` al cancelar. */
  prompt(options: PromptOptions): Promise<string | null> {
    const ref = this.dialog.open<PromptDialog, PromptOptions, string | null>(PromptDialog, {
      data: options,
    });
    return firstValueFrom(ref.afterClosed()).then((r) => r ?? null);
  }
}
