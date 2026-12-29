import {
  Component,
  ElementRef,
  computed,
  effect,
  input,
  signal,
  viewChild,
  viewChildren,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { DashboardWidgetView } from '../../api/models/dashboard-widget-view';
import { WidgetDataView } from '../../api/models/widget-data-view';
import { widthOf } from '../../shared/width';
import { GAP, columnsFor, fit, pack, spanOf } from './layout';
import { widgetIcon } from './sections';
import { WidgetBody } from './widget-body';

interface Placed {
  span: number;
  left: string | null;
  width: string | null;
  top: number | null;
  height: number | null;
  /** Tiene más de lo que se enseña. */
  over: boolean;
}

const LOOSE: Placed = { span: 1, left: null, width: null, top: null, height: null, over: false };

/**
 * Los bloques de un dashboard, cada uno del tamaño de lo que enseña (ADR-370): se mide su contenido y se
 * colocan con {@link pack}. En una columna van uno debajo de otro.
 */
@Component({
  selector: 'hc-widget-grid',
  imports: [MatButtonModule, MatIconModule, TranslocoDirective, WidgetBody],
  template: `
    <div #box class="box" [class.flow]="columns() === 1" [style.height.px]="end()">
      <ng-container *transloco="let t">
        @for (w of widgets(); track w.id) {
          @let c = placed()[w.id] ?? loose;
          <section
            class="widget hc-rise"
            [class.over]="c.over"
            [class.open]="open().has(w.id)"
            [style.left]="c.left"
            [style.width]="c.width"
            [style.top.px]="c.top"
            [style.height.px]="c.height"
          >
            <!-- Un widget de estado se llama como el suyo: «Jugando», «Viendo»… (ADR-172) -->
            <h2>
              <mat-icon aria-hidden="true">{{ icon(w.widget) }}</mat-icon><span>{{
                data()[w.id]?.statusLabel || w.name
              }}</span>
            </h2>
            <div class="clip">
              <div #fit class="fit" [attr.data-id]="w.id" [attr.data-span]="c.span">
                <hc-widget-body
                  [data]="data()[w.id] ?? null"
                  [hobby]="scope()(w).hobby"
                  [part]="scope()(w).part"
                />
              </div>
            </div>
            @if (c.over) {
              <button
                mat-button
                type="button"
                class="all"
                [attr.aria-expanded]="open().has(w.id)"
                (click)="toggle(w.id)"
              >
                {{ t(open().has(w.id) ? 'dashboard.less' : 'dashboard.more') }}
                <mat-icon iconPositionEnd>{{
                  open().has(w.id) ? 'expand_less' : 'expand_more'
                }}</mat-icon>
              </button>
            }
          </section>
        }
      </ng-container>
    </div>
  `,
  styles: `
    :host {
      display: block;
      min-width: 0;
    }
    .box {
      position: relative;
      &.flow {
        display: grid;
        grid-template-columns: minmax(0, 1fr);
        gap: 16px;
      }
      &:not(.flow) > .widget {
        position: absolute;
      }
    }
    .widget {
      box-sizing: border-box;
      display: flex;
      flex-direction: column;
      min-width: 0;
      padding: 12px 16px;
      border-radius: var(--hc-radius);
      --tint: var(--hc-accent, var(--mat-sys-primary));
      /* light-dark: el claro u oscuro que eligió la persona, no el del sistema (ADR-240). Encima, un
         velo del color del hobby o del tema */
      background:
        linear-gradient(160deg, color-mix(in srgb, var(--tint) 10%, transparent), transparent 55%),
        light-dark(
          var(--hc-surface, var(--mat-sys-surface-container-low)),
          var(--hc-surface-dark, var(--mat-sys-surface-container-low))
        );
      border: 1px solid color-mix(in srgb, var(--tint) 22%, var(--mat-sys-outline-variant));
      h2 {
        flex: none;
        font: var(--mat-sys-title-small);
        margin: 0 0 8px;
        display: flex;
        align-items: center;
        gap: 8px;
        span {
          min-width: 0;
          overflow: hidden;
          text-overflow: ellipsis;
          white-space: nowrap;
        }
        mat-icon {
          flex: none;
          width: 20px;
          height: 20px;
          font-size: 20px;
          color: color-mix(in srgb, var(--tint) 70%, var(--mat-sys-on-surface));
        }
      }
    }
    /* Lo que sobre al acabar a la par con el de al lado se reparte arriba y abajo */
    .clip {
      flex: 1;
      min-height: 0;
      display: grid;
      align-items: center;
      overflow: hidden;
    }
    .fit {
      min-width: 0;
    }
    .over {
      padding-bottom: 4px;
      .clip {
        align-items: start;
        mask-image: linear-gradient(#000 calc(100% - 56px), transparent);
      }
    }
    .open .clip {
      overflow-y: auto;
      mask-image: none;
    }
    .all {
      flex: none;
      align-self: center;
    }
    /* Cabecera rellena con el color de acento */
    :host-context(.filled) .widget {
      padding-top: 0;
      h2 {
        margin: 0 -16px 8px;
        padding: 8px 16px;
        background: var(--hc-accent, var(--mat-sys-primary));
        color: #fff;
        border-radius: var(--hc-radius) var(--hc-radius) 0 0;
        mat-icon {
          color: inherit;
        }
      }
    }
  `,
})
export class WidgetGrid {
  readonly widgets = input.required<DashboardWidgetView[]>();
  readonly data = input.required<Record<string, WidgetDataView>>();
  /** De qué enseña cada uno. */
  readonly scope = input.required<(w: DashboardWidgetView) => { hobby?: string; part?: string }>();

  protected readonly icon = widgetIcon;
  protected readonly loose = LOOSE;
  protected readonly open = signal<ReadonlySet<string>>(new Set());

  private readonly box = viewChild<ElementRef<HTMLElement>>('box');
  private readonly fits = viewChildren<ElementRef<HTMLElement>>('fit');
  private readonly width = widthOf(this.box);
  protected readonly columns = computed(() => columnsFor(this.width()));
  /** Lo que mide entero cada uno, por ancho («id|columnas»), con el panel de {@code at} píxeles. */
  private readonly seen = signal<{ at: number; heights: Record<string, number> }>({
    at: 0,
    heights: {},
  });

  private readonly layout = computed(() => {
    const columns = this.columns();
    const { at, heights } = this.seen();
    const known = at === this.width() ? heights : {};
    const widgets = this.widgets();
    const natural = (id: string, span: number) => known[id + '|' + span];
    const shown = (id: string, span: number) => {
      const height = natural(id, span);
      return height === undefined ? undefined : fit(height, this.open().has(id));
    };
    const placed: Record<string, Placed> = {};
    if (columns === 1) {
      for (const w of widgets) {
        const s = shown(w.id, 1);
        placed[w.id] = { ...LOOSE, height: s?.over ? s.height : null, over: !!s?.over };
      }
      return { placed, end: null };
    }
    const cells = pack(
      widgets.map((w) => ({
        span: spanOf(w.widget, this.data()[w.id] ?? null),
        height: (span) => shown(w.id, span)?.height,
      })),
      columns,
    );
    cells.forEach((c, i) => {
      const id = widgets[i].id;
      const column = `(100% + ${GAP}px) / ${columns}`;
      placed[id] = {
        span: c.span,
        left: `calc(${column} * ${c.column})`,
        width: `calc(${column} * ${c.span} - ${GAP}px)`,
        top: c.top,
        height: c.height,
        over: !!shown(id, c.span)?.over,
      };
    });
    return { placed, end: Math.max(0, ...cells.map((c) => c.top + c.height)) };
  });
  protected readonly placed = computed(() => this.layout().placed);
  protected readonly end = computed(() => this.layout().end);

  constructor() {
    effect((onCleanup) => {
      const fits = this.fits();
      if (typeof ResizeObserver === 'undefined') return;
      const watch = new ResizeObserver(() => this.measure());
      fits.forEach((f) => watch.observe(f.nativeElement));
      onCleanup(() => watch.disconnect());
    });
  }

  private measure(): void {
    const at = this.box()?.nativeElement.clientWidth ?? 0;
    if (!at) return;
    const before = this.seen();
    const heights = before.at === at ? { ...before.heights } : {};
    let changed = before.at !== at;
    for (const { nativeElement: el } of this.fits()) {
      const clip = el.parentElement!;
      const card = clip.parentElement!;
      const button = card.querySelector<HTMLElement>(':scope > .all');
      // La cabecera y los márgenes, sin contar el botón: si no, al salir el botón cambiaría lo que mide
      const around = card.offsetHeight - clip.offsetHeight - (button?.offsetHeight ?? 0);
      const key = el.dataset['id'] + '|' + el.dataset['span'];
      const height = Math.ceil(around + el.offsetHeight);
      if (heights[key] !== height) {
        heights[key] = height;
        changed = true;
      }
    }
    if (changed) this.seen.set({ at, heights });
  }

  protected toggle(id: string): void {
    this.open.update((ids) => {
      const next = new Set(ids);
      if (!next.delete(id)) next.add(id);
      return next;
    });
  }
}
