import { Component, computed, inject, input, output } from '@angular/core';
import { DatePipe } from '@angular/common';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { AuditStatsView } from '../../api/models/audit-stats-view';
import { LanguageService } from '../../core/i18n/language.service';

interface DayBar {
  day: string;
  total: number;
  parts: { family: string; count: number }[];
}

/**
 * Gráfica del registro de auditoría (/admin/audit): una barra por día del periodo, apilada por
 * familia de acción. Pulsar una barra filtra ese día (y volver a pulsarla lo quita).
 */
@Component({
  selector: 'hc-audit-chart',
  imports: [DatePipe, MatTooltipModule, TranslocoDirective],
  template: `
    <section class="chart-card" aria-labelledby="chart-title" *transloco="let t">
      <div class="card-head">
        <h2 id="chart-title">{{ t('admin.audit.perDay') }}</h2>
        <span class="muted">{{ t('admin.audit.count', { count: total() }) }}</span>
      </div>
      @if (bars().length) {
        <div class="chart" role="list">
          @for (b of bars(); track b.day) {
            <button
              type="button"
              role="listitem"
              class="bar"
              [class.on]="selected() === b.day"
              [matTooltip]="barTip(b)"
              [attr.aria-label]="barTip(b)"
              (click)="day.emit(b.day)"
            >
              <span class="stack" [style.height.%]="(b.total / maxBar()) * 100">
                @for (p of b.parts; track p.family) {
                  <span
                    class="seg"
                    [attr.data-family]="p.family"
                    [style.flex-grow]="p.count"
                  ></span>
                }
              </span>
            </button>
          }
        </div>
        <div class="axis muted">
          <span>{{ bars()[0].day + 'T00:00:00Z' | date: 'd MMM' : 'UTC' : lang.current() }}</span>
          <span>{{
            bars()[bars().length - 1].day + 'T00:00:00Z' | date: 'd MMM' : 'UTC' : lang.current()
          }}</span>
        </div>
        <ul class="legend">
          @for (f of families(); track f) {
            <li>
              <span class="dot" [attr.data-family]="f"></span>
              {{ t('admin.audit.family.' + f) }}
            </li>
          }
        </ul>
      } @else {
        <p class="muted">{{ t('admin.audit.empty') }}</p>
      }
    </section>
  `,
  styles: `
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .chart-card {
      height: 100%;
      box-sizing: border-box;
      display: flex;
      flex-direction: column;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      padding: 16px;
      background: var(--mat-sys-surface-container-low);
    }
    h2 {
      font: var(--mat-sys-title-small);
      margin: 0 0 8px;
    }
    .card-head {
      display: flex;
      justify-content: space-between;
      align-items: baseline;
    }
    .chart {
      display: flex;
      align-items: flex-end;
      gap: 3px;
      flex: 1;
      min-height: 160px;
      margin-top: 8px;
    }
    .bar {
      all: unset;
      cursor: pointer;
      flex: 1;
      min-width: 4px;
      max-width: 48px;
      height: 100%;
      display: flex;
      align-items: flex-end;
      border-radius: var(--hc-radius-sm);
      &:hover,
      &:focus-visible {
        background: var(--mat-sys-surface-container-high);
      }
      &.on {
        outline: 2px solid var(--mat-sys-primary);
      }
    }
    .stack {
      width: 100%;
      min-height: 2px;
      display: flex;
      flex-direction: column-reverse;
      border-radius: var(--hc-radius-sm) var(--hc-radius-sm) 0 0;
      overflow: hidden;
    }
    .seg {
      background: var(--fam, var(--fam-other));
      min-height: 1px;
    }
    .axis {
      display: flex;
      justify-content: space-between;
      font: var(--mat-sys-body-small);
      margin-top: 4px;
    }
    .legend {
      list-style: none;
      display: flex;
      flex-wrap: wrap;
      gap: 12px;
      padding: 0;
      margin: 8px 0 0;
      font: var(--mat-sys-body-small);
      li {
        display: inline-flex;
        align-items: center;
        gap: 6px;
      }
    }
    .dot {
      width: 10px;
      height: 10px;
      border-radius: var(--hc-radius-sm);
      background: var(--fam, var(--fam-other));
    }
  `,
})
export class AuditChart {
  readonly stats = input.required<AuditStatsView>();
  readonly total = input(0);
  /** Último día del periodo filtrado (si no, hoy). */
  readonly to = input<string | null | undefined>();
  /** Día filtrado ahora mismo (se resalta su barra). */
  readonly selected = input<string | null>();
  readonly day = output<string>();
  protected readonly lang = inject(LanguageService);
  private readonly i18n = inject(TranslocoService);

  /** Una barra por día del periodo (también los días sin nada). */
  protected readonly bars = computed<DayBar[]>(() => {
    const s = this.stats();
    const byDay = new Map<string, DayBar>();
    for (const d of s.days) {
      const bar = byDay.get(d.day) ?? { day: d.day, total: 0, parts: [] };
      bar.total += d.count;
      bar.parts.push({ family: d.family, count: d.count });
      byDay.set(d.day, bar);
    }
    if (byDay.size === 0) return [];
    const to = this.to();
    const last = to ? new Date(to + 'T00:00:00Z') : new Date();
    const out: DayBar[] = [];
    for (
      let d = utcDay(new Date(s.since));
      d <= utcDay(last) && out.length < 120;
      d.setUTCDate(d.getUTCDate() + 1)
    ) {
      const key = d.toISOString().substring(0, 10);
      out.push(byDay.get(key) ?? { day: key, total: 0, parts: [] });
    }
    return out;
  });
  protected readonly maxBar = computed(() => Math.max(1, ...this.bars().map((b) => b.total)));
  protected readonly families = computed(() => [
    ...new Set(this.stats().days.map((d) => d.family)),
  ]);

  protected barTip(b: DayBar): string {
    const date = new Date(b.day + 'T00:00:00Z').toLocaleDateString(this.lang.current(), {
      day: 'numeric',
      month: 'short',
      timeZone: 'UTC',
    });
    const parts = b.parts
      .map((p) => this.i18n.translate('admin.audit.family.' + p.family) + ': ' + p.count)
      .join(' · ');
    return `${date} — ${b.total}${parts ? ' (' + parts + ')' : ''}`;
  }
}

function utcDay(d: Date): Date {
  return new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate()));
}
