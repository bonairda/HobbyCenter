import { Component, input } from '@angular/core';
import { MatBadgeModule } from '@angular/material/badge';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';
import { FilterEntry, ItemFiltering } from './item-filtering';
import { ItemFilters } from './item-filters';
import { ReleaseWhen } from './release-when';
import { EmptyState } from './states';

/**
 * Buscador, orden y filtros del catálogo alrededor de una expansión o una lista (ADR-348): a la
 * izquierda en el ordenador, tras su botón en el móvil. Dentro va lo que se ve.
 */
@Component({
  selector: 'hc-list-filters',
  imports: [
    EmptyState,
    ItemFilters,
    MatBadgeModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    ReleaseWhen,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @let s = state();
      <div class="bar">
        <mat-form-field class="search" subscriptSizing="dynamic">
          <mat-label>{{ t('lists.search') }}</mat-label>
          <mat-icon matPrefix>search</mat-icon>
          <input matInput [value]="s.q()" (input)="s.q.set($any($event.target).value)" />
        </mat-form-field>
        @if (s.attributes().length) {
          <button
            mat-icon-button
            type="button"
            class="filters-toggle"
            [attr.aria-expanded]="s.open()"
            [attr.aria-label]="t('catalog.filters') + (s.active() ? ' (' + s.active() + ')' : '')"
            (click)="s.open.set(!s.open())"
          >
            <mat-icon
              aria-hidden="true"
              [matBadge]="s.active()"
              [matBadgeHidden]="!s.active()"
              matBadgeSize="small"
              >tune</mat-icon
            >
          </button>
        }
        <mat-form-field class="sort" subscriptSizing="dynamic">
          <mat-label>{{ t('catalog.sort') }}</mat-label>
          <mat-select [value]="s.sort()" (selectionChange)="s.sort.set($event.value)">
            <mat-option value="">{{ t('lists.sortOwn') }}</mat-option>
            <mat-option value="title">{{ t('catalog.sortTitle') }}</mat-option>
            @if (s.dated()) {
              <mat-option value="releaseDate,desc">{{ t('catalog.sortNewest') }}</mat-option>
            }
            @if (s.hasPrices()) {
              <mat-option value="price,desc">{{ t('catalog.sortPrice') }}</mat-option>
              <mat-option value="price,asc">{{ t('catalog.sortPriceAsc') }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        @if (s.dated()) {
          <hc-release-when [when]="s.when()" (changed)="s.when.set($event)" />
        }
      </div>
      <div class="layout" [class.wide]="!s.attributes().length">
        @if (s.attributes().length) {
          <aside class="filters" [class.open]="s.open()">
            <hc-item-filters
              [attributes]="s.attributes()"
              [filters]="s.filters()"
              [facets]="s.facets()"
              [bounds]="s.bounds()"
              [owned]="s.owned()"
              [(all)]="s.allFilters"
              (changed)="s.set($event.key, $event.value)"
            />
            @if (s.narrowed()) {
              <button mat-button type="button" (click)="s.clear()">
                <mat-icon>filter_alt_off</mat-icon>{{ t('catalog.clear') }}
              </button>
            }
          </aside>
        }
        <div class="results">
          @if (s.narrowed() && !s.shown().length) {
            <hc-empty-state
              icon="search_off"
              [title]="t('catalog.emptyTitle')"
              [text]="t('catalog.empty')"
            />
          }
          <ng-content />
        </div>
      </div>
    </ng-container>
  `,
  styles: `
    .bar {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 12px;
      margin: 16px 0;
    }
    .search {
      flex: 1 1 280px;
    }
    .sort {
      width: 200px;
    }
    .filters-toggle {
      display: none;
    }
    .layout {
      display: grid;
      grid-template-columns: 260px minmax(0, 1fr);
      gap: 24px;
      align-items: start;
      &.wide {
        grid-template-columns: minmax(0, 1fr);
      }
    }
    @media (max-width: 767.98px) {
      .bar {
        gap: 10px;
        margin: 12px 0;
      }
      .bar .filters-toggle {
        display: inline-flex;
      }
      .layout {
        grid-template-columns: minmax(0, 1fr);
        gap: 12px;
      }
      .filters:not(.open) {
        display: none;
      }
      .filters.open {
        padding: 16px 16px 8px;
        border-radius: var(--hc-radius);
        background: var(--mat-sys-surface-container-low);
        border: 1px solid var(--mat-sys-outline-variant);
      }
    }
    @media (max-width: 599px) {
      .bar .sort {
        flex: 1 1 160px;
        width: auto;
      }
    }
  `,
})
export class ListFilters {
  readonly state = input.required<ItemFiltering<FilterEntry>>();
}
