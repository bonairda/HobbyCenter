import { Component, computed, input, model, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';
import { AttributeView } from '../api/models/attribute-view';
import { FacetOption, FacetSelect, openOptions } from './facet-select';

/** Valor de un filtro: opciones elegidas, texto o rango. */
export interface FilterValue {
  values?: string[];
  text?: string;
  min?: string;
  max?: string;
}

export type Filters = Record<string, FilterValue>;
/** Recuento por atributo y valor. */
export type Facets = Record<string, Record<string, number>>;
export type Bounds = Record<string, { min: number; max: number }>;

export function isSet(f: FilterValue | undefined): boolean {
  return !!(f?.values?.length || f?.text?.trim() || f?.min || f?.max);
}

/** Los atributos que se pueden filtrar en pantalla. */
export function isFilterable(a: AttributeView): boolean {
  return a.filterable && a.type !== 'URL' && a.type !== 'ITEM_REF';
}

/**
 * Filtros orgánicos: solo las opciones que tiene algún item de lo que se ve (y las ya elegidas, para
 * poder quitarlas). Sin facetas se muestran todas. Una lista abierta (sin opciones en el schema) toma
 * sus valores de las facetas.
 */
export function optionsOf(attr: AttributeView, filters: Filters, facets: Facets): FacetOption[] {
  const selected = filters[attr.key]?.values ?? [];
  const facet = facets[attr.key];
  if (!attr.options.length) return facet ? openOptions(facet, selected, attr.key === 'year') : [];
  return attr.options
    .map((o) => ({ value: o.value, label: o.label, count: facet ? (facet[o.value] ?? 0) : null }))
    .filter((o) => !facet || (o.count ?? 0) > 0 || selected.includes(o.value));
}

/** Los que sirven con lo que se está viendo: sin ningún valor, el filtro no se enseña. */
export function usableFilters(
  attributes: AttributeView[],
  filters: Filters,
  facets: Facets,
  bounds: Bounds,
): AttributeView[] {
  return attributes.filter((a) => {
    if (isSet(filters[a.key])) return true;
    if (a.type === 'ENUM' || a.type === 'MULTI_ENUM') {
      return optionsOf(a, filters, facets).length > 0;
    }
    if (a.type === 'INTEGER' || a.type === 'DECIMAL' || a.type === 'MONEY') {
      const b = bounds[a.key];
      // Con un solo valor posible no hay nada que elegir; sin facetas todavía no se sabe
      return !Object.keys(facets).length || (!!b && b.min !== b.max);
    }
    return true;
  });
}

/** Filtros que se ven sin desplegar el resto (y los que estén puestos). */
const FIRST = 7;
/** Más opciones que esto y el filtro pasa a ser un campo donde se escribe (ADR-139). */
const CHIPS = 12;

/** Los filtros de los atributos: los mismos en el catálogo, una expansión y una lista (ADR-348). */
@Component({
  selector: 'hc-item-filters',
  imports: [
    FacetSelect,
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @for (attr of shown(); track attr.key) {
        @let f = filters()[attr.key] ?? {};
        @switch (attr.type) {
          @case ('BOOLEAN') {
            <mat-form-field class="full">
              <mat-label>{{ attr.label }}</mat-label>
              <mat-select
                [value]="f.values?.[0] ?? null"
                (selectionChange)="set(attr.key, { values: $event.value ? [$event.value] : [] })"
              >
                <mat-option [value]="null">{{ t('catalog.any') }}</mat-option>
                @if (count(attr.key, 'true') !== 0) {
                  <mat-option value="true"
                    >{{ t('common.yes') }}{{ suffix(attr.key, 'true') }}</mat-option
                  >
                }
                @if (count(attr.key, 'false') !== 0) {
                  <mat-option value="false"
                    >{{ t('common.no') }}{{ suffix(attr.key, 'false') }}</mat-option
                  >
                }
              </mat-select>
            </mat-form-field>
          }
          @case ('STRING') {
            <mat-form-field class="full">
              <mat-label>{{ attr.label }}</mat-label>
              <input
                matInput
                [value]="f.text ?? ''"
                (input)="set(attr.key, { text: $any($event.target).value }, true)"
              />
            </mat-form-field>
          }
          @case ('TEXT') {
            <mat-form-field class="full">
              <mat-label>{{ attr.label }}</mat-label>
              <input
                matInput
                [value]="f.text ?? ''"
                (input)="set(attr.key, { text: $any($event.target).value }, true)"
              />
            </mat-form-field>
          }
          @default {
            @if (attr.type === 'ENUM' || attr.type === 'MULTI_ENUM') {
              @let options = optionsOf(attr);
              @if (options.length > CHIPS) {
                <!-- Lista larga (ediciones, ilustradores…): se busca escribiendo (ADR-139) -->
                <hc-facet-select
                  [label]="attr.label"
                  [options]="options"
                  [selected]="f.values ?? []"
                  (selectedChange)="set(attr.key, { values: $event })"
                />
              } @else if (options.length) {
                <div class="filter">
                  <span class="hc-filter-title" [class.on]="!!f.values?.length">{{
                    attr.label
                  }}</span>
                  <mat-chip-listbox
                    multiple
                    [attr.aria-label]="attr.label"
                    [value]="f.values ?? []"
                    (change)="set(attr.key, { values: $event.value })"
                  >
                    @for (o of options; track o.value) {
                      <mat-chip-option [value]="o.value" [class.zero]="o.count === 0">
                        {{ o.label }}
                        @if (o.count !== null) {
                          <span class="facet">{{
                            o.owned === undefined ? o.count : o.owned + '/' + o.count
                          }}</span>
                        }
                      </mat-chip-option>
                    }
                  </mat-chip-listbox>
                </div>
              }
            } @else {
              <div class="filter">
                <span class="hc-filter-title" [class.on]="!!(f.min || f.max)"
                  >{{ attr.label }}{{ attr.type === 'MONEY' ? ' (€)' : '' }}</span
                >
                <div class="range">
                  <mat-form-field>
                    <mat-label>{{ t('catalog.min') }}</mat-label>
                    <input
                      matInput
                      [type]="attr.type === 'DATE' ? 'date' : 'number'"
                      [value]="f.min ?? ''"
                      [placeholder]="boundOf(attr, 'min')"
                      (change)="set(attr.key, { min: $any($event.target).value, max: f.max })"
                    />
                  </mat-form-field>
                  <mat-form-field>
                    <mat-label>{{ t('catalog.max') }}</mat-label>
                    <input
                      matInput
                      [type]="attr.type === 'DATE' ? 'date' : 'number'"
                      [value]="f.max ?? ''"
                      [placeholder]="boundOf(attr, 'max')"
                      (change)="set(attr.key, { min: f.min, max: $any($event.target).value })"
                    />
                  </mat-form-field>
                </div>
              </div>
            }
          }
        }
      }
      @if (collapsible()) {
        <button
          mat-button
          class="more-filters"
          [attr.aria-expanded]="all()"
          (click)="all.set(!all())"
        >
          <mat-icon>{{ all() ? 'expand_less' : 'expand_more' }}</mat-icon>{{
            all()
              ? t('catalog.fewerFilters')
              : t('catalog.moreFilters', { count: usable().length - shown().length })
          }}
        </button>
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: contents;
    }
    .full {
      width: 100%;
    }
    .filter {
      margin-bottom: 20px;
    }
    @media (max-width: 767.98px) {
      .filter mat-chip-listbox {
        --mat-chip-container-height: 32px;
      }
    }
    .range {
      display: flex;
      gap: 8px;
      mat-form-field {
        flex: 1;
        min-width: 0;
      }
    }
    .facet {
      margin-left: 6px;
      font: var(--mat-sys-label-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .zero {
      opacity: 0.55;
    }
  `,
})
export class ItemFilters {
  readonly attributes = input.required<AttributeView[]>();
  readonly filters = input.required<Filters>();
  readonly facets = input<Facets>({});
  readonly bounds = input<Bounds>({});
  /** De cada valor, cuántos tengo (en una expansión que se colecciona). */
  readonly owned = input<Facets | null>(null);
  /** Están desplegados todos. */
  readonly all = model(false);
  /** @param typing se está escribiendo: conviene esperar a que acabe */
  readonly changed = output<{ key: string; value: FilterValue; typing: boolean }>();

  protected readonly CHIPS = CHIPS;
  protected readonly usable = computed(() =>
    usableFilters(this.attributes(), this.filters(), this.facets(), this.bounds()),
  );
  /** Por uno o dos no compensa plegar. */
  protected readonly collapsible = computed(() => this.usable().length > FIRST + 2);
  protected readonly shown = computed(() =>
    this.all() || !this.collapsible()
      ? this.usable()
      : this.usable().filter((a, i) => i < FIRST || isSet(this.filters()[a.key])),
  );

  protected set(key: string, value: FilterValue, typing = false): void {
    this.changed.emit({ key, value, typing });
  }

  protected optionsOf(attr: AttributeView): FacetOption[] {
    const options = optionsOf(attr, this.filters(), this.facets());
    const owned = this.owned()?.[attr.key];
    return owned ? options.map((o) => ({ ...o, owned: owned[o.value] ?? 0 })) : options;
  }

  /** Items con ese valor según lo que se ve (null si no hay facetas). */
  protected count(key: string, value: string): number | null {
    const f = this.facets()[key];
    return f ? (f[value] ?? 0) : null;
  }

  protected suffix(key: string, value: string): string {
    const n = this.count(key, value);
    return n === null ? '' : ` (${n})`;
  }

  /** Lo menor o mayor que hay, como pista en el campo vacío. */
  protected boundOf(attr: AttributeView, side: 'min' | 'max'): string {
    const b = this.bounds()[attr.key]?.[side];
    if (b === undefined) return '';
    const value = attr.type === 'MONEY' ? b / 100 : b;
    return String(side === 'min' ? Math.floor(value) : Math.ceil(value));
  }
}
