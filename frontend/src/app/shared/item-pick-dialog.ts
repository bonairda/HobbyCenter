import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../api/api';
import { autocompleteItems } from '../api/fn/items-controller/autocomplete-items';
import { ItemSuggestionView } from '../api/models/item-suggestion-view';

/** Elegir un item de un hobby buscándolo por título. Devuelve el item o null. */
@Component({
  selector: 'hc-item-pick-dialog',
  imports: [
    FormsModule,
    MatAutocompleteModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ data.title }}</h2>
      <mat-dialog-content class="content">
        <mat-form-field>
          <mat-label>{{ t('relations.editor.target') }}</mat-label>
          <input
            matInput
            name="q"
            [(ngModel)]="query"
            (ngModelChange)="search($event)"
            [matAutocomplete]="auto"
            cdkFocusInitial
          />
          <mat-autocomplete
            #auto="matAutocomplete"
            (optionSelected)="picked.set($event.option.value)"
            [displayWith]="display"
          >
            @for (s of suggestions(); track s.id) {
              <mat-option [value]="s"
                >{{ s.title }}
                @if (s.detail) {
                  <small> · {{ s.detail }}</small>
                }
              </mat-option>
            }
          </mat-autocomplete>
        </mat-form-field>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button [mat-dialog-close]="null">{{ t('common.cancel') }}</button>
        <button mat-flat-button [disabled]="!picked()" (click)="ref.close(picked())">
          {{ t('common.accept') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .content {
      min-width: min(380px, 75vw);
      display: flex;
      flex-direction: column;
    }
  `,
})
export class ItemPickDialog {
  private readonly api = inject(Api);
  protected readonly ref = inject(MatDialogRef<ItemPickDialog, ItemSuggestionView | null>);
  protected readonly data = inject<{ title: string; hobby?: string; section?: string }>(
    MAT_DIALOG_DATA,
  );
  protected readonly suggestions = signal<ItemSuggestionView[]>([]);
  protected readonly picked = signal<ItemSuggestionView | null>(null);
  protected query: string | ItemSuggestionView = '';
  private seq = 0;

  protected display = (s: ItemSuggestionView | string | null): string =>
    typeof s === 'string' ? s : (s?.title ?? '');

  protected search(value: string | ItemSuggestionView): void {
    if (typeof value !== 'string') return;
    this.picked.set(null);
    if (value.trim().length < 2) {
      this.suggestions.set([]);
      return;
    }
    const n = ++this.seq;
    this.api
      .invoke(autocompleteItems, {
        q: value.trim(),
        hobby: this.data.hobby,
        section: this.data.section,
        limit: 8,
      })
      .then((s) => {
        if (n === this.seq) this.suggestions.set(s);
      })
      .catch(() => undefined);
  }
}
