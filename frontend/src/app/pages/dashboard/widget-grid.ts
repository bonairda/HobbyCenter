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
import {
  CAP,
  Cell,
  GAP,
  columnsFor,
  endOfCells,
  fit,
  growOf,
  pack,
  spanOf,
  tile,
  tileIn,
  tilesOf,
  widens,
} from './layout';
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
  /** Una sola portada, encima de su título. */
  tall: boolean;
  /** Cuánto pueden crecer las cifras. */
  grow: number | null;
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
  tall: false,
  grow: null,
};

/** Lo que mide entero cada bloque, por ancho («id|columnas»), viéndose todo a {@code zoom}. */
interface Seen {
  zoom: number;
  /** Ancho del panel, en los píxeles de dentro. */
  at: number;
  /** De ese ancho, lo que se va en los lados de cada bloque; y de su alto, en la cabecera. */
  around: number;
  above: number;
  heights: Record<string, number>;
}

const UNSEEN: Seen = { zoom: 1, at: 0, around: 0, above: 0, heights: {} };
/** Si sobra pantalla, todo más grande; hasta aquí. */
const ZOOMS = [1.1, 1.2, 1.3];
/** Tope de un bloque cuando se busca que todo quepa justo. */
const LEAST_CAP = 320;

const NONE: ReadonlySet<string> = new Set();

/** Ancho de lo que enseña un bloque de esas columnas. */
const inner = (seen: Seen, columns: number, span: number) =>
  ((seen.at + GAP) / columns) * span - GAP - seen.around;

const same = (a: Seen, b: Seen) =>
  a.zoom === b.zoom &&
  a.at === b.at &&
  a.around === b.around &&
  a.above === b.above &&
  Object.keys(a.heights).length === Object.keys(b.heights).length &&
  Object.entries(b.heights).every(([key, height]) => a.heights[key] === height);

/**
 * Los bloques de un dashboard, cada uno del tamaño de lo que enseña (ADR-370): se mide su contenido con
 * cada ancho posible y se colocan con {@link pack}, en filas llenas (ADR-373). Si caben en {@code room},
 * llenan justo ese alto: primero se ve todo más grande y luego crece quien más lo aprovecha (ADR-375). En
 * una columna van uno debajo de otro.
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
      [style.zoom]="zoom()"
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
                [class.tall]="c.tall"
                [attr.data-id]="w.id"
                [style.--hc-cols]="c.cols"
                [style.--hc-cover.px]="c.cover"
                [style.--hc-grow]="c.grow"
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
  /** Alto que hay para llenar; 0, ninguno. */
  readonly room = input(0);
  readonly element = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;

  protected readonly icon = widgetIcon;
  protected readonly loose = LOOSE;
  protected readonly open = signal<ReadonlySet<string>>(new Set());

  private readonly box = viewChild<ElementRef<HTMLElement>>('box');
  private readonly fits = viewChildren<ElementRef<HTMLElement>>('fit');
  private readonly width = widthOf(signal(new ElementRef(this.element)));
  /** Sin aumentar, y como se ve. */
  private readonly plain = signal(UNSEEN);
  private readonly seen = signal(UNSEEN);
  private readonly current = computed(() =>
    this.plain().at === this.width() ? this.seen() : { ...UNSEEN, at: this.width() },
  );
  protected readonly columns = computed(() => columnsFor(this.current().at));
  protected readonly zoom = computed(() =>
    this.current().zoom === 1 ? null : this.current().zoom,
  );
  /** Lo que mediría sin llenar nada. */
  readonly natural = computed(() => endOfCells(this.arrange(this.plain(), CAP)));

  /** Se está desplegando o recogiendo uno. */
  protected readonly moving = signal(false);
  private moved: ReturnType<typeof setTimeout> | undefined;

  /** Los bloques colocados según lo medido, cada uno hasta {@code cap} de alto. */
  private arrange(seen: Seen, cap: number, room = 0, open: ReadonlySet<string> = NONE): Cell[] {
    const columns = columnsFor(seen.at);
    const boxes = this.widgets().map((w) => {
      const data = this.data()[w.id] ?? null;
      const tiles = seen.at ? tilesOf(data) : null;
      const grow = growOf(w.widget, data);
      const spans = Array.from({ length: columns }, (_, i) => {
        const natural = seen.heights[w.id + '|' + (i + 1)] as number | undefined;
        if (natural === undefined) return { height: undefined, hidden: 0, short: 0, grow };
        const { height } = fit(natural, open.has(w.id), cap);
        const wide = inner(seen, columns, i + 1);
        const cols = tiles ? tile(tiles.count, tiles.min, wide).cols : 1;
        const count = data?.items?.length ?? 0;
        return {
          height,
          hidden: Math.max(0, natural - height),
          short: (cols - (count % cols)) % cols,
          grow: count && !widens(count, tiles!.min, wide, height - seen.above) ? 1 : grow,
        };
      });
      return {
        span: spanOf(w.widget, data),
        grow: (span: number) => spans[span - 1].grow,
        height: (span: number) => spans[span - 1].height,
        hidden: (span: number) => spans[span - 1].hidden,
        short: (span: number) => spans[span - 1].short,
        waste: (span: number, height: number) =>
          tiles && tiles.count > 1
            ? tileIn(tiles.count, tiles.min, inner(seen, columns, span), height - seen.above).spare
            : 0,
      };
    });
    return pack(boxes, columns, boxes.some((b) => b.grow(1)) ? room : 0);
  }

  /** El tope de alto de cada bloque: el mayor con el que cabe todo; si no cabe, el de siempre. */
  private readonly cap = computed(() => {
    const seen = this.current();
    const room = Math.floor(this.room() / seen.zoom);
    if (!room || !seen.at || this.columns() === 1) return { cap: CAP, room: 0 };
    const fits = (cap: number) => endOfCells(this.arrange(seen, cap)) <= room;
    if (fits(room)) return { cap: room, room };
    let least = fits(CAP) ? CAP : fits(LEAST_CAP) ? LEAST_CAP : 0;
    if (!least) return { cap: CAP, room: 0 };
    for (let most = room; most - least > 24;) {
      const cap = Math.round((least + most) / 2);
      if (fits(cap)) least = cap;
      else most = cap;
    }
    return { cap: least, room };
  });

  private readonly layout = computed(() => {
    const seen = this.current();
    const columns = this.columns();
    const { cap, room } = this.cap();
    const open = this.open();
    const widgets = this.widgets();
    const placed: Record<string, Placed> = {};
    const whole = (id: string, span: number) => seen.heights[id + '|' + span] as number | undefined;
    if (columns === 1) {
      for (const w of widgets) {
        const natural = whole(w.id, 1);
        const s = natural === undefined ? null : fit(natural, open.has(w.id));
        const tiles = natural === undefined ? null : tilesOf(this.data()[w.id] ?? null);
        placed[w.id] = {
          ...LOOSE,
          ...(tiles ? tile(tiles.count, tiles.min, inner(seen, 1, 1)) : {}),
          height: s?.over ? s.height : null,
          over: !!s?.over,
        };
      }
      return { placed, end: null };
    }
    const cells = this.arrange(seen, cap, room, open);
    cells.forEach((c, i) => {
      const id = widgets[i].id;
      const column = `(100% + ${GAP}px) / ${columns}`;
      const natural = whole(id, c.span);
      const over =
        natural !== undefined &&
        fit(natural, false, cap).over &&
        (open.has(id) || natural > c.height);
      const tiles = natural === undefined ? null : tilesOf(this.data()[id] ?? null);
      const high = c.height - seen.above;
      placed[id] = {
        span: c.span,
        left: `calc(${column} * ${c.column})`,
        width: `calc(${column} * ${c.span} - ${GAP}px)`,
        top: c.top,
        height: c.height,
        over,
        ...(!tiles
          ? { cols: null, cover: null, tall: false }
          : over
            ? { ...tile(tiles.count, tiles.min, inner(seen, columns, c.span)), tall: false }
            : tileIn(tiles.count, tiles.min, inner(seen, columns, c.span), high)),
        grow:
          natural === undefined || over
            ? null
            : +Math.min(1.8, Math.max(1, high / (natural - seen.above))).toFixed(2),
      };
    });
    return { placed, end: endOfCells(cells) };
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
        this.room();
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

  /** Mide los bloques y, si sobra sitio, busca con cuánto aumento siguen cabiendo enteros. */
  private measure(): void {
    const box = this.box()?.nativeElement;
    const width = this.element.clientWidth;
    if (!box || !width || !this.fits().length) return;
    const zoom = box.style.zoom;
    box.classList.add('measuring');
    const plain = this.look(box, width, 1);
    let best = plain;
    const room = untracked(this.room);
    if (room && columnsFor(width) > 1 && this.wholeIn(plain, room)) {
      for (const more of ZOOMS) {
        const seen = this.look(box, width, more);
        if (columnsFor(seen.at) === 1 || !this.wholeIn(seen, room)) break;
        best = seen;
      }
    }
    box.style.zoom = zoom;
    box.classList.remove('measuring');
    if (!same(untracked(this.plain), plain)) this.plain.set(plain);
    if (!same(untracked(this.seen), best)) this.seen.set(best);
  }

  private wholeIn(seen: Seen, room: number): boolean {
    return untracked(() => endOfCells(this.arrange(seen, Infinity)) * seen.zoom <= room);
  }

  /** Lo que mide cada bloque con cada ancho posible, todo de una vez y sin que se vea. */
  private look(box: HTMLElement, width: number, zoom: number): Seen {
    box.style.zoom = '' + zoom;
    const at = Math.floor(width / zoom);
    const columns = columnsFor(at);
    const parts = this.fits().map(({ nativeElement: el }) => {
      const card = el.parentElement!.parentElement!;
      const button = card.querySelector<HTMLElement>(':scope > .all');
      return {
        el,
        id: el.dataset['id']!,
        tiles: tilesOf(untracked(this.data)[el.dataset['id']!] ?? null),
        style: el.getAttribute('style') ?? '',
        tall: el.classList.contains('tall'),
        // La cabecera y los márgenes, sin contar el botón: si no, al salir el botón cambiaría lo que mide
        above: card.offsetHeight - el.parentElement!.offsetHeight - (button?.offsetHeight ?? 0),
      };
    });
    const around =
      parts[0].el.closest<HTMLElement>('.widget')!.offsetWidth - parts[0].el.offsetWidth;
    const seen: Seen = { zoom, at, around, above: parts[0].above, heights: {} };
    for (const { el } of parts) {
      el.classList.remove('tall');
      el.style.setProperty('--hc-grow', '1');
    }
    for (let span = 1; span <= columns; span++) {
      const wide = inner(seen, columns, span);
      for (const { el, tiles } of parts) {
        el.style.width = wide + 'px';
        if (!tiles) continue;
        const { cols, cover } = tile(tiles.count, tiles.min, wide);
        el.style.setProperty('--hc-cols', '' + cols);
        el.style.setProperty('--hc-cover', cover + 'px');
      }
      for (const { el, id, above } of parts)
        seen.heights[id + '|' + span] = above + el.offsetHeight;
    }
    for (const { el, style, tall } of parts) {
      el.setAttribute('style', style);
      el.classList.toggle('tall', tall);
    }
    return seen;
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
