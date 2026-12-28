import { BackLink } from '../../shared/back-link';
import { saveFile } from '../../shared/files';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import {
  Component,
  computed,
  DestroyRef,
  effect,
  inject,
  input,
  signal,
  untracked,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatInputModule } from '@angular/material/input';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { NavigationService } from '../../core/navigation/navigation.service';
import { applyCollectionImport } from '../../api/fn/collection-controller/apply-collection-import';
import { listImportSources } from '../../api/fn/collection-controller/list-import-sources';
import { listTrackingStates } from '../../api/fn/collection-controller/list-tracking-states';
import { previewListImport } from '../../api/fn/collection-controller/preview-list-import';
import { previewCollectionImport } from '../../api/fn/collection-controller/preview-collection-import';
import { CollectionImportResultView } from '../../api/models/collection-import-result-view';
import { ImportListSourceView } from '../../api/models/import-list-source-view';
import { ImportPreviewRowView } from '../../api/models/import-preview-row-view';
import { ImportPreviewView } from '../../api/models/import-preview-view';
import { problemCode } from '../../core/errors/problem';
import { MyItems } from '../../core/collection/my-items.service';
import { Loading } from '../../shared/loading';

/** Cabecera de la plantilla (los mismos nombres que acepta la importación). */
const TEMPLATE = 'titulo;codigo;cantidad;estado;precio;moneda;fecha_compra;nota;notas\n';

/** Filas por petición; las que se añaden al catálogo, de menos en menos (el servidor baja su portada). */
const BATCH = 200;
const BATCH_NEW = 20;
/** Filas a la vista: hay listas de miles. */
const PAGE = 200;
/** Si la otra web deja de responder a media importación, se espera y se sigue por donde iba. */
const RETRY_MS = 30_000;
const RETRIES = 10;

/**
 * Traer tu colección (/h/:hobby/collection/import, ADR-096), de un fichero o de tu lista pública en
 * otra web con tu nombre de usuario (AniList, MyAnimeList, Letterboxd o Trakt; ADR-135). Tres pasos: subir un CSV (el que
 * exporta HobbyCenter, una hoja de cálculo propia o la plantilla), revisar cómo se ha emparejado
 * cada fila (las dudosas hay que confirmarlas) e importar lo marcado.
 */
@Component({
  selector: 'hc-collection-import',
  imports: [
    Loading,
    BackLink,
    FormsModule,
    MatInputModule,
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
      <a mat-button [hcBack]="['/h', hobby(), 'collection']">
        <mat-icon>arrow_back</mat-icon>{{ t('collectionImport.back') }}
      </a>
      <h1 class="page-title">{{ t('collectionImport.title') }}</h1>
      <p>
        <a routerLink="/import">{{ t('importHub.all') }}</a>
      </p>
      @if (hobby() === 'gaming') {
        <p>
          <a routerLink="/h/gaming/steam">{{ t('collectionImport.steam') }}</a>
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
          <a
            mat-flat-button
            [routerLink]="['/h', hobby(), toTracking() ? 'tracking' : 'collection']"
          >
            {{
              t(toTracking() ? 'collectionImport.seeTracking' : 'collectionImport.seeCollection')
            }}
          </a>
        </section>
      } @else if (preview(); as p) {
        @if (fromList()) {
          <p class="source">
            <mat-icon aria-hidden="true">cloud_done</mat-icon
            >{{ t('collectionImport.listRead', { app: sourceName(), count: p.total }) }}
          </p>
        } @else if (p.source !== 'CSV') {
          <p class="source">
            <mat-icon>auto_fix_high</mat-icon
            >{{
              t('collectionImport.detected', { app: t('collectionImport.formats.' + p.source) })
            }}
          </p>
        }
        <p class="summary">
          <span class="chip ok">{{ t('collectionImport.matched', { count: p.matched }) }}</span>
          @if (p.toAdd) {
            <span class="chip ok">{{ t('collectionImport.toAdd', { count: p.toAdd }) }}</span>
          }
          <span class="chip warn">{{ t('collectionImport.doubtful', { count: p.doubtful }) }}</span>
          <span class="chip">{{
            t('collectionImport.notFound', { count: p.notFound + p.invalid })
          }}</span>
        </p>
        <p class="hint">{{ t('collectionImport.reviewLead') }}</p>
        @if (fromList() && collects()) {
          <mat-checkbox [checked]="toCollection()" (change)="toCollection.set($event.checked)">
            {{ t('collectionImport.toCollection') }}
          </mat-checkbox>
          <p class="hint">{{ t('collectionImport.toCollectionHint') }}</p>
        }
        <ul class="rows">
          @for (row of rows(); track row.line) {
            <li [class]="row.match.toLowerCase()" [class.invalid]="!!row.error">
              <mat-checkbox
                [checked]="selected().has(row.line)"
                [disabled]="busy() || !importable(row)"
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
                    @if (c.detail) {
                      <span>{{ c.detail }}</span>
                    }
                  </span>
                } @else if (row.match === 'NEW') {
                  <span class="why">
                    <mat-icon aria-hidden="true">add_circle</mat-icon
                    >{{ t('collectionImport.willAdd') }}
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
                @if (!row.error && stateOf(row); as state) {
                  <span class="why">
                    <mat-icon aria-hidden="true">flag</mat-icon
                    >{{ t('collectionImport.state', { state }) }}
                  </span>
                }
              </div>
            </li>
          }
        </ul>
        @if (rows().length < p.rows.length) {
          <button mat-stroked-button type="button" (click)="shown.set(shown() + page)">
            {{ t('collectionImport.more', { count: p.rows.length - rows().length }) }}
          </button>
        }
        <div class="actions sticky">
          @if (progress(); as pr) {
            <div class="progress">
              <mat-progress-bar
                [value]="(100 * pr.done) / pr.total"
                [attr.aria-label]="t('collectionImport.progress', pr)"
              />
              <span aria-live="polite">{{
                t(waiting() ? 'collectionImport.waiting' : 'collectionImport.progress', pr)
              }}</span>
            </div>
          }
          <button mat-button type="button" [disabled]="busy()" (click)="reset()">
            {{ t('collectionImport.other') }}
          </button>
          <button
            mat-flat-button
            type="button"
            [disabled]="busy() || selected().size === 0"
            (click)="apply(p)"
          >
            {{
              t(saved() ? 'collectionImport.continue' : 'collectionImport.import', {
                count: selected().size,
              })
            }}
          </button>
        </div>
      } @else {
        @if (sources().length) {
          <section class="way" aria-labelledby="way-list">
            <h2 id="way-list">
              <mat-icon aria-hidden="true">language</mat-icon>{{ t('collectionImport.listTitle') }}
            </h2>
            <form class="actions" (ngSubmit)="readList()">
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('collectionImport.listSource') }}</mat-label>
                <mat-select name="source" [(ngModel)]="source">
                  @for (s of sources(); track s.code) {
                    <mat-option [value]="s.code">{{ s.name }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('collectionImport.listUser') }}</mat-label>
                <input
                  matInput
                  name="username"
                  maxlength="200"
                  autocomplete="off"
                  autocapitalize="off"
                  spellcheck="false"
                  [(ngModel)]="username"
                />
              </mat-form-field>
              <button
                mat-flat-button
                type="submit"
                [disabled]="busy() || !source() || !username().trim()"
              >
                <mat-icon>cloud_download</mat-icon>{{ t('collectionImport.listButton') }}
              </button>
            </form>
            <p class="hint">
              {{ t('collectionImport.listPublic') }}
              @if (source() === 'LETTERBOXD') {
                {{ t('collectionImport.listLetterboxd') }}
              }
            </p>
            @if (busy()) {
              <p class="hint" role="status">{{ t('collectionImport.reading') }}</p>
            }
          </section>
          <div class="or" aria-hidden="true">{{ t('collectionImport.or') }}</div>
        }
        <section class="way" aria-labelledby="way-file">
          <h2 id="way-file">
            <mat-icon aria-hidden="true">description</mat-icon>{{ t('collectionImport.fileTitle') }}
          </h2>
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
            <button mat-flat-button type="button" (click)="file.click()">
              <mat-icon>upload_file</mat-icon>{{ t('collectionImport.choose') }}
            </button>
            <input
              #file
              type="file"
              hidden
              accept=".csv,.xml,text/csv,text/plain,text/xml,application/xml"
              (change)="pick($event)"
              [attr.aria-label]="t('collectionImport.choose')"
            />
            <button mat-stroked-button type="button" (click)="downloadTemplate()">
              <mat-icon>download</mat-icon>{{ t('collectionImport.template') }}
            </button>
          </div>
        </section>
      }
      @if (busy() && !progress()) {
        <hc-loading />
      }
    </ng-container>
  `,
  styles: `
    .done {
      max-width: 640px;
    }
    /* Dos caminos distintos: cada uno en su recuadro, con la «o» en medio */
    .way {
      box-sizing: border-box;
      max-width: 640px;
      padding: 16px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      h2 {
        display: flex;
        align-items: center;
        gap: 8px;
        margin: 0 0 12px;
        mat-icon {
          color: var(--mat-sys-primary);
        }
      }
      .actions:last-child,
      > .hint:last-child {
        margin-bottom: 0;
      }
    }
    .or {
      display: flex;
      align-items: center;
      gap: 12px;
      max-width: 640px;
      margin: 12px 0;
      font: var(--mat-sys-label-large);
      color: var(--mat-sys-on-surface-variant);
      &::before,
      &::after {
        content: '';
        flex: 1;
        height: 1px;
        background: var(--mat-sys-outline-variant);
      }
    }
    .page-title {
      margin-top: 12px;
    }
    .progress {
      flex: 1 1 100%;
      display: grid;
      gap: 4px;
    }
    .hint,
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
      bottom: var(--hc-bottom-dock, 0px);
      padding: 8px 0;
      background: var(--mat-sys-surface);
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
  private readonly navigation = inject(NavigationService);
  private readonly sections = inject(HobbySections);
  private readonly myItems = inject(MyItems);
  private readonly route = inject(ActivatedRoute);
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

  /** Webs de las que se puede traer la lista en este hobby (vacío: no se enseña). */
  protected readonly sources = signal<ImportListSourceView[]>([]);
  protected readonly source = signal('');
  protected readonly username = signal('');
  /** Lo que se revisa viene de otra web, no de un fichero. */
  protected readonly fromList = signal(false);
  protected readonly toCollection = signal(false);
  /** El hobby puede llevar solo seguimiento (ADR-312). */
  protected readonly collects = computed(() =>
    this.navigation.hobbyHas(this.hobby(), '/collection'),
  );
  protected readonly toTracking = computed(() => this.fromList() || !this.collects());
  protected readonly sourceName = computed(
    () => this.sources().find((s) => s.code === this.preview()?.source)?.name ?? '',
  );
  protected readonly page = PAGE;
  protected readonly shown = signal(PAGE);
  /** Con listas largas, las dudosas van primero: son las que hay que mirar. */
  protected readonly rows = computed(() => {
    const rows = this.preview()?.rows ?? [];
    if (rows.length <= PAGE) return rows;
    const doubtful = rows.filter((r) => r.match === 'DOUBTFUL');
    return [...doubtful, ...rows.filter((r) => r.match !== 'DOUBTFUL')].slice(0, this.shown());
  });
  protected readonly progress = signal<{ done: number; total: number } | null>(null);
  /** La otra web no responde: esperando para seguir. */
  protected readonly waiting = signal(false);
  /** Ya guardadas de esta revisión, si se cortó a medias. */
  protected readonly saved = signal(0);
  /** Nombre de cada estado de seguimiento en este hobby. */
  private readonly states = signal<Record<string, string>>({});
  private rowErrors: CollectionImportResultView['errors'] = [];
  private destroyed = false;

  constructor() {
    // Desde «Traer de otras webs»: ?source= (por usuario) o ?format= (fichero), ya elegido
    const asked = this.route.snapshot.queryParamMap;
    const format = this.formats.find((f) => f === asked.get('format'));
    if (format) this.format.set(format);
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));
    effect(() => {
      const hobby = this.hobby();
      untracked(() => {
        this.sources.set([]);
        this.api
          .invoke(listTrackingStates, { slug: hobby })
          .then((list) => this.states.set(Object.fromEntries(list.map((s) => [s.code, s.label]))))
          .catch(() => undefined);
        this.api
          .invoke(listImportSources, { hobby })
          .then((list) => {
            if (this.hobby() !== hobby) return;
            this.sources.set(list);
            this.source.set(
              (list.find((s) => s.code === asked.get('source')) ?? list[0])?.code ?? '',
            );
          })
          .catch(() => undefined);
      });
    });
  }

  /** Con qué estado se va a guardar una fila, para verlo antes de importar. */
  protected stateOf(r: ImportPreviewRowView): string | null {
    const code = r.data?.trackingStatus;
    return code ? (this.states()[code] ?? null) : null;
  }

  protected importable(r: ImportPreviewRowView): boolean {
    return !r.error && !!r.data && (!!r.candidate || (r.match === 'NEW' && !!r.externalId));
  }

  /** Las seguras van marcadas; las dudosas hay que confirmarlas. */
  private review(p: ImportPreviewView, fromList: boolean): void {
    this.fromList.set(fromList);
    this.preview.set(p);
    this.selected.set(
      new Set(
        p.rows.filter((r) => r.match !== 'DOUBTFUL' && this.importable(r)).map((r) => r.line),
      ),
    );
  }

  protected async readList(): Promise<void> {
    if (this.busy() || !this.source() || !this.username().trim()) return;
    this.busy.set(true);
    this.error.set(null);
    try {
      const body = {
        hobby: this.hobby(),
        source: this.source(),
        username: this.username().trim(),
      };
      this.review(await this.api.invoke(previewListImport, { body }), true);
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.busy.set(false);
    }
  }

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
      this.review(p, false);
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
    const chosen = p.rows.filter((r) => this.selected().has(r.line) && this.importable(r));
    const known = chosen.filter((r) => r.candidate);
    const missing = chosen.filter((r) => !r.candidate);
    const batches = [...chunks(known, BATCH), ...chunks(missing, BATCH_NEW)];
    this.busy.set(true);
    this.error.set(null);
    let done = 0;
    if (batches.length > 1) this.progress.set({ done, total: chosen.length });
    try {
      for (const batch of batches) {
        const r = await this.send(p, batch);
        if (!r) return;
        this.saved.update((n) => n + r.saved);
        this.rowErrors = [...this.rowErrors, ...r.errors];
        // Si se corta más adelante, lo ya guardado no se repite
        const left = new Set(this.selected());
        batch.forEach((row) => left.delete(row.line));
        this.selected.set(left);
        done += batch.length;
        if (this.progress()) this.progress.set({ done, total: chosen.length });
      }
      this.result.set({ saved: this.saved(), errors: this.rowErrors });
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.busy.set(false);
      this.progress.set(null);
      if (this.saved()) void this.myItems.reload();
    }
  }

  /** Una tanda; si la otra web no responde, espera y la repite. Null si la persona se ha ido. */
  private async send(
    p: ImportPreviewView,
    batch: ImportPreviewRowView[],
  ): Promise<CollectionImportResultView | null> {
    const rows = batch.map((r) =>
      r.candidate
        ? { itemId: r.candidate.itemId, data: r.data! }
        : { externalId: r.externalId!, data: r.data! },
    );
    // Un fichero de MyAnimeList también trae fichas nuevas: van con su web, como las listas (ADR-160)
    const body = this.fromList()
      ? { rows, source: p.source, toCollection: this.toCollection() }
      : p.toAdd
        ? { rows, source: p.source }
        : { rows };
    for (let attempt = 0; ; attempt++) {
      if (this.destroyed) return null;
      try {
        return await this.api.invoke(applyCollectionImport, { body });
      } catch (e) {
        if (problemCode(e) !== 'list-source-unavailable' || attempt >= RETRIES) throw e;
        this.progress.update((pr) => pr ?? { done: 0, total: batch.length });
        this.waiting.set(true);
        await new Promise((resolve) => setTimeout(resolve, RETRY_MS));
        this.waiting.set(false);
      }
    }
  }

  protected reset(): void {
    this.preview.set(null);
    this.selected.set(new Set());
    this.error.set(null);
    this.shown.set(PAGE);
    this.saved.set(0);
    this.rowErrors = [];
  }

  protected downloadTemplate(): void {
    void saveFile(new Blob(['﻿' + TEMPLATE], { type: 'text/csv' }), 'hobbycenter-coleccion.csv');
  }
}

function chunks<T>(list: T[], size: number): T[][] {
  const out: T[][] = [];
  for (let i = 0; i < list.length; i += size) out.push(list.slice(i, i + size));
  return out;
}
