import { Component, computed, input, output, signal } from '@angular/core';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';

export interface FacetOption {
  value: string;
  label: string;
  count: number | null;
  /** De ellos, los que tengo (en una expansión). */
  owned?: number;
}

/** Opciones que se enseñan a la vez en la lista: el resto aparece al escribir. */
const SHOWN = 100;

/**
 * Filtro de una lista larga de valores (ediciones, ilustradores, Pokémon…; ADR-139): se
 * escribe para buscar y lo elegido queda como fichas que se pueden quitar.
 */
@Component({
  selector: 'hc-facet-select',
  imports: [
    MatAutocompleteModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    TranslocoDirective,
  ],
  template: `
    <span class="hc-filter-title" [class.on]="!!selected().length">{{ label() }}</span>
    <mat-form-field class="full" subscriptSizing="dynamic" *transloco="let t">
      <mat-chip-grid #grid>
        @for (v of selected(); track v) {
          <mat-chip-row (removed)="remove(v)">
            {{ labelOf(v) }}
            <button matChipRemove [attr.aria-label]="t('common.delete') + ' ' + labelOf(v)">
              <mat-icon>cancel</mat-icon>
            </button>
          </mat-chip-row>
        }
        <input
          #box
          [placeholder]="t('catalog.searchValues')"
          [attr.aria-label]="label()"
          [matChipInputFor]="grid"
          [matAutocomplete]="auto"
          [value]="query()"
          (input)="query.set(box.value)"
        />
      </mat-chip-grid>
      <mat-autocomplete
        #auto
        (optionSelected)="add($event.option.value); box.value = ''; query.set('')"
      >
        @for (o of shown(); track o.value) {
          <mat-option [value]="o.value">
            {{ o.label }}
            @if (o.count !== null) {
              <span class="count">{{
                o.owned === undefined ? o.count : o.owned + '/' + o.count
              }}</span>
            }
          </mat-option>
        }
      </mat-autocomplete>
    </mat-form-field>
  `,
  styles: `
    .full {
      width: 100%;
      margin-bottom: 20px;
    }
    .count {
      margin-left: 6px;
      font: var(--mat-sys-label-small);
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class FacetSelect {
  readonly label = input.required<string>();
  readonly options = input.required<FacetOption[]>();
  readonly selected = input<string[]>([]);
  readonly selectedChange = output<string[]>();

  protected readonly query = signal('');

  /** Lo que coincide con lo escrito (sin tildes ni mayúsculas) y aún no está elegido. */
  protected readonly shown = computed(() =>
    matchingOptions(this.options(), this.selected(), this.query()),
  );

  protected labelOf(value: string): string {
    return this.options().find((o) => o.value === value)?.label ?? value;
  }

  protected add(value: string): void {
    if (!this.selected().includes(value)) {
      this.selectedChange.emit([...this.selected(), value]);
    }
  }

  protected remove(value: string): void {
    this.selectedChange.emit(this.selected().filter((v) => v !== value));
  }
}

/**
 * Las opciones que coinciden con lo escrito (sin tildes ni mayúsculas) y aún no elegidas. Si no caben
 * todas, primero las que empiezan por lo escrito y, sin escribir nada, las que más items tienen.
 */
export function matchingOptions(
  options: FacetOption[],
  selected: string[],
  query: string,
): FacetOption[] {
  const q = normalize(query);
  const chosen = new Set(selected);
  const found = options.filter(
    (o) => !chosen.has(o.value) && (!q || normalize(o.label).includes(q)),
  );
  if (found.length <= SHOWN) return found;
  const place = (o: FacetOption) =>
    q ? (normalize(o.label).startsWith(q) ? 0 : 1) : -(o.count ?? 0);
  return found.sort((a, b) => place(a) - place(b)).slice(0, SHOWN);
}

/** Uno para todas las comparaciones: `localeCompare` prepara el suyo en cada una. */
const byText = new Intl.Collator();

/**
 * Opciones de una lista abierta a partir de sus facetas (y lo ya elegido, aunque ya no
 * tenga items): los años de mayor a menor, las demás cifras de menor a mayor y el resto por orden alfabético.
 */
export function openOptions(
  facet: Record<string, number>,
  selected: string[],
  newestFirst = false,
): FacetOption[] {
  const values = [...new Set([...Object.keys(facet), ...selected])];
  const numeric = values.every((v) => /^-?\d+$/.test(v));
  const way = newestFirst ? -1 : 1;
  values.sort((a, b) => (numeric ? way * (Number(a) - Number(b)) : byText.compare(a, b)));
  return values.map((v) => ({ value: v, label: v, count: facet[v] ?? 0 }));
}

function normalize(s: string): string {
  return s.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().trim();
}
