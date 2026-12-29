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
    default: {
      const items = data?.items?.length ?? 4;
      return items < 4 ? 1 : items < 9 ? 2 : 3;
    }
  }
}

/** Alto con el que se enseña algo que mide {@code natural}, y si se recoge. */
export function fit(natural: number, open: boolean): { height: number; over: boolean } {
  const over = natural > CAP + SPARE;
  if (!over) return { height: natural, over };
  return { height: open ? Math.min(natural, OPEN_CAP) : CAP, over };
}

export interface Box {
  span: number;
  /** Lo que mide con ese ancho; undefined mientras no se ha visto. */
  height: (span: number) => number | undefined;
}

export interface Cell {
  column: number;
  span: number;
  top: number;
  height: number;
}

/** Dos bloques que acaban casi a la vez acaban a la vez. */
const SNAP = 40;
/** Lo que puede crecer uno de los de abajo para acabar con los demás. */
const LAST = 140;
/** Entre cuántos se busca el que mejor encaja: el orden elegido manda. */
const AHEAD = 3;
const GUESS = 180;

const bottom = (c: Cell) => c.top + c.height;
const covers = (c: Cell, column: number) => c.column <= column && column < c.column + c.span;
const share = (a: Cell, b: Cell) => a.column < b.column + b.span && b.column < a.column + a.span;

/** Coloca los bloques en orden, en el hueco más alto, y los estira hasta que no quedan huecos. */
export function pack(boxes: Box[], columns: number): Cell[] {
  const cells = place(boxes, columns);
  if (boxes.every((b) => b.height(Math.min(b.span, columns)) !== undefined)) {
    cells.forEach((c, i) => widen(c, boxes[i], cells, columns));
  }
  const end = Math.max(0, ...cells.map(bottom));
  for (const c of cells) {
    const below = under(c, cells);
    if (below < Infinity) c.height = below - GAP - c.top;
    else if (end - bottom(c) <= LAST) c.height = end - c.top;
  }
  return cells;
}

function place(boxes: Box[], columns: number): Cell[] {
  const floor = new Array<number>(columns).fill(0);
  const cells = new Array<Cell>(boxes.length);
  const left = boxes.map((_, i) => i);
  while (left.length) {
    let best: { at: number; cost: number; cell: Cell } | null = null;
    for (let at = 0; at < Math.min(AHEAD, left.length); at++) {
      const box = boxes[left[at]];
      const span = Math.min(box.span, columns);
      for (let column = 0; column + span <= columns; column++) {
        const below = floor.slice(column, column + span);
        const lowest = Math.max(...below);
        // Casi a la altura de otro: a su misma altura
        const top = Math.max(...floor.filter((f) => f - lowest <= SNAP));
        const hole = below.reduce((sum, f) => sum + Math.max(0, top - f - SNAP), 0);
        const cost = top + 2 * hole + at * 50 + column / 100;
        if (!best || cost < best.cost) {
          const height = box.height(span) ?? GUESS;
          best = { at, cost, cell: { column, span, top, height } };
        }
      }
    }
    const { at, cell } = best!;
    cells[left[at]] = cell;
    left.splice(at, 1);
    floor.fill(bottom(cell) + GAP, cell.column, cell.column + cell.span);
  }
  return cells;
}

/** Dónde empieza lo primero que hay debajo; Infinity si no hay nada. */
function under(c: Cell, cells: Cell[]): number {
  return Math.min(
    ...cells.filter((o) => o !== c && o.top > c.top && share(o, c)).map((o) => o.top),
    Infinity,
  );
}

/** Con sitio libre a su derecha, un bloque lo ocupa en vez de dejarlo vacío. */
function widen(c: Cell, box: Box, cells: Cell[], columns: number): void {
  while (c.column + c.span < columns) {
    const next = c.column + c.span;
    const busy = cells.some(
      (o) => covers(o, next) && o.top < bottom(c) + GAP && bottom(o) + GAP > c.top,
    );
    if (busy) return;
    const wide = { ...c, span: c.span + 1 };
    wide.height = box.height(wide.span) ?? c.height;
    if (
      bottom(wide) + GAP >
      under(
        wide,
        cells.filter((o) => o !== c),
      )
    )
      return;
    Object.assign(c, wide);
  }
}
