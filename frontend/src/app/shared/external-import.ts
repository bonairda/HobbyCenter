import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../api/api';
import { importExternalItem, listIntegrationProviders, searchExternalCatalog } from '../api/functions';
import { ExternalHitView } from '../api/models/external-hit-view';
import { ProviderView } from '../api/models/provider-view';
import { problemKey } from '../core/errors/problem';

/**
 * Buscar en un catálogo externo (IGDB…) e importar el item al catálogo del hobby. Solo
 * se muestra si el hobby tiene integraciones activas (ADR-043).
 */
@Component({
  selector: 'hc-external-import',
  imports: [MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule, MatProgressBarModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @for (p of providers(); track p.code) {
        <section class="box" [attr.aria-labelledby]="'ext-' + p.code">
          <h2 [id]="'ext-' + p.code">{{ t('externalImport.title', { provider: p.name }) }}</h2>
          <p class="lead">{{ t('externalImport.lead', { provider: p.name }) }}</p>
          <form class="search" (submit)="$event.preventDefault(); search(p.code)">
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('externalImport.query') }}</mat-label>
              <input matInput [value]="query()" (input)="query.set($any($event.target).value)" maxlength="100" />
            </mat-form-field>
            <button mat-stroked-button type="submit" [disabled]="!query().trim() || busy()">
              <mat-icon>travel_explore</mat-icon>{{ t('externalImport.search') }}
            </button>
          </form>
          @if (busy()) {
            <mat-progress-bar mode="indeterminate" />
          }
          @if (searched() && !busy() && hits().length === 0) {
            <p class="lead">{{ t('externalImport.noResults') }}</p>
          }
          <ul class="hits">
            @for (h of hits(); track h.externalId) {
              <li>
                @if (h.coverUrl) {
                  <img [src]="h.coverUrl" alt="" loading="lazy" referrerpolicy="no-referrer" />
                } @else {
                  <span class="nocover"><mat-icon>image</mat-icon></span>
                }
                <div class="info">
                  <strong>{{ h.title }}</strong>
                  <small>{{ h.year ?? '' }}{{ h.year && h.platforms.length ? ' · ' : '' }}{{ h.platforms.join(', ') }}</small>
                </div>
                @if (h.itemId) {
                  <button mat-button (click)="open(h.itemId)">{{ t('externalImport.view') }}</button>
                } @else {
                  <button mat-flat-button (click)="importHit(p.code, h)" [disabled]="importing() !== null">
                    {{ importing() === h.externalId ? t('externalImport.importing') : t('externalImport.import') }}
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
      border-radius: 12px;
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
      object-fit: cover;
      border-radius: 4px;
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
    }
  `,
})
export class ExternalImport {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);

  readonly hobby = input.required<string>();
  /** Texto inicial de búsqueda (p.ej. lo buscado en el catálogo). */
  readonly initialQuery = input('');

  protected readonly providers = signal<ProviderView[]>([]);
  protected readonly query = signal('');
  protected readonly hits = signal<ExternalHitView[]>([]);
  protected readonly busy = signal(false);
  protected readonly searched = signal(false);
  protected readonly importing = signal<string | null>(null);

  constructor() {
    effect(() => {
      const hobby = this.hobby();
      untracked(() => {
        this.hits.set([]);
        this.searched.set(false);
        this.api
          .invoke(listIntegrationProviders, { hobby })
          .then((p) => this.providers.set(p))
          .catch(() => this.providers.set([]));
      });
    });
    effect(() => {
      const q = this.initialQuery();
      untracked(() => this.query.set(q));
    });
  }

  protected search(code: string): void {
    const q = this.query().trim();
    if (!q || this.busy()) return;
    this.busy.set(true);
    this.api
      .invoke(searchExternalCatalog, { code, q, limit: 10 })
      .then((h) => this.hits.set(h))
      .catch((e) => this.error(e))
      .finally(() => {
        this.busy.set(false);
        this.searched.set(true);
      });
  }

  protected importHit(code: string, hit: ExternalHitView): void {
    this.importing.set(hit.externalId);
    this.api
      .invoke(importExternalItem, { code, externalId: hit.externalId })
      .then((r) => {
        this.snack.open(this.i18n.translate('externalImport.imported', { title: hit.title }), undefined, {
          duration: 3000,
        });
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
