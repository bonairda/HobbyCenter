import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { Component, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { autocompleteItems } from '../../api/fn/items-controller/autocomplete-items';
import { createItemRelation } from '../../api/fn/admin-items-controller/create-item-relation';
import { deleteItemRelation } from '../../api/fn/admin-items-controller/delete-item-relation';
import { CreateRelationRequest } from '../../api/models/create-relation-request';
import { ItemRelationView } from '../../api/models/item-relation-view';
import { ItemSuggestionView } from '../../api/models/item-suggestion-view';
import { problemKey } from '../../core/errors/problem';
import { Dialogs } from '../../shared/dialogs';

type RelationType = CreateRelationRequest['type'];
const TYPES: RelationType[] = [
  'PART_OF',
  'EXPANSION_OF',
  'SEQUEL_OF',
  'VARIANT_OF',
  'CONTAINS',
  'ADAPTATION_OF',
  'SIDE_STORY_OF',
];

/**
 * Gestión de relaciones de un item (con {@code content.item.write}): añadir una relación
 * con otro item del mismo hobby buscándolo por título y quitar las existentes.
 */
@Component({
  selector: 'hc-item-relations-editor',
  imports: [
    FormsModule,
    MatAutocompleteModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <section class="editor" *transloco="let t">
      <h3>{{ t('relations.editor.title') }}</h3>
      @if (relations().length) {
        <ul>
          @for (r of relations(); track r.id) {
            <li>
              <span
                >{{ t('relations.' + r.direction + '.' + r.type) }}
                <strong>{{ r.item.title }}</strong></span
              >
              <button
                mat-icon-button
                (click)="remove(r)"
                [attr.aria-label]="t('relations.editor.remove')"
              >
                <mat-icon>delete</mat-icon>
              </button>
            </li>
          }
        </ul>
      }
      <form class="add" (submit)="$event.preventDefault(); add()">
        <mat-form-field subscriptSizing="dynamic">
          <mat-label>{{ t('relations.editor.type') }}</mat-label>
          <mat-select name="type" [(ngModel)]="type">
            @for (ty of types; track ty) {
              <mat-option [value]="ty">{{ t('relations.OUTGOING.' + ty) }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <mat-form-field subscriptSizing="dynamic" class="grow">
          <mat-label>{{ t('relations.editor.target') }}</mat-label>
          <input
            matInput
            name="q"
            [(ngModel)]="query"
            (ngModelChange)="search($event)"
            [matAutocomplete]="auto"
          />
          <mat-autocomplete
            #auto="matAutocomplete"
            (optionSelected)="target.set($event.option.value)"
            [displayWith]="display"
          >
            @for (s of suggestions(); track s.id) {
              <mat-option [value]="s"
                >{{ s.title }}
                <span class="muted">· {{ s.contentTypeName || s.contentType }}</span></mat-option
              >
            }
          </mat-autocomplete>
        </mat-form-field>
        <button mat-flat-button type="submit" [disabled]="!target()">
          {{ t('relations.editor.add') }}
        </button>
      </form>
    </section>
  `,
  styles: `
    .editor {
      margin: 8px 0 16px;
      padding: 12px 16px;
      border: 1px dashed var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      h3 {
        margin: 0 0 8px;
        font: var(--mat-sys-title-small);
      }
      ul {
        list-style: none;
        padding: 0;
        margin: 0 0 8px;
      }
      li {
        display: flex;
        align-items: center;
        justify-content: space-between;
      }
    }
    .add {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      align-items: center;
    }
    .grow {
      flex: 1 1 220px;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class ItemRelationsEditor {
  private readonly api = inject(Api);
  private readonly sections = inject(HobbySections);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);
  readonly itemId = input.required<string>();
  readonly hobby = input<string>();
  readonly relations = input<ItemRelationView[]>([]);
  /** Se emite tras añadir o quitar, para recargar la ficha. */
  readonly changed = output<void>();
  protected readonly types = TYPES;
  protected readonly suggestions = signal<ItemSuggestionView[]>([]);
  protected readonly target = signal<ItemSuggestionView | null>(null);
  protected type: RelationType = 'PART_OF';
  protected query: string | ItemSuggestionView = '';
  private searchSeq = 0;

  protected display = (s: ItemSuggestionView | string | null): string =>
    typeof s === 'string' ? s : (s?.title ?? '');

  protected search(value: string | ItemSuggestionView): void {
    if (typeof value !== 'string') return;
    this.target.set(null);
    if (value.trim().length < 2) {
      this.suggestions.set([]);
      return;
    }
    const seq = ++this.searchSeq;
    this.api
      .invoke(autocompleteItems, {
        q: value.trim(),
        hobby: this.hobby(),
        section: this.sections.current(this.hobby() ?? '')?.code,
        limit: 8,
      })
      .then((s) => {
        if (seq === this.searchSeq) this.suggestions.set(s.filter((x) => x.id !== this.itemId()));
      })
      .catch(() => undefined);
  }

  protected add(): void {
    const target = this.target();
    if (!target) return;
    this.api
      .invoke(createItemRelation, {
        id: this.itemId(),
        body: { targetId: target.id, type: this.type },
      })
      .then(() => {
        this.query = '';
        this.target.set(null);
        this.suggestions.set([]);
        this.changed.emit();
      })
      .catch((e) =>
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 }),
      );
  }

  protected async remove(r: ItemRelationView): Promise<void> {
    if (
      !(await this.dialogs.confirm(
        this.i18n.translate('relations.editor.removeConfirm', { title: r.item.title }),
        { danger: true },
      ))
    )
      return;
    this.api
      .invoke(deleteItemRelation, { id: r.id })
      .then(() => this.changed.emit())
      .catch((e) =>
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 }),
      );
  }
}
