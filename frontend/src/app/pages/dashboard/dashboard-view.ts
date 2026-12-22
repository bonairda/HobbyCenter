import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getWidgetData } from '../../api/fn/dashboards-controller/get-widget-data';
import { DashboardView as DashboardModel } from '../../api/models/dashboard-view';
import { DashboardWidgetView } from '../../api/models/dashboard-widget-view';
import { WidgetDataView } from '../../api/models/widget-data-view';
import { LanguageService } from '../../core/i18n/language.service';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { SECTION, groupBySection } from './sections';
import { WidgetBody } from './widget-body';

/**
 * Rejilla de solo lectura de un dashboard: 12 columnas con colocación «dense», que es el
 * mismo algoritmo con el que el servidor calcula x/y (ADR-039). En móvil, una columna.
 */
@Component({
  selector: 'hc-dashboard-view',
  imports: [RouterLink, TranslocoDirective, WidgetBody],
  template: `
    <ng-container *transloco="let t">
      @let d = dashboard();
      <div
        class="panel"
        [class.filled]="d.themeTokens['header'] === 'filled'"
        [style.--hc-accent]="d.themeAccent || d.hobbyColor || null"
        [style.--hc-surface]="d.themeTokens['surface'] || null"
        [style.--hc-surface-dark]="d.themeTokens['surfaceDark'] || null"
        [style.--hc-radius]="
          d.themeTokens['radius'] != null ? d.themeTokens['radius'] + 'px' : null
        "
      >
        @for (g of groups(); track $index) {
          @if (g.head; as s) {
            <!-- Cada sección, con el color de su hobby (ADR-245) -->
            <header
              class="section"
              [class.nested]="g.nested"
              [style.--hc-section]="s.hobbyColor || null"
            >
              @if (g.nested) {
                <h3>{{ title(s) || t('dashboard.section.untitled') }}</h3>
              } @else {
                <h2>{{ title(s) || t('dashboard.section.untitled') }}</h2>
              }
              @if (s.hobby && s.hobby !== d.hobby) {
                <a
                  [routerLink]="['/h', s.hobby]"
                  [queryParams]="s.part && hasSections(s.hobby) ? { section: s.part } : null"
                  >{{ s.partName || s.hobbyName }}</a
                >
              }
            </header>
          }
          @if (g.widgets.length) {
            <div class="grid" [class.nested]="g.nested">
              @for (w of g.widgets; track w.id) {
                <section
                  class="widget"
                  [style.grid-column]="'span ' + w.w"
                  [style.--h]="w.h"
                  [style.grid-row]="'span ' + w.h"
                >
                  <!-- Un widget de estado se llama como el suyo: «Jugando», «Viendo»… (ADR-172) -->
                  <h2>{{ data()[w.id]?.statusLabel || w.name }}</h2>
                  <hc-widget-body [data]="data()[w.id] ?? null" [hobby]="w.hobby" />
                </section>
              }
            </div>
          }
        } @empty {
          <p class="empty">{{ t('dashboard.emptyDashboard') }}</p>
        }
      </div>
    </ng-container>
  `,
  styles: `
    .panel {
      display: grid;
      gap: 16px;
    }
    .section {
      display: flex;
      flex-wrap: wrap;
      align-items: baseline;
      gap: 4px 12px;
      margin-top: 8px;
      padding-bottom: 6px;
      border-bottom: 2px solid var(--hc-section, var(--hc-accent, var(--mat-sys-primary)));
      h2,
      h3 {
        flex: 1;
        margin: 0;
        overflow-wrap: anywhere;
      }
      h2 {
        font: var(--mat-sys-title-large);
      }
      h3 {
        font: var(--mat-sys-title-medium);
      }
      a {
        color: var(--mat-sys-on-surface-variant);
        font: var(--mat-sys-label-large);
      }
      &.nested {
        margin: 0 0 0 16px;
        border-bottom-width: 1px;
      }
    }
    .grid.nested {
      margin-left: 16px;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(12, minmax(0, 1fr));
      /* El tamaño lo decide quien monta el panel, tenga o no contenido (ADR-196): lo que no cabe se
         desplaza dentro. Las mismas filas que el editor */
      grid-auto-rows: 150px;
      grid-auto-flow: row dense;
      gap: 16px;
    }
    .widget {
      display: flex;
      flex-direction: column;
      min-width: 0;
      padding: 12px 16px;
      border-radius: var(--hc-radius);
      /* light-dark: el claro u oscuro que eligió la persona, no el del sistema (ADR-240) */
      background: light-dark(
        var(--hc-surface, var(--mat-sys-surface-container-low)),
        var(--hc-surface-dark, var(--mat-sys-surface-container-low))
      );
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
    .empty {
      color: var(--mat-sys-on-surface-variant);
    }
    @media (max-width: 719px) {
      /* En el móvil el sangrado quita sitio: basta con la línea y el tamaño del título */
      .section.nested,
      .grid.nested {
        margin-left: 0;
      }
      .grid {
        grid-template-columns: 1fr;
        grid-auto-rows: auto;
      }
      /* En una columna crece con lo que tiene, sin bajar de su alto ni ocupar toda la pantalla */
      .widget {
        grid-column: 1 / -1 !important;
        grid-row: auto !important;
        min-height: min(420px, calc(var(--h) * 150px));
        max-height: 420px;
      }
    }
  `,
})
export class DashboardView {
  private readonly api = inject(Api);
  private readonly language = inject(LanguageService);
  private readonly sections = inject(HobbySections);
  readonly dashboard = input.required<DashboardModel>();
  protected readonly groups = computed(() => groupBySection(this.dashboard().widgets));
  protected readonly data = signal<Record<string, WidgetDataView>>({});

  constructor() {
    effect(() => {
      const d = this.dashboard();
      this.language.current();
      untracked(() => {
        this.data.set({});
        for (const w of d.widgets.filter((x) => x.widget !== SECTION)) {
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

  protected title(s: DashboardWidgetView): string {
    return String(s.config['title'] ?? '') || s.partName || s.hobbyName || '';
  }

  /** La categoría es una sección del hobby (un juego de cartas) y no un tipo de contenido. */
  protected hasSections(hobby: string): boolean {
    return this.sections.of(hobby).length > 0;
  }
}
