import { saveFile } from '../../shared/files';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { Component, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { applyCollectionImport } from '../../api/fn/collection-controller/apply-collection-import';
import { previewCollectionImport } from '../../api/fn/collection-controller/preview-collection-import';
import { CollectionImportResultView } from '../../api/models/collection-import-result-view';
import { ImportPreviewRowView } from '../../api/models/import-preview-row-view';
import { ImportPreviewView } from '../../api/models/import-preview-view';
import { problemCode } from '../../core/errors/problem';
import { MyItems } from '../../core/collection/my-items.service';

/** Cabecera de la plantilla (los mismos nombres que acepta la importación). */
const TEMPLATE = 'titulo;codigo;cantidad;estado;precio;moneda;fecha_compra;nota;notas\n';

/**
 * Traer tu colección (/h/:hobby/collection/import, ADR-096). Tres pasos: subir un CSV (el que
 * exporta HobbyCenter, una hoja de cálculo propia o la plantilla), revisar cómo se ha emparejado
 * cada fila (las dudosas hay que confirmarlas) e importar lo marcado.
 */
@Component({
  selector: 'hc-collection-import',
  imports: [
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatSelectModule,
    MatIconModule,
    MatProgressBarModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <a mat-button [routerLink]="['/h', hobby(), 'collection']">
        <mat-icon>arrow_back</mat-icon>{{ t('collectionImport.back') }}
      </a>
      <h1 class="page-title">{{ t('collectionImport.title') }}</h1>
      @if (hobby() === 'gaming') {
        <p>
          <a routerLink="/steam">{{ t('collectionImport.steam') }}</a>
        </p>
      }

      @if (error(); as code) {
        <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
      }

      @if (result(); as r) {
        <section class="done" aria-live="polite">
          <mat-icon class="big" aria-hidden="true">task_alt</mat-icon>
          <h2>{{ t('collectionImport.done', { count: r.saved }) }}</h2>
          @if (r.errors.length) {
            <p class="notice error">
              {{ t('collectionImport.doneErrors', { count: r.errors.length }) }}
            </p>
          }
          <a mat-flat-button [routerLink]="['/h', hobby(), 'collection']">
            {{ t('collectionImport.seeCollection') }}
          </a>
        </section>
      } @else if (preview(); as p) {
        @if (p.source !== 'CSV') {
          <p class="source">
            <mat-icon>auto_fix_high</mat-icon
            >{{
              t('collectionImport.detected', { app: t('collectionImport.formats.' + p.source) })
            }}
          </p>
        }
        <p class="summary">
          <span class="chip ok">{{ t('collectionImport.matched', { count: p.matched }) }}</span>
          <span class="chip warn">{{ t('collectionImport.doubtful', { count: p.doubtful }) }}</span>
          <span class="chip">{{
            t('collectionImport.notFound', { count: p.notFound + p.invalid })
          }}</span>
        </p>
        <p class="hint">{{ t('collectionImport.reviewLead') }}</p>
        <ul class="rows">
          @for (row of p.rows; track row.line) {
            <li [class]="row.match.toLowerCase()" [class.invalid]="!!row.error">
              <mat-checkbox
                [checked]="selected().has(row.line)"
                [disabled]="!row.candidate || !!row.error"
                (change)="toggle(row.line, $event.checked)"
                [aria-label]="t('collectionImport.include', { line: row.line })"
              />
              <div class="grow">
                <span class="input">
                  <small>{{ t('collectionImport.line', { line: row.line }) }}</small>
                  {{ row.title || row.code || '—' }}
                </span>
                @if (row.error) {
                  <span class="why error">{{ t('collectionImport.errors.' + row.error) }}</span>
                } @else if (row.candidate; as c) {
                  <span class="why">
                    @if (row.match === 'DOUBTFUL') {
                      <mat-icon aria-hidden="true">help</mat-icon>{{ t('collectionImport.isIt') }}
                    } @else {
                      <mat-icon aria-hidden="true">check_circle</mat-icon>
                    }
                    <a [routerLink]="['/h', hobby(), 'items', c.itemId]" target="_blank">{{
                      c.title
                    }}</a>
                  </span>
                } @else {
                  <span class="why">
                    <mat-icon aria-hidden="true">search_off</mat-icon
                    >{{ t('collectionImport.missing') }}
                    <a
                      [routerLink]="['/h', hobby(), 'items', 'new']"
                      [queryParams]="{ title: row.title }"
                      target="_blank"
                      >{{ t('collectionImport.propose') }}</a
                    >
                  </span>
                }
              </div>
            </li>
          }
        </ul>
        <div class="actions sticky">
          <button mat-button type="button" (click)="reset()">
            {{ t('collectionImport.other') }}
          </button>
          <button
            mat-flat-button
            type="button"
            [disabled]="busy() || selected().size === 0"
            (click)="apply(p)"
          >
            {{ t('collectionImport.import', { count: selected().size }) }}
          </button>
        </div>
      } @else {
        <section class="start">
          <p>{{ t('collectionImport.lead') }}</p>
          <ul class="tips">
            <li>{{ t('collectionImport.tipExport') }}</li>
            <li>{{ t('collectionImport.tipColumns') }}</li>
            <li>{{ t('collectionImport.tipMerge') }}</li>
          </ul>
          <mat-form-field class="format">
            <mat-label>{{ t('collectionImport.format') }}</mat-label>
            <mat-select [value]="format()" (selectionChange)="format.set($event.value)">
              @for (f of formats; track f) {
                <mat-option [value]="f">{{ t('collectionImport.formats.' + f) }}</mat-option>
              }
            </mat-select>
            <mat-hint>{{ t('collectionImport.formatHint') }}</mat-hint>
          </mat-form-field>
          <div class="actions">
            <label class="file mat-mdc-unelevated-button mdc-button mat-primary" tabindex="-1">
              <input
                type="file"
                accept=".csv,.xml,text/csv,text/plain,text/xml,application/xml"
                (change)="pick($event)"
                [attr.aria-label]="t('collectionImport.choose')"
              />
              <mat-icon>upload_file</mat-icon>{{ t('collectionImport.choose') }}
            </label>
            <button mat-stroked-button type="button" (click)="downloadTemplate()">
              <mat-icon>download</mat-icon>{{ t('collectionImport.template') }}
            </button>
          </div>
        </section>
      }
      @if (busy()) {
        <mat-progress-bar mode="indeterminate" />
      }
    </ng-container>
  `,
  styles: `
    .start,
    .done {
      max-width: 640px;
    }
    .tips {
      color: var(--mat-sys-on-surface-variant);
    }
    .format {
      width: 100%;
      max-width: 360px;
      margin-bottom: 12px;
    }
    .source {
      display: flex;
      align-items: center;
      gap: 6px;
      color: var(--mat-sys-primary);
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin: 16px 0;
    }
    .sticky {
      position: sticky;
      bottom: 0;
      padding: 8px 0;
      background: var(--mat-sys-surface);
    }
    .file {
      position: relative;
      display: inline-flex;
      align-items: center;
      gap: 6px;
      padding: 0 20px;
      height: 40px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-primary);
      color: var(--mat-sys-on-primary);
      cursor: pointer;
    }
    .file:focus-within {
      outline: 2px solid var(--mat-sys-primary);
      outline-offset: 2px;
    }
    .file input {
      position: absolute;
      inset: 0;
      opacity: 0;
      cursor: pointer;
    }
    .summary {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
    .chip {
      padding: 2px 10px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-surface-container-high);
    }
    .chip.ok {
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
    .chip.warn {
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
    }
    .rows {
      list-style: none;
      padding: 0;
      margin: 0;
    }
    .rows li {
      display: flex;
      align-items: center;
      gap: 8px;
      padding: 8px 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .rows li.doubtful {
      background: color-mix(in srgb, var(--mat-sys-tertiary-container) 35%, transparent);
    }
    .grow {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
      gap: 2px;
    }
    .input small {
      color: var(--mat-sys-on-surface-variant);
      margin-right: 6px;
    }
    .why {
      display: flex;
      align-items: center;
      gap: 4px;
      font-size: 0.9rem;
      color: var(--mat-sys-on-surface-variant);
      flex-wrap: wrap;
    }
    .why mat-icon {
      font-size: 18px;
      width: 18px;
      height: 18px;
    }
    .why.error {
      color: var(--mat-sys-error);
    }
    .big {
      font-size: 48px;
      width: 48px;
      height: 48px;
      color: var(--mat-sys-primary);
    }
  `,
})
export class CollectionImport {
  private readonly api = inject(Api);
  private readonly sections = inject(HobbySections);
  private readonly myItems = inject(MyItems);
  readonly hobby = input.required<string>();

  protected readonly preview = signal<ImportPreviewView | null>(null);
  /** De qué app viene el fichero (ADR-105); AUTO lo reconoce por la cabecera. */
  protected readonly formats = [
    'AUTO',
    'GOODREADS',
    'LETTERBOXD',
    'LETTERBOXD_WATCHLIST',
    'BGG',
    'MAL',
    'CSV',
  ] as const;
  protected readonly format = signal<(typeof this.formats)[number]>('AUTO');
  protected readonly selected = signal<Set<number>>(new Set());
  protected readonly result = signal<CollectionImportResultView | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected async pick(event: Event): Promise<void> {
    const file = (event.target as HTMLInputElement).files?.[0];
    if (!file) return;
    if (file.size > 2_000_000) {
      this.error.set('csv-too-long');
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      const csv = await file.text();
      const p = await this.api.invoke(previewCollectionImport, {
        body: {
          hobby: this.hobby(),
          section: this.sections.current(this.hobby())?.code,
          csv,
          format: this.format(),
        },
      });
      this.preview.set(p);
      // Las seguras van marcadas; las dudosas hay que confirmarlas
      this.selected.set(
        new Set(p.rows.filter((r) => r.match === 'MATCHED' && !r.error).map((r) => r.line)),
      );
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.busy.set(false);
      (event.target as HTMLInputElement).value = '';
    }
  }

  protected toggle(line: number, on: boolean): void {
    const next = new Set(this.selected());
    if (on) next.add(line);
    else next.delete(line);
    this.selected.set(next);
  }

  protected async apply(p: ImportPreviewView): Promise<void> {
    const rows = p.rows
      .filter((r: ImportPreviewRowView) => this.selected().has(r.line) && r.candidate && r.data)
      .map((r) => ({ itemId: r.candidate!.itemId, data: r.data! }));
    this.busy.set(true);
    this.error.set(null);
    try {
      this.result.set(await this.api.invoke(applyCollectionImport, { body: { rows } }));
      void this.myItems.reload();
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.busy.set(false);
    }
  }

  protected reset(): void {
    this.preview.set(null);
    this.selected.set(new Set());
    this.error.set(null);
  }

  protected downloadTemplate(): void {
    void saveFile(new Blob(['﻿' + TEMPLATE], { type: 'text/csv' }), 'hobbycenter-coleccion.csv');
  }
}
