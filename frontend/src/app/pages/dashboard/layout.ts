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

/** Alto con el que se enseña algo que mide {@code natural}, y si se recoge. */
export function fit(natural: number, open: boolean): { height: number; over: boolean } {
  const over = natural > CAP + SPARE;
  if (!over) return { height: natural, over };
  return { height: open ? Math.min(natural, OPEN_CAP) : CAP, over };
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

export interface Box {
  /** Columnas que aprovecha. */
  span: number;
  /** Lo que mide con ese ancho; undefined mientras no se ha visto. */
  height: (span: number) => number | undefined;
  /** De eso, lo que se quedaría sin enseñar. */
  hidden?: (span: number) => number;
  /** Portadas que le faltan a su última fila. */
  short?: (span: number) => number;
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
  cost: number;
  height: number;
  /** Montones, de izquierda a derecha: los bloques de cada uno y su ancho. */
  stacks: { boxes: number[]; span: number }[];
}

/**
 * Coloca los bloques en filas que ocupan siempre todo el ancho y acaban a la vez (ADR-373). Una fila son
 * uno o varios montones de bloques; de todas las maneras de repartirlos se queda la que menos sitio
 * desaprovecha, respetando el orden elegido.
 */
export function pack(boxes: Box[], columns: number): Cell[] {
  const best: { cost: number; row: Row | null; size: number }[] = [];
  best[boxes.length] = { cost: 0, row: null, size: 0 };
  for (let from = boxes.length - 1; from >= 0; from--) {
    best[from] = { cost: Infinity, row: null, size: 0 };
    for (let size = 1; size <= Math.min(ROW, boxes.length - from); size++) {
      const row = rowOf(boxes, from, size, columns);
      const cost = row.cost + best[from + size].cost;
      if (cost < best[from].cost) best[from] = { cost, row, size };
    }
  }
  const cells: Cell[] = [];
  let top = 0;
  for (let from = 0; from < boxes.length; from += best[from].size) {
    const { height, stacks } = best[from].row!;
    let column = 0;
    for (const { boxes: stack, span } of stacks) {
      const natural = stack.map((i) => boxes[i].height(span) ?? GUESS);
      const spare = height - total(natural);
      let y = top;
      stack.forEach((i, k) => {
        // Al píxel: entre todos suman justo lo que falta
        const more =
          Math.floor((spare * (k + 1)) / stack.length) - Math.floor((spare * k) / stack.length);
        cells[i] = { column, span, top: y, height: natural[k] + more };
        y += cells[i].height + GAP;
      });
      column += span;
    }
    top += height + GAP;
  }
  return cells;
}

const total = (heights: number[]) =>
  heights.reduce((sum, h) => sum + h, 0) + GAP * (heights.length - 1);

/** La mejor fila con esos bloques. */
function rowOf(boxes: Box[], from: number, size: number, columns: number): Row {
  let best: Row | null = null;
  for (const groups of splits(size, columns)) {
    for (const spans of shares(columns, groups.length)) {
      const stacks = groups.map((g, k) => ({ boxes: g.map((i) => from + i), span: spans[k] }));
      const row = weigh(boxes, stacks, columns);
      if (!best || row.cost < best.cost) best = row;
    }
  }
  return best!;
}

/** Lo que cuesta una fila: lo que ocupa y, encima, lo que queda feo. */
function weigh(boxes: Box[], stacks: Row['stacks'], columns: number): Row {
  const heights = stacks.map((s) => total(s.boxes.map((i) => boxes[i].height(s.span) ?? GUESS)));
  const height = Math.max(...heights);
  let cost = height + GAP;
  let last = -1;
  stacks.forEach((s, k) => {
    // Un hueco grande molesta más que varios pequeños
    const spare = (height - heights[k]) / s.boxes.length;
    for (const i of s.boxes) {
      const box = boxes[i];
      const part = s.span / columns;
      const hidden = box.hidden?.(s.span) ?? 0;
      cost += (part * spare * spare) / 150;
      cost += (0.6 * Math.max(0, s.span - box.span) * (box.height(s.span) ?? GUESS)) / columns;
      cost += 15 * Math.max(0, box.span - s.span);
      cost += hidden && 60 + part * hidden;
      cost += 20 * (box.short?.(s.span) ?? 0);
      if (i < last) cost += 12;
      last = i;
    }
  });
  return { cost, height, stacks };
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
