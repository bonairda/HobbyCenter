import { Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { importDeckText } from '../../api/fn/decks-controller/import-deck-text';
import { DeckImportView } from '../../api/models/deck-import-view';
import { problemCode } from '../../core/errors/problem';

/** Pegar la lista de un mazo; al acabar dice qué líneas no se han encontrado. Cierra con `true` si añade algo. */
@Component({
  selector: 'hc-deck-import-dialog',
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('decks.paste') }}</h2>
      <mat-dialog-content>
        @if (error(); as code) {
          <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
        }
        @if (result(); as r) {
          <p role="status">{{ t('decks.pasted', { count: r.added }) }}</p>
          @if (r.unknown.length) {
            <p>{{ t('decks.unknown') }}</p>
            <ul>
              @for (l of r.unknown; track $index) {
                <li>{{ l }}</li>
              }
            </ul>
          }
        } @else {
          <p>{{ t('decks.pasteText') }}</p>
          <mat-form-field class="full">
            <mat-label>{{ t('decks.list') }}</mat-label>
            <textarea
              matInput
              rows="10"
              maxlength="20000"
              #text
              [value]="written()"
              (input)="written.set(text.value)"
              cdkFocusInitial
            ></textarea>
          </mat-form-field>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        @if (result(); as r) {
          <button mat-flat-button [mat-dialog-close]="r.added > 0">{{ t('common.close') }}</button>
        } @else {
          <button mat-button mat-dialog-close>{{ t('common.cancel') }}</button>
          <button mat-flat-button [disabled]="busy() || !written().trim()" (click)="send()">
            {{ t('decks.addAll') }}
          </button>
        }
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .full {
      width: 100%;
    }
    ul {
      padding-left: 20px;
      overflow-wrap: anywhere;
    }
  `,
})
export class DeckImportDialog {
  private readonly api = inject(Api);
  private readonly id = inject<string>(MAT_DIALOG_DATA);
  private readonly ref = inject<MatDialogRef<DeckImportDialog, boolean>>(MatDialogRef);
  protected readonly written = signal('');
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly result = signal<DeckImportView | null>(null);

  protected async send(): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      const r = await this.api.invoke(importDeckText, {
        id: this.id,
        body: { text: this.written() },
      });
      if (r.unknown.length) this.result.set(r);
      else this.ref.close(true);
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.busy.set(false);
    }
  }
}
