import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getPerformance } from '../../api/fn/performance-controller/get-performance';
import { EndpointTimeView } from '../../api/models/endpoint-time-view';
import { PerformanceView } from '../../api/models/performance-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';

const SORTS = ['averageMs', 'p95Ms', 'maxMs', 'count', 'errors'] as const;
type Sort = (typeof SORTS)[number];

/** Qué parte de la API se mira: la de la gente o la del panel, que puede tardar más (ADR-324). */
const ZONES = ['web', 'admin'] as const;
type Zone = (typeof ZONES)[number];

/** Lo que se nota al usar la web: a partir de aquí, la fila va marcada. */
export const SLOW_MS = 500;

/** Cómo va el servidor (/admin/performance, ADR-202): conexiones y tiempos de cada dirección de la API. */
@Component({
  selector: 'hc-admin-performance',
  imports: [
    DatePipe,
    MatButtonModule,
    MatChipsModule,
    MatIconModule,
    MatProgressBarModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <header class="head">
        <h1 class="page-title">{{ t('admin.performance.title') }}</h1>
        <div class="actions">
          <button mat-stroked-button [disabled]="loading()" (click)="load()">
            <mat-icon>refresh</mat-icon>{{ t('admin.performance.refresh') }}
          </button>
        </div>
      </header>
      @if (failed(); as key) {
        <p class="notice error"><mat-icon>error</mat-icon> {{ t(key) }}</p>
      } @else if (!data()) {
        <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
      }
      @if (data(); as d) {
        <p class="muted">
          {{
            t('admin.performance.lead', {
              since: d.since | date: 'short' : undefined : language.current(),
            })
          }}
        </p>
        <mat-chip-listbox
          class="hc-scroll-chips zones"
          [attr.aria-label]="t('admin.performance.zone')"
          [value]="zone()"
          hideSingleSelectionIndicator
        >
          @for (z of zones; track z) {
            <mat-chip-option [value]="z" [selectable]="zone() !== z" (click)="zone.set(z)">{{
              t('admin.performance.zones.' + z)
            }}</mat-chip-option>
          }
        </mat-chip-listbox>
        <dl class="tiles">
          <div>
            <dt>{{ t('admin.performance.requests') }}</dt>
            <dd>{{ num(sum().requests) }}</dd>
          </div>
          <div>
            <dt>{{ t('admin.performance.average') }}</dt>
            <dd>{{ ms(sum().averageMs) }}</dd>
          </div>
          <div [class.bad]="sum().errors">
            <dt>{{ t('admin.performance.errors') }}</dt>
            <dd>{{ num(sum().errors) }}</dd>
          </div>
          <div>
            <dt>{{ t('admin.performance.live') }}</dt>
            <dd>{{ num(d.liveConnections) }}</dd>
          </div>
          <div [class.bad]="d.databaseWaiting">
            <dt>{{ t('admin.performance.database') }}</dt>
            <dd>{{ d.databaseActive }} / {{ d.databaseMax }}</dd>
            @if (d.databaseWaiting) {
              <dd class="hint">
                {{ t('admin.performance.waiting', { count: d.databaseWaiting }) }}
              </dd>
            }
          </div>
          <div [class.bad]="d.pendingEvents">
            <dt>{{ t('admin.performance.pending') }}</dt>
            <dd>{{ num(d.pendingEvents) }}</dd>
            <dd class="hint">{{ t('admin.performance.pendingHint') }}</dd>
          </div>
        </dl>
        <mat-chip-listbox
          class="hc-scroll-chips"
          [attr.aria-label]="t('admin.performance.sort')"
          [value]="sort()"
          hideSingleSelectionIndicator
        >
          @for (s of sorts; track s) {
            <mat-chip-option [value]="s" [selectable]="sort() !== s" (click)="sort.set(s)">{{
              t('admin.performance.sorts.' + s)
            }}</mat-chip-option>
          }
        </mat-chip-listbox>
        <div
          class="table-wrap"
          tabindex="0"
          role="region"
          [attr.aria-label]="t('admin.performance.title')"
        >
          <table>
            <thead>
              <tr>
                <th>{{ t('admin.performance.path') }}</th>
                <th>{{ t('admin.performance.times') }}</th>
                <th>{{ t('admin.performance.average') }}</th>
                <th>{{ t('admin.performance.p95') }}</th>
                <th>{{ t('admin.performance.max') }}</th>
                <th>{{ t('admin.performance.rejected') }}</th>
                <th>{{ t('admin.performance.errors') }}</th>
              </tr>
            </thead>
            <tbody>
              @for (e of rows(); track e.method + e.path) {
                <tr [class.slow]="e.averageMs >= slow">
                  <td>
                    <code>{{ e.method }} {{ e.path.replace('/api/v1', '') }}</code>
                  </td>
                  <td>{{ num(e.count) }}</td>
                  <td>{{ ms(e.averageMs) }}</td>
                  <td>{{ ms(e.p95Ms) }}</td>
                  <td>{{ ms(e.maxMs) }}</td>
                  <td>{{ num(e.rejected) }}</td>
                  <td>{{ num(e.errors) }}</td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      }
    </ng-container>
  `,
  styles: `
    .muted,
    dt,
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    .tiles {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
      gap: 12px;
      margin: 0 0 16px;
      > div {
        padding: 12px 16px;
        border-radius: var(--hc-radius);
        background: var(--mat-sys-surface-container);
      }
      .bad dd {
        color: var(--mat-sys-error);
      }
    }
    dt,
    .hint {
      font: var(--mat-sys-body-small);
    }
    dd {
      margin: 0;
    }
    dd:not(.hint) {
      font: var(--mat-sys-headline-small);
    }
    .zones {
      margin-bottom: 12px;
    }
    .table-wrap {
      overflow-x: auto;
      margin-top: 12px;
    }
    table {
      width: 100%;
      border-collapse: collapse;
      font-variant-numeric: tabular-nums;
    }
    th,
    td {
      padding: 8px 12px;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      text-align: right;
      white-space: nowrap;
      &:first-child {
        text-align: left;
      }
    }
    .slow td {
      color: var(--mat-sys-error);
    }
  `,
})
export class AdminPerformance {
  private readonly api = inject(Api);
  protected readonly language = inject(LanguageService);
  protected readonly sorts = SORTS;
  protected readonly slow = SLOW_MS;
  protected readonly data = signal<PerformanceView | null>(null);
  protected readonly loading = signal(false);
  protected readonly failed = signal<string | null>(null);
  protected readonly sort = signal<Sort>('averageMs');
  protected readonly zones = ZONES;
  protected readonly zone = signal<Zone>('web');
  private readonly endpoints = computed(() =>
    (this.data()?.endpoints ?? []).filter(
      (e) => e.path.startsWith('/api/v1/admin') === (this.zone() === 'admin'),
    ),
  );
  /** Los totales, solo de la zona elegida. */
  protected readonly sum = computed(() => {
    const list = this.endpoints();
    const requests = list.reduce((n, e) => n + e.count, 0);
    const time = list.reduce((n, e) => n + e.averageMs * e.count, 0);
    return {
      requests,
      averageMs: requests ? time / requests : 0,
      errors: list.reduce((n, e) => n + e.errors, 0),
    };
  });
  protected readonly rows = computed<EndpointTimeView[]>(() => {
    const key = this.sort();
    return [...this.endpoints()].sort((a, b) => b[key] - a[key]);
  });

  constructor() {
    void this.load();
  }

  protected async load(): Promise<void> {
    this.loading.set(true);
    try {
      this.data.set(await this.api.invoke(getPerformance));
      this.failed.set(null);
    } catch (e) {
      this.failed.set(problemKey(e));
    } finally {
      this.loading.set(false);
    }
  }

  protected num(n: number): string {
    return n.toLocaleString(this.language.current());
  }

  protected ms(n: number): string {
    return n >= 1000
      ? (n / 1000).toLocaleString(this.language.current(), { maximumFractionDigits: 1 }) + ' s'
      : Math.round(n) + ' ms';
  }
}
