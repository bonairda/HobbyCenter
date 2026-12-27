import { saveFile } from '../../shared/files';
import { pageTop } from '../../shared/page-top';
import {
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  input,
  output,
  signal,
  untracked,
} from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatPaginatorIntl, MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSortModule, Sort } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { PaginatorIntl } from '../../core/i18n/paginator-intl';
import { LanguageService } from '../../core/i18n/language.service';

/** Una columna de la tabla del panel (ADR-088). */
export interface AdminColumn<T> {
  key: string;
  /** Clave de texto de la cabecera. */
  label: string;
  /** Se puede ordenar por ella (la clave es el campo que entiende la API). */
  sortable?: boolean;
  value: (row: T) => string | number | null | undefined;
  /** Cómo se pinta: texto, fecha, etiqueta de estado (clase = valor) o monoespaciado. */
  kind?: 'text' | 'date' | 'chip' | 'mono';
  /** Clave de texto para traducir el valor de una etiqueta (se le añade el valor). */
  chipLabel?: string;
  /** Enlace de la celda. */
  link?: (row: T) => string | unknown[] | null;
  /** No se puede ocultar. */
  fixed?: boolean;
}

/** Una acción sobre las filas marcadas. */
export interface AdminAction {
  key: string;
  label: string;
  icon: string;
  danger?: boolean;
}

/**
 * Tabla común del panel (ADR-088): ordenar por columna, columnas a elegir (se recuerdan en este
 * navegador), selección múltiple con barra de acciones, paginación y exportar a CSV. El estado
 * (página, orden, filtros) lo lleva la pantalla en la URL.
 */
@Component({
  selector: 'hc-admin-table',
  imports: [
    DatePipe,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatIconModule,
    MatMenuModule,
    MatPaginatorModule,
    MatProgressBarModule,
    MatSortModule,
    MatTableModule,
    TranslocoDirective,
  ],
  providers: [{ provide: MatPaginatorIntl, useClass: PaginatorIntl }],
  template: `
    <ng-container *transloco="let t">
      <div class="toolbar">
        @if (selected().size) {
          <div class="bulk" role="region" [attr.aria-label]="t('admin.table.bulk')">
            <strong>{{ t('admin.table.selected', { count: selected().size }) }}</strong>
            @for (a of actions(); track a.key) {
              <button
                mat-stroked-button
                type="button"
                [class.danger]="a.danger"
                (click)="act(a)"
                [disabled]="busy()"
              >
                <mat-icon>{{ a.icon }}</mat-icon>{{ t(a.label) }}
              </button>
            }
            <button mat-button type="button" (click)="clear()">{{ t('admin.table.clear') }}</button>
          </div>
        } @else {
          <span class="count">{{ t('admin.table.count', { count: total() }) }}</span>
        }
        <span class="spacer"></span>
        <button mat-button type="button" [matMenuTriggerFor]="cols">
          <mat-icon>view_column</mat-icon>{{ t('admin.table.columns') }}
        </button>
        <mat-menu #cols="matMenu">
          @for (c of columns(); track c.key) {
            @if (!c.fixed) {
              <div mat-menu-item (click)="$event.stopPropagation()">
                <mat-checkbox [checked]="!hidden().has(c.key)" (change)="toggleColumn(c.key)">{{
                  t(c.label)
                }}</mat-checkbox>
              </div>
            }
          }
        </mat-menu>
        @if (fetchAll()) {
          <button mat-button type="button" (click)="exportCsv()" [disabled]="exporting()">
            <mat-icon>download</mat-icon>{{ t('admin.table.export') }}
          </button>
        }
      </div>
      @if (loading() || exporting()) {
        <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
      }
      <div class="wrap">
        <table
          mat-table
          [dataSource]="rows()"
          matSort
          [matSortActive]="sortField()"
          [matSortDirection]="sortDir()"
          (matSortChange)="onSort($event)"
        >
          @if (actions().length) {
            <ng-container matColumnDef="select">
              <th mat-header-cell *matHeaderCellDef class="check">
                <mat-checkbox
                  [checked]="allSelected()"
                  [indeterminate]="selected().size > 0 && !allSelected()"
                  (change)="toggleAll($event.checked)"
                  [aria-label]="t('admin.table.selectPage')"
                />
              </th>
              <td mat-cell *matCellDef="let row" class="check" (click)="$event.stopPropagation()">
                <mat-checkbox
                  [checked]="selected().has(idOf(row))"
                  (change)="toggle(row, $event.checked)"
                  [aria-label]="t('admin.table.selectRow', { name: rowName()(row) })"
                />
              </td>
            </ng-container>
          }
          @for (c of columns(); track c.key) {
            <ng-container [matColumnDef]="c.key">
              @if (c.sortable) {
                <th mat-header-cell *matHeaderCellDef [mat-sort-header]="c.key">
                  {{ t(c.label) }}
                </th>
              } @else {
                <th mat-header-cell *matHeaderCellDef>{{ t(c.label) }}</th>
              }
              <td mat-cell *matCellDef="let row">
                @let v = c.value(row);
                @let href = c.link ? c.link(row) : null;
                @switch (c.kind) {
                  @case ('date') {
                    {{ v ? (v | date: 'short' : undefined : language.current()) : '—' }}
                  }
                  @case ('chip') {
                    <span class="chip" [class]="'chip ' + v">{{
                      c.chipLabel ? t(c.chipLabel + v) : v
                    }}</span>
                  }
                  @default {
                    @if (href) {
                      <a
                        [routerLink]="href"
                        (click)="$event.stopPropagation()"
                        [class.mono]="c.kind === 'mono'"
                        >{{ v ?? '—' }}</a
                      >
                    } @else {
                      <span [class.mono]="c.kind === 'mono'">{{ v ?? '—' }}</span>
                    }
                  }
                }
              </td>
            </ng-container>
          }
          <tr mat-header-row *matHeaderRowDef="shown(); sticky: true"></tr>
          <tr
            mat-row
            *matRowDef="let row; columns: shown()"
            [class.clickable]="clickable()"
            [class.marked]="selected().has(idOf(row))"
            (click)="clickable() && rowClick.emit(row)"
          ></tr>
          <tr class="mat-mdc-row" *matNoDataRow>
            <td class="mat-mdc-cell empty" [attr.colspan]="shown().length">
              {{ loading() ? '' : t('admin.table.empty') }}
            </td>
          </tr>
        </table>
      </div>
      <mat-paginator
        [length]="total()"
        [pageIndex]="page()"
        [pageSize]="size()"
        [hidePageSize]="true"
        (page)="onPage($event)"
      />
    </ng-container>
  `,
  styles: `
    .toolbar {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;
      min-height: 48px;
    }
    .spacer {
      flex: 1;
    }
    .count {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-medium);
    }
    .bulk {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;
      padding: 4px 12px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
    .danger {
      color: var(--mat-sys-error);
    }
    .wrap {
      overflow-x: auto;
    }
    .check {
      width: 48px;
    }
    .clickable {
      cursor: pointer;
      &:hover {
        background: var(--mat-sys-surface-container-high);
      }
    }
    .marked {
      background: var(--mat-sys-secondary-container);
    }
    .empty {
      padding: 24px;
      color: var(--mat-sys-on-surface-variant);
    }
    .mono {
      font-family: ui-monospace, monospace;
      font-size: 13px;
    }
    .chip {
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      font: var(--mat-sys-label-medium);
      background: var(--mat-sys-surface-container-highest);
      &.PUBLISHED,
      &.ACTIVE {
        background: var(--mat-sys-primary-container);
        color: var(--mat-sys-on-primary-container);
      }
      &.REJECTED,
      &.SUSPENDED {
        background: var(--mat-sys-error-container);
        color: var(--mat-sys-on-error-container);
      }
    }
  `,
})
export class AdminTable<T> {
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly language = inject(LanguageService);

  /** Identifica la tabla (para recordar las columnas elegidas). */
  readonly name = input.required<string>();
  readonly columns = input.required<AdminColumn<T>[]>();
  readonly rows = input.required<T[]>();
  readonly total = input(0);
  readonly page = input(0);
  readonly size = input(20);
  /** Orden actual, {@code campo,asc|desc}. */
  readonly sort = input<string | null | undefined>();
  readonly loading = input(false);
  readonly busy = input(false);
  readonly actions = input<AdminAction[]>([]);
  readonly clickable = input(false);
  /** Nombre de la fila para los lectores de pantalla. */
  readonly rowName = input<(row: T) => string>(() => '');
  /** Todas las filas con los filtros actuales, para exportar (si no, no se exporta). */
  readonly fetchAll = input<(() => Promise<T[]>) | null>(null);

  readonly pageChange = output<number>();
  readonly sortChange = output<string | null>();
  readonly action = output<{ key: string; rows: T[] }>();
  readonly rowClick = output<T>();

  protected readonly selected = signal<Map<string, T>>(new Map());
  protected readonly hidden = signal<Set<string>>(new Set());
  protected readonly exporting = signal(false);

  protected readonly sortField = computed(() => this.sort()?.split(',')[0] ?? '');
  protected readonly sortDir = computed<'asc' | 'desc' | ''>(() =>
    this.sort() ? (this.sort()!.endsWith(',asc') ? 'asc' : 'desc') : '',
  );
  protected readonly shown = computed(() => [
    ...(this.actions().length ? ['select'] : []),
    ...this.columns()
      .filter((c) => !this.hidden().has(c.key))
      .map((c) => c.key),
  ]);
  protected readonly allSelected = computed(
    () => this.rows().length > 0 && this.rows().every((r) => this.selected().has(this.idOf(r))),
  );

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private turning = false;

  constructor() {
    effect(() => {
      const key = 'hc-admin-table-' + this.name();
      untracked(() => {
        try {
          const saved = JSON.parse(localStorage.getItem(key) ?? '[]') as string[];
          this.hidden.set(new Set(saved));
        } catch {
          this.hidden.set(new Set());
        }
      });
    });
    // Cambiar de página o de filtros vacía la selección
    effect(() => {
      this.rows();
      untracked(() => this.selected.set(new Map()));
      if (this.turning) pageTop(this.host.nativeElement);
      this.turning = false;
    });
  }

  protected idOf(row: T): string {
    return String((row as { id?: unknown }).id);
  }

  protected toggle(row: T, on: boolean): void {
    this.selected.update((m) => {
      const next = new Map(m);
      if (on) next.set(this.idOf(row), row);
      else next.delete(this.idOf(row));
      return next;
    });
  }

  protected toggleAll(on: boolean): void {
    this.selected.set(on ? new Map(this.rows().map((r) => [this.idOf(r), r])) : new Map());
  }

  clear(): void {
    this.selected.set(new Map());
  }

  protected act(a: AdminAction): void {
    this.action.emit({ key: a.key, rows: [...this.selected().values()] });
  }

  protected toggleColumn(key: string): void {
    this.hidden.update((s) => {
      const next = new Set(s);
      if (next.has(key)) next.delete(key);
      else next.add(key);
      try {
        localStorage.setItem('hc-admin-table-' + this.name(), JSON.stringify([...next]));
      } catch {
        // sin almacenamiento: solo para esta visita
      }
      return next;
    });
  }

  protected onSort(e: Sort): void {
    this.sortChange.emit(e.direction ? `${e.active},${e.direction}` : null);
  }

  protected onPage(e: PageEvent): void {
    this.turning = true;
    this.pageChange.emit(e.pageIndex);
  }

  /** CSV (con BOM, para que Excel lea bien los acentos) de las columnas visibles. */
  protected async exportCsv(): Promise<void> {
    const fetch = this.fetchAll();
    if (!fetch) return;
    this.exporting.set(true);
    try {
      const rows = await fetch();
      const cols = this.columns().filter((c) => !this.hidden().has(c.key));
      const cell = (v: unknown) => {
        const s = v === null || v === undefined ? '' : String(v);
        return /[",\n;]/.test(s) ? '"' + s.replace(/"/g, '""') + '"' : s;
      };
      const lines = [
        cols.map((c) => cell(this.i18n.translate(c.label))).join(','),
        ...rows.map((r) => cols.map((c) => cell(c.value(r))).join(',')),
      ];
      const blob = new Blob(['﻿' + lines.join('\n')], { type: 'text/csv;charset=utf-8' });
      void saveFile(blob, `${this.name()}-${new Date().toISOString().substring(0, 10)}.csv`);
      this.snack.open(
        this.i18n.translate('admin.table.exported', { count: rows.length }),
        undefined,
        {
          duration: 3000,
        },
      );
    } catch {
      this.snack.open(this.i18n.translate('errors.generic'), undefined, { duration: 4000 });
    } finally {
      this.exporting.set(false);
    }
  }
}

/** Trae todas las páginas (de 100 en 100, como mucho {@code max} filas) para exportar. */
export async function allPages<T>(
  fetchPage: (page: number) => Promise<{ content: T[]; totalPages: number }>,
  max = 5000,
): Promise<T[]> {
  const out: T[] = [];
  for (let page = 0; out.length < max; page++) {
    const p = await fetchPage(page);
    out.push(...p.content);
    if (page + 1 >= p.totalPages || !p.content.length) break;
  }
  return out.slice(0, max);
}
