import {
  Component,
  ElementRef,
  afterRenderEffect,
  computed,
  DestroyRef,
  effect,
  inject,
  input,
  signal,
  untracked,
  viewChild,
  viewChildren,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { DashboardWidgetView } from '../../api/models/dashboard-widget-view';
import { WidgetDataView } from '../../api/models/widget-data-view';
import { widthOf } from '../../shared/width';
import { GAP, columnsFor, fit, pack, spanOf, tile, tilesOf } from './layout';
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
  /** Portadas o insignias por fila, y lo alta que va cada portada. */
  cols: number | null;
  cover: number | null;
}

const LOOSE: Placed = {
  span: 1,
  left: null,
  width: null,
  top: null,
  height: null,
  over: false,
  cols: null,
  cover: null,
};

/**
 * Los bloques de un dashboard, cada uno del tamaño de lo que enseña (ADR-370): se mide su contenido con
 * cada ancho posible y se colocan con {@link pack}, en filas llenas (ADR-373). En una columna van uno
 * debajo de otro.
 */
@Component({
  selector: 'hc-widget-grid',
  imports: [MatButtonModule, MatIconModule, TranslocoDirective, WidgetBody],
  template: `
    <div
      #box
      class="box"
      [class.flow]="columns() === 1"
      [class.moving]="moving()"
      [style.height.px]="end()"
    >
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
              <div
                #fit
                class="fit"
                [attr.data-id]="w.id"
                [style.--hc-cols]="c.cols"
                [style.--hc-cover.px]="c.cover"
              >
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
      /* Al desplegar uno, los demás se apartan: que se vea a dónde van */
      &.moving > .widget {
        transition:
          top 0.25s ease,
          left 0.25s ease,
          width 0.25s ease,
          height 0.25s ease;
      }
      @media (prefers-reduced-motion: reduce) {
        &.moving > .widget {
          transition: none;
        }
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
    .clip {
      flex: 1;
      min-height: 0;
      overflow: hidden;
    }
    /* El contenido llena su bloque: al acabar a la par con el de al lado, crece él */
    .fit {
      display: grid;
      grid-template-columns: minmax(0, 1fr);
      min-width: 0;
      min-height: 100%;
    }
    .measuring .fit {
      min-height: 0;
    }
    .over {
      padding-bottom: 4px;
      .clip {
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
  private readonly seen = signal<{ at: number; around: number; heights: Record<string, number> }>({
    at: 0,
    around: 0,
    heights: {},
  });

  /** Se está desplegando o recogiendo uno. */
  protected readonly moving = signal(false);
  private moved: ReturnType<typeof setTimeout> | undefined;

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
    const inner = (span: number) => ((at + GAP) / columns) * span - GAP - this.seen().around;
    const tiles = (id: string, span: number) => {
      const t = at ? tilesOf(this.data()[id] ?? null) : null;
      const { cols, cover } = t ? tile(t.count, t.min, inner(span)) : LOOSE;
      return { cols, cover };
    };
    const placed: Record<string, Placed> = {};
    if (columns === 1) {
      for (const w of widgets) {
        const s = shown(w.id, 1);
        placed[w.id] = {
          ...LOOSE,
          ...tiles(w.id, 1),
          height: s?.over ? s.height : null,
          over: !!s?.over,
        };
      }
      return { placed, end: null };
    }
    const cells = pack(
      widgets.map((w) => ({
        span: spanOf(w.widget, this.data()[w.id] ?? null),
        height: (span) => shown(w.id, span)?.height,
        hidden: (span) =>
          Math.max(0, (natural(w.id, span) ?? 0) - (shown(w.id, span)?.height ?? 0)),
        short: (span) => {
          const { cols } = tiles(w.id, span);
          const count = this.data()[w.id]?.items?.length ?? 0;
          return cols && count ? (cols - (count % cols)) % cols : 0;
        },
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
        over: !!shown(id, c.span)?.over && (this.open().has(id) || natural(id, c.span) > c.height),
        ...tiles(id, c.span),
      };
    });
    return { placed, end: Math.max(0, ...cells.map((c) => c.top + c.height)) };
  });
  protected readonly placed = computed(() => this.layout().placed);
  protected readonly end = computed(() => this.layout().end);

  constructor() {
    // Lo que crece se nota solo; lo que encoge, no: su bloque lo mantiene estirado
    afterRenderEffect({
      read: () => {
        this.data();
        this.widgets();
        this.width();
        this.measure();
      },
    });
    effect((onCleanup) => {
      const fits = this.fits();
      if (typeof ResizeObserver === 'undefined') return;
      const watch = new ResizeObserver(() => this.measure());
      fits.forEach((f) => watch.observe(f.nativeElement));
      onCleanup(() => watch.disconnect());
    });
    inject(DestroyRef).onDestroy(() => clearTimeout(this.moved));
  }

  /** Lo que mide cada bloque con cada ancho posible, todo de una vez y sin que se vea. */
  private measure(): void {
    const box = this.box()?.nativeElement;
    const fits = this.fits().map((f) => f.nativeElement);
    const at = box?.clientWidth ?? 0;
    if (!box || !at || !fits.length) return;
    const columns = columnsFor(at);
    const parts = fits.map((el) => {
      const card = el.parentElement!.parentElement!;
      const button = card.querySelector<HTMLElement>(':scope > .all');
      return {
        el,
        id: el.dataset['id']!,
        tiles: tilesOf(untracked(this.data)[el.dataset['id']!] ?? null),
        style: el.getAttribute('style') ?? '',
        // La cabecera y los márgenes, sin contar el botón: si no, al salir el botón cambiaría lo que mide
        above: card.offsetHeight - el.parentElement!.offsetHeight - (button?.offsetHeight ?? 0),
      };
    });
    const around = fits[0].closest<HTMLElement>('.widget')!.offsetWidth - fits[0].offsetWidth;
    const heights: Record<string, number> = {};
    box.classList.add('measuring');
    for (let span = 1; span <= columns; span++) {
      const width = ((at + GAP) / columns) * span - GAP - around;
      for (const { el, tiles } of parts) {
        el.style.width = width + 'px';
        if (!tiles) continue;
        const { cols, cover } = tile(tiles.count, tiles.min, width);
        el.style.setProperty('--hc-cols', '' + cols);
        el.style.setProperty('--hc-cover', cover + 'px');
      }
      for (const { el, id, above } of parts) heights[id + '|' + span] = above + el.offsetHeight;
    }
    for (const { el, style } of parts) el.setAttribute('style', style);
    box.classList.remove('measuring');
    const before = untracked(this.seen);
    const same =
      before.at === at &&
      before.around === around &&
      Object.keys(heights).length === Object.keys(before.heights).length &&
      Object.entries(heights).every(([key, height]) => before.heights[key] === height);
    if (!same) this.seen.set({ at, around, heights });
  }

  protected toggle(id: string): void {
    this.moving.set(true);
    clearTimeout(this.moved);
    this.moved = setTimeout(() => this.moving.set(false), 300);
    this.open.update((ids) => {
      const next = new Set(ids);
      if (!next.delete(id)) next.add(id);
      return next;
    });
  }
}
