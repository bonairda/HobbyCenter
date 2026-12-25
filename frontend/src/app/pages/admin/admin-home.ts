import { listSetupChecks } from '../../api/fn/setup-controller/list-setup-checks';
import { pendingRequired } from './admin-setup';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { Router, RouterLink, UrlTree } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getAdminOverview } from '../../api/fn/admin-overview-controller/get-admin-overview';
import { getAdminTrends } from '../../api/fn/admin-overview-controller/get-admin-trends';
import { AdminMetric } from '../../api/models/admin-metric';
import { AdminTrend } from '../../api/models/admin-trend';
import { LanguageService } from '../../core/i18n/language.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { AdminQuick } from './admin-quick';

/** Días de cada periodo de las tendencias (se piden dos para comparar). */
const PERIOD = 30;

interface TrendCard {
  key: string;
  icon: string;
  total: number;
  previous: number;
  change: number | null;
  points: string;
}

/**
 * Portada del panel como centro de trabajo (ADR-072, ADR-087): la bandeja «Por hacer» con todas
 * las colas, la más antigua primero; las señales de seguridad; el estado del sistema; las
 * tendencias de 30 días frente a los 30 anteriores; la actividad; y los accesos por área.
 * Solo aparece lo que quien mira puede atender.
 */
@Component({
  selector: 'hc-admin-home',
  imports: [
    AdminQuick,
    DecimalPipe,
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatIconModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.title') }}</h1>
      @if (setupPending() > 0) {
        <div class="notice info setup-banner" role="status">
          <mat-icon>rocket_launch</mat-icon>
          <span>{{ t('admin.setup.banner', { count: setupPending() }) }}</span>
          <a mat-flat-button routerLink="/admin/setup">{{ t('admin.setup.title') }}</a>
        </div>
      }

      <hc-admin-quick />

      @if (!loaded()) {
        <div class="cards" aria-hidden="true">
          @for (n of [1, 2, 3, 4]; track n) {
            <div class="card skeleton"></div>
          }
        </div>
      } @else {
        <section aria-labelledby="todo-title">
          <h2 id="todo-title">{{ t('admin.overview.todo') }}</h2>
          @if (todo().length) {
            <ul class="todo">
              @for (m of todo(); track m.key) {
                <li>
                  <mat-icon aria-hidden="true">{{ m.icon || 'pending_actions' }}</mat-icon>
                  <div class="what">
                    <strong>{{ t('admin.overview.metrics.' + m.key) }}</strong>
                    @if (m.oldest) {
                      <span class="muted">{{
                        t('admin.overview.waiting', { time: ago(m.oldest) })
                      }}</span>
                    }
                  </div>
                  <span
                    class="count"
                    [attr.aria-label]="t('admin.overview.pending', { count: m.value })"
                    >{{ m.value | number: undefined : language.current() }}</span
                  >
                  <a
                    mat-flat-button
                    [routerLink]="link(m)"
                    [attr.aria-label]="
                      t('admin.overview.handleWhat', { what: t('admin.overview.metrics.' + m.key) })
                    "
                    >{{ t('admin.overview.handle') }}</a
                  >
                </li>
              }
            </ul>
          } @else {
            <p class="clear" role="status">
              <mat-icon>task_alt</mat-icon>{{ t('admin.overview.allClear') }}
            </p>
          }
        </section>

        @for (g of cardGroups; track g) {
          @if (byGroup()[g].length) {
            <section [attr.aria-labelledby]="'g-' + g">
              <h2 [id]="'g-' + g">{{ t('admin.overview.groups.' + g) }}</h2>
              <div class="cards">
                @for (m of byGroup()[g]; track m.key) {
                  <a
                    class="card"
                    [class.alert]="alert(m)"
                    [class.ok]="g === 'SYSTEM' && !alert(m)"
                    [routerLink]="link(m)"
                  >
                    <mat-icon aria-hidden="true">{{ m.icon || 'insights' }}</mat-icon>
                    <span class="value"
                      >{{ m.value | number: undefined : language.current()
                      }}{{ m.key === 'aiBudgetPercent' ? ' %' : '' }}</span
                    >
                    <span class="label">{{ t('admin.overview.metrics.' + m.key) }}</span>
                  </a>
                }
              </div>
            </section>
          }
        }

        @if (trends().length) {
          <section aria-labelledby="trends-title">
            <h2 id="trends-title">{{ t('admin.overview.trendsTitle', { days: period }) }}</h2>
            <div class="cards trends">
              @for (c of trends(); track c.key) {
                <div class="card trend">
                  <span class="label">
                    <mat-icon aria-hidden="true">{{ c.icon }}</mat-icon>{{
                      t('admin.overview.trends.' + c.key)
                    }}
                  </span>
                  <span class="value">{{ c.total | number: undefined : language.current() }}</span>
                  <svg viewBox="0 0 100 32" preserveAspectRatio="none" aria-hidden="true">
                    <polyline [attr.points]="c.points" />
                  </svg>
                  <span
                    class="change"
                    [class.up]="(c.change ?? 0) > 0"
                    [class.down]="(c.change ?? 0) < 0"
                  >
                    @if (c.change === null) {
                      {{ t('admin.overview.noPrevious') }}
                    } @else {
                      {{ c.change > 0 ? '+' : '' }}{{ c.change }} %
                      {{ t('admin.overview.vsPrevious') }}
                    }
                  </span>
                </div>
              }
            </div>
          </section>
        }

        @if (byGroup()['ACTIVITY'].length) {
          <section aria-labelledby="g-ACTIVITY">
            <h2 id="g-ACTIVITY">{{ t('admin.overview.groups.ACTIVITY') }}</h2>
            <div class="cards">
              @for (m of byGroup()['ACTIVITY']; track m.key) {
                <a class="card" [routerLink]="link(m)">
                  <mat-icon aria-hidden="true">{{ m.icon || 'insights' }}</mat-icon>
                  <span class="value">{{ m.value | number: undefined : language.current() }}</span>
                  <span class="label">{{ t('admin.overview.metrics.' + m.key) }}</span>
                </a>
              }
            </div>
          </section>
        }
      }

      <h2>{{ t('admin.overview.sections') }}</h2>
      @for (area of sections(); track area.id) {
        <h3 class="area">
          <mat-icon aria-hidden="true">{{ area.icon || 'folder' }}</mat-icon>{{ area.label }}
        </h3>
        <div class="grid">
          @for (item of area.children; track item.id) {
            <a class="tile" [routerLink]="item.route">
              <mat-card appearance="outlined">
                <mat-card-content>
                  <mat-icon aria-hidden="true">{{ item.icon || 'tune' }}</mat-icon>
                  <span class="tile-label">{{ item.label }}</span>
                </mat-card-content>
              </mat-card>
            </a>
          }
        </div>
      }
    </ng-container>
  `,
  styles: `
    .setup-banner {
      flex-wrap: wrap;
      align-items: center;
      span {
        flex: 1 1 160px;
      }
      a {
        flex: none;
      }
    }
    h2 {
      font: var(--mat-sys-title-medium);
      margin: 24px 0 12px;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .todo {
      list-style: none;
      margin: 0;
      padding: 0;
      max-width: 860px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      overflow: hidden;
      li {
        display: flex;
        align-items: center;
        gap: 14px;
        padding: 12px 16px;
        & + li {
          border-top: 1px solid var(--mat-sys-outline-variant);
        }
        > mat-icon {
          color: var(--mat-sys-error);
        }
      }
      .what {
        flex: 1;
        min-width: 0;
        display: flex;
        flex-direction: column;
      }
      .count {
        min-width: 36px;
        padding: 2px 10px;
        border-radius: var(--hc-control-radius);
        text-align: center;
        font: var(--mat-sys-title-small);
        background: var(--mat-sys-error-container);
        color: var(--mat-sys-on-error-container);
      }
    }
    .clear {
      display: flex;
      align-items: center;
      gap: 8px;
      color: var(--mat-sys-primary);
    }
    .cards {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(170px, 1fr));
      gap: 12px;
    }
    .card {
      display: flex;
      flex-direction: column;
      gap: 4px;
      padding: 16px;
      min-height: 96px;
      border-radius: var(--hc-radius);
      border: 1px solid var(--mat-sys-outline-variant);
      background: var(--mat-sys-surface-container-low);
      color: inherit;
      text-decoration: none;
      &:is(a):hover {
        background: var(--mat-sys-surface-container-high);
      }
      &.alert {
        border-color: var(--mat-sys-error);
        background: var(--mat-sys-error-container);
        color: var(--mat-sys-on-error-container);
      }
      &.ok mat-icon {
        color: var(--mat-sys-primary);
      }
      &.skeleton {
        background: var(--mat-sys-surface-container);
      }
    }
    .value {
      font: var(--mat-sys-headline-small);
    }
    .label {
      display: flex;
      align-items: center;
      gap: 6px;
      font: var(--mat-sys-body-medium);
      mat-icon {
        font-size: 18px;
        width: 18px;
        height: 18px;
      }
    }
    .trend {
      svg {
        width: 100%;
        height: 36px;
        polyline {
          fill: none;
          stroke: var(--mat-sys-primary);
          stroke-width: 1.5;
          vector-effect: non-scaling-stroke;
        }
      }
      .change {
        font: var(--mat-sys-body-small);
        color: var(--mat-sys-on-surface-variant);
        &.up {
          color: var(--mat-sys-primary);
        }
        &.down {
          color: var(--mat-sys-error);
        }
      }
    }
    .area {
      display: flex;
      align-items: center;
      gap: 8px;
      font: var(--mat-sys-title-small);
      color: var(--mat-sys-on-surface-variant);
      margin: 20px 0 8px;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
      gap: 12px;
    }
    .tile {
      text-decoration: none;
      color: inherit;
    }
    .tile mat-card-content {
      display: flex;
      align-items: center;
      gap: 12px;
      mat-icon {
        color: var(--mat-sys-primary);
      }
    }
    .tile-label {
      font: var(--mat-sys-title-small);
    }
  `,
})
export class AdminHome implements OnInit {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly navigation = inject(NavigationService);
  protected readonly language = inject(LanguageService);

  protected readonly period = PERIOD;
  /** Grupos que se pintan como tarjetas (Actividad va después de las tendencias). */
  protected readonly cardGroups: AdminMetric['group'][] = ['SECURITY', 'SYSTEM'];
  protected readonly metrics = signal<AdminMetric[]>([]);
  /** Imprescindibles de la puesta en marcha que faltan (ADR-110). */
  protected readonly setupPending = signal(0);
  private readonly series = signal<AdminTrend[]>([]);
  protected readonly loaded = signal(false);

  /** Áreas del panel con sus pantallas (los grupos del menú ADMIN, ADR-086). */
  protected readonly sections = computed(() =>
    this.navigation.nav().admin.filter((i) => i.route.startsWith('#') && i.children.length),
  );
  protected readonly byGroup = computed(() => {
    const out: Record<AdminMetric['group'], AdminMetric[]> = {
      ATTENTION: [],
      SECURITY: [],
      ACTIVITY: [],
      SYSTEM: [],
    };
    for (const m of this.metrics()) out[m.group].push(m);
    return out;
  });
  /** Lo que espera una acción, lo más antiguo primero. */
  protected readonly todo = computed(() =>
    this.byGroup()
      .ATTENTION.filter((m) => m.value > 0)
      .sort((a, b) => (a.oldest ?? '9999').localeCompare(b.oldest ?? '9999')),
  );
  protected readonly trends = computed<TrendCard[]>(() =>
    this.series().map((s) => {
      const last = s.counts.slice(-PERIOD);
      const before = s.counts.slice(0, -PERIOD);
      const total = last.reduce((a, b) => a + b, 0);
      const previous = before.reduce((a, b) => a + b, 0);
      const max = Math.max(1, ...last);
      const points = last
        .map(
          (v, i) =>
            `${((i / Math.max(1, last.length - 1)) * 100).toFixed(1)},${(30 - (v / max) * 28).toFixed(1)}`,
        )
        .join(' ');
      return {
        key: s.key,
        icon: s.icon ?? 'insights',
        total,
        previous,
        change: previous === 0 ? null : Math.round(((total - previous) / previous) * 100),
        points,
      };
    }),
  );

  ngOnInit(): void {
    Promise.all([
      this.api.invoke(getAdminOverview).then((m) => this.metrics.set(m)),
      this.api
        .invoke(listSetupChecks, {})
        .then((c) => this.setupPending.set(pendingRequired(c)))
        .catch(() => this.setupPending.set(0)),
      this.api
        .invoke(getAdminTrends, { days: PERIOD * 2 })
        .then((t) => this.series.set(t.series))
        .catch(() => this.series.set([])),
    ])
      .catch(() => this.metrics.set([]))
      .finally(() => this.loaded.set(true));
  }

  /** Seguridad y sistema: en rojo si hay algo; el gasto de IA, a partir del 80 %. */
  protected alert(m: AdminMetric): boolean {
    if (m.key === 'aiBudgetPercent') return m.value >= 80;
    return m.group !== 'ACTIVITY' && m.value > 0;
  }

  /** «hace 3 días», en el idioma de la interfaz. */
  protected ago(iso: string): string {
    const days = Math.floor((Date.now() - new Date(iso).getTime()) / 86_400_000);
    const rtf = new Intl.RelativeTimeFormat(this.language.current(), { numeric: 'auto' });
    if (days >= 1) return rtf.format(-days, 'day');
    const minutes = Math.max(0, Math.floor((Date.now() - new Date(iso).getTime()) / 60_000));
    return minutes >= 60
      ? rtf.format(-Math.floor(minutes / 60), 'hour')
      : rtf.format(-minutes, 'minute');
  }

  /** Las rutas pueden llevar filtros (?origin=…). */
  protected link(m: AdminMetric): UrlTree | null {
    return m.route ? this.router.parseUrl(m.route) : null;
  }
}
