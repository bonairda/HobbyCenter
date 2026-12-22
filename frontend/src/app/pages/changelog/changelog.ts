import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { Router } from '@angular/router';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getRelease } from '../../api/fn/releases-controller/get-release';
import { listReleases } from '../../api/fn/releases-controller/list-releases';
import { ReleaseSummaryView } from '../../api/models/release-summary-view';
import { ReleaseView } from '../../api/models/release-view';
import { LanguageService } from '../../core/i18n/language.service';

/** Orden e icono de cada tipo de cambio. */
const TYPES = [
  { type: 'NEW', icon: 'auto_awesome' },
  { type: 'IMPROVED', icon: 'trending_up' },
  { type: 'FIXED', icon: 'build' },
  { type: 'SECURITY', icon: 'shield' },
] as const;

/**
 * Novedades (/changelog, ADR-060): los cambios de cada versión agrupados por tipo. Sin
 * {@code ?v=} muestra siempre la última; el selector permite ver cualquier versión anterior
 * (la elegida queda en la URL para poder compartirla).
 */
@Component({
  selector: 'hc-changelog',
  imports: [
    DatePipe,
    MatFormFieldModule,
    MatIconModule,
    MatProgressBarModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <header class="head">
        <div>
          <h1 class="page-title">{{ t('changelog.title') }}</h1>
          <p class="lead">{{ t('changelog.lead') }}</p>
        </div>
        @if (versions().length) {
          <mat-form-field subscriptSizing="dynamic" class="picker">
            <mat-label>{{ t('changelog.version') }}</mat-label>
            <mat-select [value]="current()?.version" (selectionChange)="select($event.value)">
              @for (v of versions(); track v.version; let first = $first) {
                <mat-option [value]="v.version">
                  {{ v.version }} · {{ v.title
                  }}{{ first ? ' (' + t('changelog.latest') + ')' : '' }}
                </mat-option>
              }
            </mat-select>
          </mat-form-field>
        }
      </header>

      @if (loading()) {
        <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
      } @else if (notFound()) {
        <p class="muted">{{ t('changelog.empty') }}</p>
      } @else if (current(); as r) {
        <article class="release">
          <h2>
            <span class="version">v{{ r.version }}</span> {{ r.title }}
            @if (r.latest) {
              <span class="badge">{{ t('changelog.latest') }}</span>
            }
          </h2>
          <p class="date">{{ r.releasedOn | date: 'longDate' : undefined : lang.current() }}</p>
          @for (g of groups(); track g.type) {
            <section>
              <h3>
                <mat-icon [class]="g.type">{{ g.icon }}</mat-icon>{{
                  t('changelog.types.' + g.type)
                }}
              </h3>
              <ul>
                @for (c of g.items; track $index) {
                  <li>{{ c }}</li>
                }
              </ul>
            </section>
          }
          @if (!r.latest && versions().length) {
            <p>
              <button class="link" (click)="select(versions()[0].version)">
                {{ t('changelog.seeLatest', { version: versions()[0].version }) }}
              </button>
            </p>
          }
        </article>
      }
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      flex-wrap: wrap;
      gap: 8px 24px;
      align-items: flex-end;
      justify-content: space-between;
      margin-bottom: 16px;
    }
    .lead,
    .muted,
    .date {
      color: var(--mat-sys-on-surface-variant);
    }
    .picker {
      min-width: 260px;
      max-width: 100%;
    }
    .release {
      max-width: 760px;
      h2 {
        font: var(--mat-sys-headline-small);
        margin: 0;
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        gap: 8px;
      }
      h3 {
        font: var(--mat-sys-title-medium);
        display: flex;
        align-items: center;
        gap: 8px;
        margin: 20px 0 4px;
      }
      ul {
        margin: 0;
        padding-left: 40px;
        line-height: 1.6;
      }
    }
    .version {
      color: var(--mat-sys-primary);
    }
    .badge {
      font: var(--mat-sys-label-medium);
      padding: 2px 10px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
    mat-icon.NEW {
      color: var(--mat-sys-primary);
    }
    mat-icon.FIXED,
    mat-icon.SECURITY {
      color: var(--mat-sys-tertiary);
    }
    .link {
      background: none;
      border: none;
      padding: 0;
      color: var(--mat-sys-primary);
      font: inherit;
      text-decoration: underline;
      cursor: pointer;
    }
  `,
})
export class Changelog {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  protected readonly lang = inject(LanguageService);

  /** Versión elegida ({@code ?v=}); sin ella, la última. */
  readonly v = input<string>();

  protected readonly versions = signal<ReleaseSummaryView[]>([]);
  protected readonly current = signal<ReleaseView | null>(null);
  protected readonly loading = signal(true);
  protected readonly notFound = signal(false);
  protected readonly groups = computed(() => {
    const r = this.current();
    if (!r) return [];
    return TYPES.map((t) => ({
      ...t,
      items: r.changes.filter((c) => c.type === t.type).map((c) => c.text),
    })).filter((g) => g.items.length > 0);
  });

  constructor() {
    // Lista de versiones y versión mostrada (se recargan al cambiar de idioma)
    effect(() => {
      const wanted = this.v();
      this.lang.current();
      untracked(() => void this.load(wanted));
    });
  }

  protected select(version: string): void {
    const latest = this.versions()[0]?.version;
    void this.router.navigate([], {
      queryParams: { v: version === latest ? null : version },
      replaceUrl: true,
    });
  }

  private async load(wanted: string | undefined): Promise<void> {
    this.loading.set(this.current() === null);
    this.notFound.set(false);
    try {
      const versions = await this.api.invoke(listReleases, {});
      this.versions.set(versions);
      const version =
        wanted && versions.some((v) => v.version === wanted) ? wanted : versions[0]?.version;
      if (!version) {
        this.current.set(null);
        this.notFound.set(true);
        return;
      }
      this.current.set(await this.api.invoke(getRelease, { version }));
    } catch {
      this.current.set(null);
      this.notFound.set(true);
    } finally {
      this.loading.set(false);
    }
  }
}
