import { keepOnBack } from '../../../core/navigation/back.service';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../../api/api';
import { importExternalItems } from '../../../api/fn/integrations-controller/import-external-items';
import { listIntegrationProviders } from '../../../api/fn/integrations-controller/list-integration-providers';
import { searchExternalCatalog } from '../../../api/fn/integrations-controller/search-external-catalog';
import { listActiveHobbies } from '../../../api/fn/public-config-controller/list-active-hobbies';
import { ExternalHitView } from '../../../api/models/external-hit-view';
import { HobbyView } from '../../../api/models/hobby-view';
import { ImportBatchResultView } from '../../../api/models/import-batch-result-view';
import { ProviderView } from '../../../api/models/provider-view';
import { problemKey } from '../../../core/errors/problem';
import { EmptyState } from '../../../shared/states';

/**
 * Importación guiada (/admin/import?hobby=, ADR-082): se elige el hobby y una de sus fuentes,
 * se busca, se marcan varios resultados y se importan de una vez. Cada resultado avisa si ya
 * está importado o si hay en el catálogo un item con un título muy parecido.
 */
@Component({
  selector: 'hc-admin-import',
  imports: [
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    TranslocoDirective,
    EmptyState,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.import.title') }}</h1>
      <p class="lead">{{ t('admin.import.lead') }}</p>

      <ol class="steps">
        <li>
          <h2>{{ t('admin.import.step1') }}</h2>
          <mat-form-field subscriptSizing="dynamic">
            <mat-label>{{ t('admin.items.hobby') }}</mat-label>
            <mat-select
              [value]="hobby() ?? null"
              [disabled]="!hobbies().length"
              (selectionChange)="pickHobby($event.value)"
            >
              @for (h of hobbies(); track h.slug) {
                <mat-option [value]="h.slug">{{ h.name }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          @if (hobby() && providersLoaded() && !providers().length) {
            <p class="muted">
              {{ t('admin.import.noProviders') }}
              <a routerLink="/admin/integrations">{{ t('admin.import.configure') }}</a>
            </p>
          }
          @if (providers().length) {
            <mat-chip-listbox
              [attr.aria-label]="t('admin.import.source')"
              [value]="provider()"
              (change)="pickProvider($event.value)"
              hideSingleSelectionIndicator
            >
              @for (p of providers(); track p.code) {
                <mat-chip-option [value]="p.code">{{ p.name }}</mat-chip-option>
              }
            </mat-chip-listbox>
          }
        </li>

        @if (provider()) {
          <li>
            <h2>{{ t('admin.import.step2') }}</h2>
            <form class="search" (submit)="$event.preventDefault(); search(box.value)">
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('externalImport.query') }}</mat-label>
                <input #box matInput maxlength="100" />
              </mat-form-field>
              <button mat-stroked-button type="submit" [disabled]="searching()">
                <mat-icon>travel_explore</mat-icon>{{ t('externalImport.search') }}
              </button>
            </form>
            @if (searching()) {
              <mat-progress-bar mode="indeterminate" />
            }
            @if (searched() && !searching() && !hits().length) {
              <p class="muted">{{ t('externalImport.noResults') }}</p>
            }
            @if (hits().length) {
              <div class="bar">
                <mat-checkbox
                  [checked]="allChecked()"
                  [indeterminate]="selected().size > 0 && !allChecked()"
                  [disabled]="!importable().length"
                  (change)="toggleAll($event.checked)"
                  >{{ t('admin.import.selectAll') }}</mat-checkbox
                >
                <button
                  mat-flat-button
                  (click)="importSelected()"
                  [disabled]="!selected().size || importing()"
                >
                  <mat-icon>download</mat-icon>
                  {{ t('admin.import.importN', { count: selected().size }) }}
                </button>
              </div>
              <ul class="hits">
                @for (h of hits(); track h.externalId) {
                  <li [class.done]="!!h.itemId">
                    <mat-checkbox
                      [checked]="selected().has(h.externalId)"
                      [disabled]="!!h.itemId"
                      (change)="toggle(h.externalId, $event.checked)"
                      [aria-label]="h.title"
                    />
                    @if (h.coverUrl) {
                      <img [src]="h.coverUrl" alt="" loading="lazy" referrerpolicy="no-referrer" />
                    } @else {
                      <span class="nocover"><mat-icon>image</mat-icon></span>
                    }
                    <div class="info">
                      <strong>{{ h.title }}</strong>
                      <small>{{ h.year ?? '' }}</small>
                      @if (h.itemId) {
                        <small class="ok"
                          ><mat-icon inline>check_circle</mat-icon>
                          <a [routerLink]="['/h', hobby(), 'items', h.itemId]">{{
                            t('admin.import.alreadyImported')
                          }}</a></small
                        >
                      } @else if (h.similarItemId) {
                        <small class="warn"
                          ><mat-icon inline>content_copy</mat-icon>
                          {{ t('externalImport.similar') }}
                          <a
                            [routerLink]="['/h', hobby(), 'items', h.similarItemId]"
                            target="_blank"
                            >{{ h.similarItemTitle }}</a
                          ></small
                        >
                      }
                    </div>
                  </li>
                }
              </ul>
            }
          </li>
        }

        @if (results().length) {
          <li>
            <h2>{{ t('admin.import.step3') }}</h2>
            <p class="muted">
              {{
                t('admin.import.summary', {
                  created: count('CREATED'),
                  existing: count('EXISTING'),
                  failed: count('FAILED'),
                })
              }}
            </p>
            <ul class="results">
              @for (r of results(); track r.externalId) {
                <li [class]="r.status.toLowerCase()">
                  <mat-icon>{{ icons[r.status] ?? 'help' }}</mat-icon>
                  <span class="title">{{ titleOf(r.externalId) }}</span>
                  @if (r.itemId) {
                    <a mat-button [routerLink]="['/h', hobby(), 'items', r.itemId]">{{
                      t('externalImport.view')
                    }}</a>
                  } @else {
                    <small>{{ r.error }}</small>
                  }
                </li>
              }
            </ul>
            <a
              mat-button
              [routerLink]="['/admin/catalog-quality']"
              [queryParams]="{ hobby: hobby() }"
            >
              <mat-icon>fact_check</mat-icon>{{ t('admin.import.checkQuality') }}
            </a>
          </li>
        }
      </ol>

      @if (!hobby()) {
        <hc-empty-state icon="download_for_offline" [title]="t('admin.import.pickHobby')" />
      }
    </ng-container>
  `,
  styles: `
    .lead,
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .steps {
      list-style: none;
      padding: 0;
      margin: 0;
      max-width: 860px;
      counter-reset: step;
      > li {
        counter-increment: step;
        margin-bottom: 16px;
        padding: 16px;
        border: 1px solid var(--mat-sys-outline-variant);
        border-radius: var(--hc-radius);
      }
      h2 {
        font: var(--mat-sys-title-medium);
        margin: 0 0 12px;
        &::before {
          content: counter(step) '. ';
          color: var(--mat-sys-primary);
        }
      }
    }
    mat-chip-listbox {
      display: block;
      margin-top: 12px;
    }
    .search {
      display: flex;
      flex-wrap: wrap;
      gap: 8px 12px;
      align-items: center;
      margin-bottom: 12px;
      mat-form-field {
        flex: 1;
        min-width: 200px;
      }
    }
    .bar {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 12px;
      flex-wrap: wrap;
    }
    .hits,
    .results {
      list-style: none;
      padding: 0;
      margin: 0;
      li {
        display: flex;
        align-items: center;
        gap: 12px;
        padding: 8px 0;
        border-top: 1px solid var(--mat-sys-outline-variant);
      }
    }
    .hits li.done img,
    .hits li.done .nocover {
      opacity: 0.7;
    }
    img,
    .nocover {
      width: 42px;
      height: 56px;
      object-fit: contain;
      border-radius: var(--hc-radius-sm);
      flex: none;
      background: var(--mat-sys-surface-container);
      display: grid;
      place-items: center;
      color: var(--mat-sys-on-surface-variant);
    }
    .info {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
      small {
        color: var(--mat-sys-on-surface-variant);
      }
      .ok {
        color: var(--mat-sys-primary);
      }
      .warn {
        color: var(--mat-sys-tertiary);
      }
    }
    .results {
      .title {
        flex: 1;
      }
      .created mat-icon {
        color: var(--mat-sys-primary);
      }
      .failed mat-icon {
        color: var(--mat-sys-error);
      }
      small {
        color: var(--mat-sys-error);
      }
    }
  `,
})
export class AdminImport {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);

  readonly hobby = input<string | undefined>();

  protected readonly icons: Record<string, string> = {
    CREATED: 'add_circle',
    EXISTING: 'check_circle',
    FAILED: 'error',
  };
  protected readonly hobbies = signal<HobbyView[]>([]);
  protected readonly providers = signal<ProviderView[]>([]);
  protected readonly providersLoaded = signal(false);
  protected readonly provider = signal<string | null>(null);
  protected readonly hits = signal<ExternalHitView[]>([]);
  protected readonly searching = signal(false);
  protected readonly searched = signal(false);
  protected readonly selected = signal<Set<string>>(new Set());
  protected readonly importing = signal(false);
  protected readonly results = signal<ImportBatchResultView[]>([]);
  /** Títulos de lo buscado (los resultados del lote solo traen el id externo). */
  private readonly titles = new Map<string, string>();
  protected readonly importable = computed(() => this.hits().filter((h) => !h.itemId));
  protected readonly allChecked = computed(
    () =>
      this.importable().length > 0 &&
      this.importable().every((h) => this.selected().has(h.externalId)),
  );

  /** Búsqueda que había antes de abrir un item (al volver atrás). */
  private restore?: () => void;

  constructor() {
    keepOnBack(
      'import',
      () => ({
        provider: this.provider(),
        hits: this.hits(),
        searched: this.searched(),
        results: this.results(),
        titles: [...this.titles],
      }),
      (v) =>
        (this.restore = () => {
          this.provider.set(v.provider);
          this.hits.set(v.hits);
          this.searched.set(v.searched);
          this.results.set(v.results);
          v.titles.forEach(([id, title]) => this.titles.set(id, title));
        }),
    );
    this.api
      .invoke(listActiveHobbies)
      .then((h) => this.hobbies.set(h))
      .catch(() => this.hobbies.set([]));
    effect(() => {
      const hobby = this.hobby();
      untracked(() => this.loadProviders(hobby));
    });
  }

  protected pickHobby(slug: string): void {
    void this.router.navigate([], { queryParams: { hobby: slug } });
  }

  private loadProviders(hobby: string | undefined): void {
    this.providers.set([]);
    this.providersLoaded.set(false);
    this.provider.set(null);
    this.reset();
    if (!hobby) return;
    this.api
      .invoke(listIntegrationProviders, { hobby })
      .then((list) => {
        this.providers.set(list);
        if (list.length === 1) this.provider.set(list[0].code);
        this.restore?.();
        this.restore = undefined;
      })
      .catch(() => this.providers.set([]))
      .finally(() => this.providersLoaded.set(true));
  }

  protected pickProvider(code: string | null): void {
    this.provider.set(code);
    this.reset();
  }

  private reset(): void {
    this.hits.set([]);
    this.searched.set(false);
    this.selected.set(new Set());
    this.results.set([]);
  }

  protected search(value: string): void {
    const code = this.provider();
    const q = value.trim();
    if (!code || !q) return;
    this.searching.set(true);
    this.selected.set(new Set());
    this.api
      .invoke(searchExternalCatalog, { code, q, limit: 30 })
      .then((hits) => {
        hits.forEach((h) => this.titles.set(h.externalId, h.title));
        this.hits.set(hits);
      })
      .catch((e) => this.error(e))
      .finally(() => {
        this.searching.set(false);
        this.searched.set(true);
      });
  }

  protected toggle(id: string, on: boolean): void {
    this.selected.update((s) => {
      const next = new Set(s);
      if (on) next.add(id);
      else next.delete(id);
      return next;
    });
  }

  protected toggleAll(on: boolean): void {
    this.selected.set(on ? new Set(this.importable().map((h) => h.externalId)) : new Set());
  }

  protected importSelected(): void {
    const code = this.provider();
    const ids = [...this.selected()];
    if (!code || !ids.length) return;
    this.importing.set(true);
    this.api
      .invoke(importExternalItems, { code, body: { externalIds: ids } })
      .then((results) => {
        this.results.set(results);
        this.selected.set(new Set());
        // Lo importado queda marcado en la búsqueda
        const imported = new Map(
          results.filter((r) => r.itemId).map((r) => [r.externalId, r.itemId!]),
        );
        this.hits.update((list) =>
          list.map((h) =>
            imported.has(h.externalId) ? { ...h, itemId: imported.get(h.externalId) } : h,
          ),
        );
      })
      .catch((e) => this.error(e))
      .finally(() => this.importing.set(false));
  }

  protected count(status: string): number {
    return this.results().filter((r) => r.status === status).length;
  }

  protected titleOf(externalId: string): string {
    return this.titles.get(externalId) ?? externalId;
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
