import { keepSignals } from '../core/navigation/back.service';
import { HobbySections } from '../core/navigation/hobby-sections.service';
import {
  booleanAttribute,
  Component,
  computed,
  effect,
  inject,
  input,
  signal,
  untracked,
} from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../api/api';
import { importExternalItem } from '../api/fn/integrations-controller/import-external-item';
import { listIntegrationProviders } from '../api/fn/integrations-controller/list-integration-providers';
import { searchExternalCatalog } from '../api/fn/integrations-controller/search-external-catalog';
import { ExternalHitView } from '../api/models/external-hit-view';
import { ProviderView } from '../api/models/provider-view';
import { ScanReadingView } from '../api/models/scan-reading-view';
import { problemKey } from '../core/errors/problem';

/**
 * Buscar en un catálogo externo (IGDB…) e importar el item al catálogo del hobby. Solo
 * se muestra si el hobby tiene integraciones activas (ADR-043). Con varios proveedores
 * en el mismo hobby (p.ej. TCG), cada uno tiene su búsqueda y sus resultados. Si ya hay en el
 * catálogo un item con un título muy parecido, se avisa para no duplicarlo (ADR-082).
 */
@Component({
  selector: 'hc-external-import',
  imports: [
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    RouterLink,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (providers().length > 1) {
        <section class="box pick" [attr.aria-label]="t('externalImport.pickSource')">
          <h2>{{ t('externalImport.pickSource') }}</h2>
          <mat-chip-listbox
            [value]="selected()"
            (change)="selected.set($event.value)"
            hideSingleSelectionIndicator
          >
            @for (p of providers(); track p.code) {
              <mat-chip-option [value]="p.code">{{ p.name }}</mat-chip-option>
            }
          </mat-chip-listbox>
        </section>
      }
      @for (p of shownProviders(); track p.code) {
        <section class="box" [attr.aria-labelledby]="'ext-' + p.code">
          <h2 [id]="'ext-' + p.code">{{ t('externalImport.title', { provider: p.name }) }}</h2>
          <p class="lead">{{ t('externalImport.lead', { provider: p.name }) }}</p>
          <form class="search" (submit)="$event.preventDefault(); search(p.code)">
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('externalImport.query') }}</mat-label>
              <input
                matInput
                [value]="queryOf(p.code)"
                (input)="setQuery(p.code, $any($event.target).value)"
                maxlength="100"
              />
            </mat-form-field>
            <button
              mat-stroked-button
              type="submit"
              [disabled]="!queryOf(p.code).trim() || busy() === p.code"
            >
              <mat-icon>travel_explore</mat-icon>{{ t('externalImport.search') }}
            </button>
          </form>
          @if (busy() === p.code) {
            <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
          }
          @if (searched().includes(p.code) && busy() !== p.code && hitsOf(p.code).length === 0) {
            <p class="lead">{{ t('externalImport.noResults') }}</p>
          }
          <ul class="hits">
            @for (h of hitsOf(p.code); track h.externalId) {
              <li>
                @if (h.coverUrl) {
                  <img [src]="h.coverUrl" alt="" loading="lazy" referrerpolicy="no-referrer" />
                } @else {
                  <span class="nocover"><mat-icon>image</mat-icon></span>
                }
                <div class="info">
                  <strong>{{ h.title }}</strong>
                  <small
                    >{{ h.year ?? '' }}{{ h.year && h.platforms.length ? ' · ' : ''
                    }}{{ h.platforms.join(', ') }}</small
                  >
                  @if (!h.itemId && h.similarItemId) {
                    <small class="similar">
                      <mat-icon inline>content_copy</mat-icon>
                      {{ t('externalImport.similar') }}
                      <a [routerLink]="['/h', hobby(), 'items', h.similarItemId]">{{
                        h.similarItemTitle
                      }}</a>
                    </small>
                  }
                </div>
                @if (h.itemId) {
                  <button mat-button (click)="open(h.itemId)">
                    {{ t('externalImport.view') }}
                  </button>
                } @else {
                  <button
                    mat-flat-button
                    (click)="importHit(p.code, h)"
                    [disabled]="importing() !== null"
                  >
                    {{
                      importing() === h.externalId
                        ? t('externalImport.importing')
                        : t('externalImport.import')
                    }}
                  </button>
                }
              </li>
            }
          </ul>
        </section>
      }
    </ng-container>
  `,
  styles: `
    .box {
      margin-top: 24px;
      padding: 16px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
    }
    h2 {
      font: var(--mat-sys-title-medium);
      margin: 0 0 4px;
    }
    .lead {
      color: var(--mat-sys-on-surface-variant);
      margin: 0 0 12px;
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
    .hits {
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
    img,
    .nocover {
      width: 45px;
      height: 60px;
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
      .similar {
        color: var(--mat-sys-tertiary);
      }
    }
  `,
})
export class ExternalImport {
  private readonly api = inject(Api);
  private readonly sections = inject(HobbySections);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);

  readonly hobby = input.required<string>();
  /** Texto inicial de búsqueda (p.ej. lo buscado en el catálogo). */
  readonly initialQuery = input('');
  /** Impresión leída en el pie de una carta (ADR-127): se busca sola, esa y no otra. */
  readonly print = input<ScanReadingView | null>(null);
  /** Con una sola fuente, busca sin esperar a que se pulse. */
  readonly auto = input(false, { transform: booleanAttribute });
  /** Solo este proveedor (administración de una integración); null = todos los del hobby. */
  readonly provider = input<string | null>(null);

  protected readonly providers = signal<ProviderView[]>([]);
  /** Con varias fuentes en el hobby (p. ej. TCG), solo se muestra la elegida. */
  protected readonly selected = signal<string | null>(null);
  protected readonly shownProviders = computed(() => {
    const list = this.providers();
    if (list.length <= 1) return list;
    const code = this.selected();
    return code ? list.filter((p) => p.code === code) : [];
  });
  /** Por código de proveedor. */
  private readonly queries = signal<Record<string, string>>({});
  private readonly hits = signal<Record<string, ExternalHitView[]>>({});
  /** Proveedor que está buscando. */
  protected readonly busy = signal<string | null>(null);
  protected readonly searched = signal<string[]>([]);
  protected readonly importing = signal<string | null>(null);

  /** Para qué búsqueda es lo encontrado. */
  private readonly about = signal('');

  constructor() {
    let restored = keepSignals('external', {
      providers: this.providers,
      selected: this.selected,
      queries: this.queries,
      hits: this.hits,
      searched: this.searched,
      about: this.about,
    });
    let restoredQueries = restored;
    effect(() => {
      const hobby = this.hobby();
      const only = this.provider();
      const section = this.sections.current(hobby)?.code;
      untracked(() => {
        // Guardado con otra búsqueda (otra carta escaneada): no sirve
        const about = JSON.stringify([this.initialQuery(), this.print()]);
        if (this.about() !== about) restored = restoredQueries = false;
        this.about.set(about);
        if (!restored) {
          this.hits.set({});
          this.searched.set([]);
        }
        restored = false;
        this.api
          .invoke(listIntegrationProviders, { hobby })
          .then((p) =>
            this.providers.set(
              p.filter((x) =>
                only ? x.code === only : !section || !x.section || x.section === section,
              ),
            ),
          )
          .catch(() => this.providers.set([]));
      });
    });
    effect(() => {
      this.initialQuery();
      this.print();
      untracked(() => {
        if (!restoredQueries) this.queries.set({});
        restoredQueries = false;
      });
    });
    effect(() => {
      const providers = this.shownProviders();
      if (!(this.print() || this.auto()) || !this.initialQuery() || providers.length !== 1) return;
      untracked(() => {
        if (!this.searched().includes(providers[0].code)) this.search(providers[0].code);
      });
    });
  }

  protected queryOf(code: string): string {
    return this.queries()[code] ?? this.initialQuery();
  }

  protected setQuery(code: string, value: string): void {
    this.queries.update((q) => ({ ...q, [code]: value }));
  }

  protected hitsOf(code: string): ExternalHitView[] {
    return this.hits()[code] ?? [];
  }

  protected search(code: string): void {
    const q = this.queryOf(code).trim();
    if (!q || this.busy() === code) return;
    this.busy.set(code);
    // Si se escribe otra cosa, manda lo escrito
    const print = this.queries()[code] === undefined ? this.print() : null;
    this.api
      .invoke(searchExternalCatalog, {
        code,
        q,
        limit: 10,
        set: print?.setCode,
        number: print?.number,
        total: print?.total,
        passcode: print?.passcode,
      })
      .then((h) => this.hits.update((all) => ({ ...all, [code]: h })))
      .catch((e) => this.error(e))
      .finally(() => {
        this.busy.set(null);
        this.searched.update((s) => (s.includes(code) ? s : [...s, code]));
      });
  }

  protected importHit(code: string, hit: ExternalHitView): void {
    this.importing.set(hit.externalId);
    this.api
      .invoke(importExternalItem, { code, externalId: hit.externalId })
      .then((r) => {
        this.snack.open(
          this.i18n.translate('externalImport.imported', { title: hit.title }),
          undefined,
          {
            duration: 3000,
          },
        );
        this.open(r.itemId, r.hobby);
      })
      .catch((e) => this.error(e))
      .finally(() => this.importing.set(null));
  }

  protected open(itemId: string, hobby?: string | null): void {
    this.router.navigate(['/h', hobby || this.hobby(), 'items', itemId]);
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
