import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getWidgetData } from '../../api/fn/dashboards-controller/get-widget-data';
import { DashboardView as DashboardModel } from '../../api/models/dashboard-view';
import { WidgetDataView } from '../../api/models/widget-data-view';
import { LanguageService } from '../../core/i18n/language.service';
import { WidgetBody } from './widget-body';

/**
 * Rejilla de solo lectura de un dashboard: 12 columnas con colocación «dense», que es el
 * mismo algoritmo con el que el servidor calcula x/y (ADR-039). En móvil, una columna.
 */
@Component({
  selector: 'hc-dashboard-view',
  imports: [TranslocoDirective, WidgetBody],
  template: `
    <ng-container *transloco="let t">
      @let d = dashboard();
      <div
        class="grid"
        [class.filled]="d.themeTokens['header'] === 'filled'"
        [style.--hc-accent]="d.themeAccent || d.hobbyColor || null"
        [style.--hc-surface]="d.themeTokens['surface'] || null"
        [style.--hc-surface-dark]="d.themeTokens['surfaceDark'] || null"
        [style.--hc-radius]="
          d.themeTokens['radius'] != null ? d.themeTokens['radius'] + 'px' : null
        "
      >
        @for (w of d.widgets; track w.id) {
          @let empty = isEmpty(data()[w.id]);
          <section
            class="widget"
            [class.is-empty]="empty"
            [style.grid-column]="'span ' + w.w"
            [style.grid-row]="'span ' + (empty ? 1 : w.h)"
            [style.min-height.px]="empty ? null : w.h * 150 + (w.h - 1) * 16"
          >
            <!-- Un widget de estado se llama como el suyo: «Jugando», «Viendo»… (ADR-172) -->
            <h2>{{ data()[w.id]?.statusLabel || w.name }}</h2>
            <hc-widget-body [data]="data()[w.id] ?? null" />
          </section>
        } @empty {
          <p class="empty">{{ t('dashboard.emptyDashboard') }}</p>
        }
      </div>
    </ng-container>
  `,
  styles: `
    .grid {
      display: grid;
      grid-template-columns: repeat(12, minmax(0, 1fr));
      /* Filas a la medida: cada widget con datos guarda su alto (min-height) y uno vacío encoge */
      grid-auto-rows: auto;
      grid-auto-flow: row dense;
      gap: 16px;
    }
    .widget {
      display: flex;
      flex-direction: column;
      min-width: 0;
      padding: 12px 16px;
      border-radius: var(--hc-radius);
      background: var(--hc-surface, var(--mat-sys-surface-container-low));
      border: 1px solid var(--mat-sys-outline-variant);
      h2 {
        font: var(--mat-sys-title-small);
        margin: 0 0 8px;
        display: flex;
        align-items: center;
        gap: 8px;
        /* Punto de color del tema en lugar de la franja superior: más limpio */
        &::before {
          content: '';
          width: 8px;
          height: 8px;
          border-radius: 50%;
          background: var(--hc-accent, var(--mat-sys-primary));
          flex: none;
        }
      }
      hc-widget-body {
        flex: 1;
        min-height: 0;
      }
    }
    /* Tema oscuro: la superficie oscura del tema si la tiene */
    :host-context(.dark) .widget,
    :host-context([data-theme='dark']) .widget {
      background: var(--hc-surface-dark, var(--mat-sys-surface-container-low));
    }
    @media (prefers-color-scheme: dark) {
      :host-context(:root:not(.light)) .widget {
        background: var(--hc-surface-dark, var(--mat-sys-surface-container-low));
      }
    }
    /* Cabecera rellena con el color de acento */
    .filled .widget {
      padding-top: 0;
      h2 {
        margin: 0 -16px 8px;
        padding: 8px 16px;
        background: var(--hc-accent, var(--mat-sys-primary));
        color: #fff;
        border-radius: var(--hc-radius) var(--hc-radius) 0 0;
        &::before {
          background: #fff;
        }
      }
    }
    /* Sin datos: ocupa lo que su texto, no el alto reservado (ADR-114) */
    .widget.is-empty {
      align-self: start;
    }
    .empty {
      grid-column: 1 / -1;
      color: var(--mat-sys-on-surface-variant);
    }
    @media (max-width: 719px) {
      .grid {
        grid-template-columns: 1fr;
        grid-auto-rows: minmax(120px, auto);
      }
      .widget {
        grid-column: 1 / -1 !important;
        grid-row: auto !important;
        min-height: 0 !important;
        max-height: 420px;
      }
    }
  `,
})
export class DashboardView {
  /** El widget no tiene nada que enseñar (listas vacías, sin cifras ni texto). */
  protected isEmpty(d: WidgetDataView | null | undefined): boolean {
    if (!d || d.state !== 'OK' || d.text) return false;
    // Un resumen todo a cero se enseña, pero sin reservar el alto de uno con datos
    if (d.summary) {
      const s = d.summary;
      return (
        !s.values.length &&
        !s.collectionCount &&
        !s.totalQuantity &&
        !s.trackedCount &&
        !s.hobbyCount &&
        !s.wishlistCount
      );
    }
    const lists = [
      d.achievements,
      d.activities,
      d.communities,
      d.goals,
      d.hobbies,
      d.items,
      d.news,
    ];
    if (lists.some((l) => !!l?.length)) return false;
    return !d.statuses?.some((s) => s.count > 0);
  }

  private readonly api = inject(Api);
  private readonly language = inject(LanguageService);
  readonly dashboard = input.required<DashboardModel>();
  protected readonly data = signal<Record<string, WidgetDataView>>({});

  constructor() {
    effect(() => {
      const d = this.dashboard();
      this.language.current();
      untracked(() => {
        this.data.set({});
        for (const w of d.widgets) {
          this.api
            .invoke(getWidgetData, { id: d.id, widgetId: w.id })
            .then((data) => this.data.update((m) => ({ ...m, [w.id]: data })))
            .catch(() =>
              this.data.update((m) => ({
                ...m,
                [w.id]: { widget: w.widget, state: 'UNAVAILABLE' } as WidgetDataView,
              })),
            );
        }
      });
    });
  }
}
