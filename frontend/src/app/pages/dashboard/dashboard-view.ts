import { SavedCopies } from '../../core/network/saved-copies';
import {
  Component,
  computed,
  effect,
  inject,
  input,
  model,
  signal,
  untracked,
  viewChildren,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getWidgetData } from '../../api/fn/dashboards-controller/get-widget-data';
import { DashboardView as DashboardModel } from '../../api/models/dashboard-view';
import { DashboardWidgetView } from '../../api/models/dashboard-widget-view';
import { WidgetDataView } from '../../api/models/widget-data-view';
import { LanguageService } from '../../core/i18n/language.service';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { PartChips } from '../../shared/part-chips';
import { roomFor } from './room';
import { SECTION, groupBySection } from './sections';
import { WidgetGrid } from './widget-grid';

/** Un dashboard, para verlo: sus secciones y, en cada una, los bloques del tamaño de sus datos (ADR-370). */
@Component({
  selector: 'hc-dashboard-view',
  imports: [PartChips, RouterLink, TranslocoDirective, WidgetGrid],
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
        @if (chips() && place().hobby && !d.part && !within()?.part) {
          <hc-part-chips
            [hobby]="place().hobby"
            [part]="place().part"
            (picked)="picked.set($event)"
          />
        }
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
            <hc-widget-grid
              [class.nested]="g.nested"
              [style.--hc-accent]="g.head?.hobbyColor || null"
              [widgets]="g.widgets"
              [data]="data()"
              [scope]="scope"
              [room]="rooms()[$index] ?? 0"
            />
          }
        } @empty {
          <p class="empty">{{ t('dashboard.emptyDashboard') }}</p>
        }
      </div>
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
    }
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
    hc-widget-grid.nested {
      margin-left: 16px;
    }
    .empty {
      color: var(--mat-sys-on-surface-variant);
    }
    @media (max-width: 719px) {
      /* En el móvil el sangrado quita sitio: basta con la línea y el tamaño del título */
      .section.nested,
      hc-widget-grid.nested {
        margin-left: 0;
      }
    }
  `,
})
export class DashboardView {
  private readonly api = inject(Api);
  private readonly language = inject(LanguageService);
  private readonly sections = inject(HobbySections);
  private readonly saved = inject(SavedCopies);
  readonly dashboard = input.required<DashboardModel>();
  /** Desde dónde se mira: el hobby en el que se está y, si se divide, su juego. */
  readonly within = input<{ hobby: string; part?: string } | null>(null);
  /** El panel de otra persona, con mis datos en vez de los suyos (ADR-264). */
  readonly withMyData = input(false);
  /** Lo pulsado en las categorías; null = lo que ya se tuviera elegido en el hobby. */
  readonly picked = model<string | null>(null);
  /** Si enseña aquí las categorías; el Inicio las lleva en su menú (ADR-288). */
  readonly chips = input(true);
  /** De qué se enseña lo que no dice de qué es (ADR-256). */
  protected readonly place = computed(
    () => {
      const d = this.dashboard();
      const hobby = this.within()?.hobby ?? d.hobby ?? '';
      const part =
        d.part ??
        this.within()?.part ??
        this.picked() ??
        (hobby ? this.sections.current(hobby)?.code : null) ??
        '';
      return { hobby, part };
    },
    { equal: (a, b) => a.hobby === b.hobby && a.part === b.part },
  );
  /** De dónde salen los datos: cambiar otra cosa del panel (su valoración) no los vuelve a pedir. */
  private readonly source = computed(
    () => ({ id: this.dashboard().id, widgets: this.dashboard().widgets }),
    { equal: (a, b) => a.id === b.id && a.widgets === b.widgets },
  );
  protected readonly groups = computed(() => groupBySection(this.dashboard().widgets));
  protected readonly data = signal<Record<string, WidgetDataView>>({});

  private readonly grids = viewChildren(WidgetGrid);
  private readonly room = roomFor(computed(() => this.grids().map((g) => g.element)));
  /** El alto que puede llenar cada sección, por su sitio en {@link groups} (ADR-375). */
  protected readonly rooms = computed(() => {
    const room = this.room();
    const grids = this.grids();
    const all = grids.reduce((sum, g) => sum + g.natural(), 0);
    let next = 0;
    return this.groups().map((g) => {
      const grid = g.widgets.length ? grids[next++] : null;
      if (!grid) return 0;
      // Varias se reparten lo que sobra; si no caben, cada una mide lo suyo
      return grids.length === 1 ? room : all && all <= room ? (room * grid.natural()) / all : 0;
    });
  });

  constructor() {
    effect(() => {
      const d = this.source();
      const { hobby, part } = this.place();
      const mine = this.withMyData() || undefined;
      this.language.current();
      untracked(() => {
        const asked = ++this.asked;
        const show = (id: string, data: WidgetDataView) => {
          if (asked === this.asked) this.data.update((m) => ({ ...m, [id]: data }));
        };
        this.data.set({});
        for (const w of d.widgets.filter((x) => x.widget !== SECTION)) {
          this.saved
            .load(
              getWidgetData,
              {
                id: d.id,
                widgetId: w.id,
                hobby: hobby || undefined,
                part: part || undefined,
                mine,
              },
              (data) => show(w.id, data),
            )
            .catch(() => show(w.id, { widget: w.widget, state: 'UNAVAILABLE' } as WidgetDataView));
        }
      });
    });
  }

  /** Cambiar rápido de categoría no puede dejar los datos de la anterior. */
  private asked = 0;

  /** Lo que enseña un widget: lo suyo o, si no dice nada, desde donde se mira. */
  protected readonly scope = (w: DashboardWidgetView): { hobby?: string; part?: string } => {
    const place = this.place();
    const mine = !w.hobby || w.hobby === place.hobby;
    return {
      hobby: w.hobby ?? (place.hobby || undefined),
      part: w.part ?? (mine ? place.part || undefined : undefined),
    };
  };

  protected title(s: DashboardWidgetView): string {
    return String(s.config['title'] ?? '') || s.partName || s.hobbyName || '';
  }

  /** La categoría es una sección del hobby (un juego de cartas) y no un tipo de contenido. */
  protected hasSections(hobby: string): boolean {
    return this.sections.of(hobby).length > 0;
  }
}
