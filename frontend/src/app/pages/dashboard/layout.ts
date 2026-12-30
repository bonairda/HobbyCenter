import { WidgetDataView } from '../../api/models/widget-data-view';

/**
 * Cuánto ocupa y dónde va cada bloque de un dashboard, según lo que enseña (ADR-370). Nadie elige
 * tamaños: el ancho sale de los datos, el alto es el del contenido, con un tope, y se colocan sin huecos.
 */

export const GAP = 16;
/** Alto desde el que un bloque se recoge con «Ver más»… */
export const CAP = 440;
/** …salvo que le falte menos de esto para enseñarse entero. */
const SPARE = 80;
/** Desplegado también tiene un tope: lo demás se desplaza dentro. */
export const OPEN_CAP = 1200;

/** Columnas que caben en ese ancho. */
export function columnsFor(width: number): number {
  return width < 720 ? 1 : width < 1100 ? 2 : width < 1560 ? 3 : 4;
}

/** Columnas que pide un bloque por lo que tiene. */
export function spanOf(widget: string, data: WidgetDataView | null): number {
  if (data && data.state !== 'OK') return 1;
  switch (widget) {
    case 'COLLECTION_SUMMARY':
    case 'SPENDING':
    case 'COLLECTION_VALUE':
    case 'TRACKING_STATS':
    case 'MY_ACTIVITY':
    case 'GOALS':
      return 1;
    case 'NOTE':
      return (data?.text?.length ?? 0) > 400 ? 2 : 1;
    case 'NEWS':
      return !data || (data.news?.length ?? 0) > 2 ? 2 : 1;
    case 'MY_HOBBIES':
      return (data?.hobbies?.length ?? 0) > 4 ? 2 : 1;
    case 'MY_COMMUNITIES':
      return (data?.communities?.length ?? 0) > 4 ? 2 : 1;
    case 'ACHIEVEMENTS':
      return (data?.achievements?.length ?? 0) > 4 ? 2 : 1;
    default:
      // Tres portadas por columna: en una fila, con más ancho sobraría sitio
      return Math.min(4, Math.max(1, Math.ceil((data?.items?.length ?? 4) / 3)));
  }
}

/**
 * Cuánto gana un bloque con más alto (ADR-375): una foto o una portada, mucho; una lista, algo; un «Nada
 * por aquí todavía», nada.
 */
export function growOf(widget: string, data: WidgetDataView | null): number {
  if (!data) return 1;
  if (data.state !== 'OK') return 0;
  switch (widget) {
    case 'COLLECTION_SUMMARY':
      return 1;
    case 'SPENDING':
      return data.money?.points.some((p) => p.spentCents) ? 2 : 0.5;
    case 'COLLECTION_VALUE':
      return (data.money?.points.filter((p) => p.valueCents != null).length ?? 0) > 1 ? 2 : 0.5;
    case 'TRACKING_STATS':
      return data.statuses?.some((s) => s.count) ? 1 : 0;
    case 'MY_ACTIVITY':
      return data.activities?.length ? 1 : 0;
    case 'GOALS':
      return data.goals?.length ? 1 : 0;
    case 'NOTE':
      return 0.5;
    case 'NEWS':
      return data.news?.length ? 4 : 0;
    case 'MY_HOBBIES':
      return data.hobbies?.length ? 0.5 : 0;
    case 'MY_COMMUNITIES':
      return data.communities?.length ? 1 : 0;
    case 'ACHIEVEMENTS':
      return data.achievements?.length ? 1 : 0;
    default:
      return data.items?.length ? 4 : 0;
  }
}

/** Alto con el que se enseña algo que mide {@code natural}, y si se recoge. */
export function fit(natural: number, open: boolean, cap = CAP): { height: number; over: boolean } {
  const over = natural > cap + SPARE;
  if (!over) return { height: natural, over };
  return { height: open ? Math.min(natural, Math.max(cap, OPEN_CAP)) : cap, over };
}

/** Lo que va en rejilla dentro de un bloque: portadas, o insignias. */
export function tilesOf(data: WidgetDataView | null): { count: number; min: number } | null {
  const count = data?.items?.length ?? 0;
  if (count) return { count, min: 104 };
  const badges = data?.achievements?.length ?? 0;
  return badges ? { count: badges, min: 80 } : null;
}

const TILE_GAP = 12;

/**
 * Cuántas por fila en ese ancho y lo alta que va cada portada. No las que quepan, sino las que dejan
 * llenas todas las filas: doce donde caben nueve son dos de seis, no nueve y tres (ADR-373).
 */
export function tile(count: number, min: number, width: number): { cols: number; cover: number } {
  const most = Math.max(1, Math.floor((width + TILE_GAP) / (min + TILE_GAP)));
  const cols = Math.max(1, Math.ceil(count / Math.ceil(count / most)));
  const each = (width - TILE_GAP * (cols - 1)) / cols;
  return { cols, cover: Math.round(Math.min(200, Math.max(120, each * 1.38))) };
}

/** Título de una portada y, si lo lleva, lo de debajo. */
const CAPTION = 46;

/**
 * Lo mismo cuando el alto ya está dado (ADR-375): el reparto con el que las portadas salen más grandes.
 * {@code tall}: una sola, encima de su título y no a su lado.
 */
export function tileIn(
  count: number,
  min: number,
  width: number,
  height: number,
): { cols: number; cover: number; tall: boolean; size: number; spare: number } {
  const most = Math.max(1, Math.floor((width + TILE_GAP) / (min + TILE_GAP)));
  let best = { ...tile(count, min, width), tall: false, size: 0, spare: 0 };
  for (let cols = 1; cols <= Math.min(most, count); cols++) {
    const rows = Math.ceil(count / cols);
    const wide = (width - TILE_GAP * (cols - 1)) / cols;
    const high = (height - TILE_GAP * (rows - 1)) / rows - CAPTION;
    const cover = Math.floor(Math.min(high, wide * 1.4));
    const spare = Math.max(0, rows * (high - cover));
    // Con la última fila a medias, algo peor; con aire encima y debajo, también
    const size = cover * (count % cols ? 0.97 : 1) * (1 - (0.2 * spare) / height);
    if (cover >= 80 && size > best.size) best = { cols, cover, tall: false, size, spare };
  }
  if (count === 1) best.tall = best.size > 1.15 * Math.min(height, width * 0.7);
  return best;
}

/** Si con más alto las portadas salen más grandes; si ya no dan más de ancho, estirarlas es dejar un hueco. */
export function widens(count: number, min: number, width: number, height: number): boolean {
  const size = (high: number) => tileIn(count, min, width, high).size;
  return size(height + 150) > size(height) * 1.2;
}

export interface Box {
  /** Columnas que aprovecha. */
  span: number;
  /** Cuánto gana con más alto ({@link growOf}); 1 si no se dice. */
  grow?: (span: number) => number;
  /** Lo que mide con ese ancho; undefined mientras no se ha visto. */
  height: (span: number) => number | undefined;
  /** De eso, lo que se quedaría sin enseñar. */
  hidden?: (span: number) => number;
  /** Portadas que le faltan a su última fila. */
  short?: (span: number) => number;
  /** De ese alto, lo que no aprovecharía: unas portadas no crecen más que su columna. */
  waste?: (span: number, height: number) => number;
}

export interface Cell {
  column: number;
  span: number;
  top: number;
  height: number;
}

/** Entre cuántos bloques seguidos se busca cómo formar una fila. */
const ROW = 5;
const GUESS = 180;

interface Row {
  /** Lo que queda feo, sin contar lo que ocupa. */
  cost: number;
  height: number;
  /** Montones, de izquierda a derecha: los bloques de cada uno y su ancho. */
  stacks: { boxes: number[]; span: number }[];
  /** Lo que cuesta estirarla {@code x} píxeles: {@code (a·x² + 2·b·x) / STRETCH}. */
  a: number;
  b: number;
}

const STRETCH = 150;
/** Lo que se gana estirando ese bloque; hasta uno vacío se estira si no hay otro. */
const gain = (box: Box, span: number) => Math.max(0.25, box.grow?.(span) ?? 1);

/**
 * Coloca los bloques en filas que ocupan siempre todo el ancho y acaban a la vez (ADR-373). Una fila son
 * uno o varios montones de bloques; de todas las maneras de repartirlos se queda la que menos sitio
 * desaprovecha, respetando el orden elegido. Si caben en {@code room} píxeles de alto, los llenan justo
 * (ADR-375).
 */
export function pack(boxes: Box[], columns: number, room = 0): Cell[] {
  const short = rowsOf(boxes, columns, 1);
  if (endOf(short) > room) return place(boxes, short);
  // Sobra alto: puede salir mejor en más filas y con los bloques más anchos
  let best = { cost: Infinity, cells: [] as Cell[] };
  for (const rows of [short, ...[0, -1, -3].map((height) => rowsOf(boxes, columns, height))]) {
    if (endOf(rows) > room) continue;
    const { cost, more } = stretch(rows, room - endOf(rows));
    const cells = place(boxes, rows, more);
    const wasted = cells.map(
      ({ span, height }, i) =>
        ((boxes[i].waste?.(span, height) ?? 0) ** 2 * span) / columns / STRETCH,
    );
    const all = wasted.reduce((sum, w) => sum + w, cost);
    if (all < best.cost) best = { cost: all, cells };
  }
  return best.cells;
}

/** Lo que miden de alto esos bloques, colocados. */
export const endOfCells = (cells: Cell[]) => Math.max(0, ...cells.map((c) => c.top + c.height));

const endOf = (rows: Row[]) => total(rows.map((r) => r.height));

/** Las mejores filas, si cada píxel de alto cuesta {@code height}. */
function rowsOf(boxes: Box[], columns: number, height: number): Row[] {
  const best: { cost: number; row: Row | null; size: number }[] = [];
  best[boxes.length] = { cost: 0, row: null, size: 0 };
  for (let from = boxes.length - 1; from >= 0; from--) {
    best[from] = { cost: Infinity, row: null, size: 0 };
    for (let size = 1; size <= Math.min(ROW, boxes.length - from); size++) {
      const row = rowOf(boxes, from, size, columns, height);
      const cost = row.cost + height * (row.height + GAP) + best[from + size].cost;
      if (cost < best[from].cost) best[from] = { cost, row, size };
    }
  }
  const rows: Row[] = [];
  for (let from = 0; from < boxes.length; from += best[from].size) rows.push(best[from].row!);
  return rows;
}

/** Reparte {@code spare} píxeles entre las filas, cada vez a la que menos le cuesta. */
function stretch(rows: Row[], spare: number): { cost: number; more: number[] } {
  const more = rows.map(() => 0);
  const step = spare / 60;
  for (let i = 0; i < 60; i++) {
    let least = 0;
    rows.forEach((r, k) => {
      if (r.a * more[k] + r.b < rows[least].a * more[least] + rows[least].b) least = k;
    });
    more[least] += step;
  }
  const cost = rows.reduce(
    (sum, r, k) => sum + r.cost + (r.a * more[k] ** 2 + 2 * r.b * more[k]) / STRETCH,
    0,
  );
  return { cost, more };
}

function place(boxes: Box[], rows: Row[], more: number[] = []): Cell[] {
  const cells: Cell[] = [];
  let top = 0;
  let extra = 0;
  rows.forEach(({ height, stacks }, r) => {
    // Al píxel: entre todas suman justo lo que falta
    const before = Math.round(extra);
    extra += more[r] ?? 0;
    const high = height + Math.round(extra) - before;
    let column = 0;
    for (const { boxes: stack, span } of stacks) {
      const natural = stack.map((i) => boxes[i].height(span) ?? GUESS);
      const spare = high - total(natural);
      const grow = stack.map((i) => boxes[i].grow?.(span) ?? 1);
      if (!grow.some((g) => g)) grow.fill(1);
      const all = grow.reduce((sum, g) => sum + g, 0);
      let y = top;
      let given = 0;
      stack.forEach((i, k) => {
        const start = Math.round((spare * given) / all);
        given += grow[k];
        const height = natural[k] + Math.round((spare * given) / all) - start;
        cells[i] = { column, span, top: y, height };
        y += height + GAP;
      });
      column += span;
    }
    top += high + GAP;
  });
  return cells;
}

const total = (heights: number[]) =>
  heights.reduce((sum, h) => sum + h, 0) + GAP * (heights.length - 1);

/** La mejor fila con esos bloques. */
function rowOf(boxes: Box[], from: number, size: number, columns: number, height: number): Row {
  let best: Row | null = null;
  let least = Infinity;
  for (const groups of splits(size, columns)) {
    for (const spans of shares(columns, groups.length)) {
      const stacks = groups.map((g, k) => ({ boxes: g.map((i) => from + i), span: spans[k] }));
      const row = weigh(boxes, stacks, columns);
      const cost = row.cost + height * row.height;
      if (!best || cost < least) [best, least] = [row, cost];
    }
  }
  return best!;
}

/** Lo que cuesta una fila, además de lo que ocupa: lo que queda feo. */
function weigh(boxes: Box[], stacks: Row['stacks'], columns: number): Row {
  const heights = stacks.map((s) => total(s.boxes.map((i) => boxes[i].height(s.span) ?? GUESS)));
  const height = Math.max(...heights);
  let cost = 0;
  let a = 0;
  let b = 0;
  let last = -1;
  stacks.forEach((s, k) => {
    const part = s.span / columns;
    // Un hueco grande molesta más que varios pequeños, y menos donde se aprovecha
    const spare = height - heights[k];
    const each = part / s.boxes.reduce((sum, i) => sum + gain(boxes[i], s.span), 0);
    a += each;
    b += each * spare;
    cost += (each * spare * spare) / STRETCH;
    for (const i of s.boxes) {
      const box = boxes[i];
      const hidden = box.hidden?.(s.span) ?? 0;
      cost += (0.6 * Math.max(0, s.span - box.span) * (box.height(s.span) ?? GUESS)) / columns;
      cost += 15 * Math.max(0, box.span - s.span);
      cost += hidden && 60 + part * hidden;
      cost += 20 * (box.short?.(s.span) ?? 0);
      if (i < last) cost += 12;
      last = i;
    }
  });
  return { cost, height, stacks, a, b };
}

const SPLITS = new Map<string, number[][][]>();

/** Las maneras de repartir {@code size} bloques en {@code most} montones como mucho, por orden. */
function splits(size: number, most: number): number[][][] {
  const key = size + '/' + most;
  let all = SPLITS.get(key);
  if (!all) {
    all = [[]];
    for (let i = 0; i < size; i++) {
      all = all.flatMap((groups) => [
        ...groups.map((_, k) => groups.map((g, j) => (j === k ? [...g, i] : g))),
        ...(groups.length < most ? [[...groups, [i]]] : []),
      ]);
    }
    SPLITS.set(key, all);
  }
  return all;
}

/** Las maneras de repartir las columnas entre {@code count} montones. */
function shares(columns: number, count: number): number[][] {
  if (count === 1) return [[columns]];
  const all: number[][] = [];
  for (let first = 1; first <= columns - count + 1; first++) {
    for (const rest of shares(columns - first, count - 1)) all.push([first, ...rest]);
  }
  return all;
}
