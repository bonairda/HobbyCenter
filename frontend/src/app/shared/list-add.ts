import { SmallImage } from './small-image';
import { Component, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  MatAutocompleteModule,
  MatAutocompleteSelectedEvent,
} from '@angular/material/autocomplete';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../api/api';
import { autocompleteItems } from '../api/fn/items-controller/autocomplete-items';
import { addListItem } from '../api/fn/lists-controller/add-list-item';
import { ItemSuggestionView } from '../api/models/item-suggestion-view';
import { problemKey } from '../core/errors/problem';

/** Buscar algo por su nombre y añadirlo a la lista que se está viendo (ADR-180). */
@Component({
  selector: 'hc-list-add',
  imports: [
    SmallImage,
    FormsModule,
    MatAutocompleteModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <mat-form-field *transloco="let t" subscriptSizing="dynamic" class="hc-search">
      <mat-label>{{ t('lists.addSearch') }}</mat-label>
      <mat-icon matPrefix>add</mat-icon>
      <input
        matInput
        name="add"
        autocomplete="off"
        [ngModel]="query()"
        (ngModelChange)="search($event)"
        [matAutocomplete]="auto"
      />
      <mat-autocomplete #auto="matAutocomplete" (optionSelected)="add($event)" [displayWith]="none">
        @for (s of options(); track s.id) {
          <mat-option [value]="s" [disabled]="has().includes(s.id)">
            <span class="option">
              @if (s.coverUrl) {
                <img [src]="s.coverUrl | smallImage" alt="" />
              }
              <span
                >{{ s.title }}
                <small>{{
                  has().includes(s.id)
                    ? t('lists.alreadyIn')
                    : [s.contentTypeName, s.detail].filter(present).join(' · ')
                }}</small></span
              >
            </span>
          </mat-option>
        }
      </mat-autocomplete>
    </mat-form-field>
  `,
  styles: `
    :host {
      display: block;
      margin: 16px 0;
    }
    mat-form-field {
      width: min(560px, 100%);
    }
    .option {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 4px 0;
      small {
        display: block;
        color: var(--mat-sys-on-surface-variant);
      }
    }
    img {
      width: 32px;
      height: 44px;
      object-fit: contain;
      border-radius: var(--hc-radius-sm);
    }
  `,
})
export class ListAdd {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  readonly listId = input.required<string>();
  readonly hobby = input<string>();
  /** Lo que ya está en la lista. */
  readonly has = input<string[]>([]);
  readonly added = output<void>();
  protected readonly query = signal('');
  protected readonly options = signal<ItemSuggestionView[]>([]);
  private timer: ReturnType<typeof setTimeout> | undefined;

  protected readonly none = () => '';
  protected readonly present = (x: string | undefined) => !!x;

  protected search(value: string | ItemSuggestionView): void {
    if (typeof value !== 'string') return;
    this.query.set(value);
    clearTimeout(this.timer);
    const q = value.trim();
    if (q.length < 2) {
      this.options.set([]);
      return;
    }
    this.timer = setTimeout(
      () =>
        this.api
          .invoke(autocompleteItems, { q, hobby: this.hobby(), limit: 10 })
          .then((s) => {
            if (this.query().trim() === q) this.options.set(s);
          })
          .catch(() => this.options.set([])),
      200,
    );
  }

  protected add(event: MatAutocompleteSelectedEvent): void {
    const item = event.option.value as ItemSuggestionView;
    this.query.set('');
    this.options.set([]);
    this.api
      .invoke(addListItem, { id: this.listId(), itemId: item.id, body: {} })
      .then(() => {
        this.snack.open(this.i18n.translate('lists.addedOne', { title: item.title }), undefined, {
          duration: 2500,
        });
        this.added.emit();
      })
      .catch((e) =>
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 }),
      );
  }
}
