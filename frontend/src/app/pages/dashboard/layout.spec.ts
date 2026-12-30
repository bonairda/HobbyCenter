import { WidgetDataView } from '../../api/models/widget-data-view';
import {
  Box,
  CAP,
  Cell,
  GAP,
  OPEN_CAP,
  columnsFor,
  endOfCells,
  fit,
  growOf,
  pack,
  spanOf,
  tile,
  tileIn,
  widens,
} from './layout';

const box = (span: number, height: number): Box => ({ span, height: () => height });
const end = (c: Cell) => c.top + c.height;

describe('dashboards que se ajustan a sus datos (ADR-370)', () => {
  it('el ancho sale de lo que hay', () => {
    const items = (n: number) =>
      ({ state: 'OK', items: new Array(n).fill({}) }) as unknown as WidgetDataView;
    expect([0, 3, 4, 7, 12, 40].map((n) => spanOf('WISHLIST_TOP', items(n)))).toEqual([
      1, 1, 2, 3, 4, 4,
    ]);
    expect(spanOf('NEWS', { state: 'PRIVATE' } as WidgetDataView)).toBe(1);
    expect(spanOf('COLLECTION_SUMMARY', null)).toBe(1);
    expect([400, 800, 1200, 1700].map(columnsFor)).toEqual([1, 2, 3, 4]);
  });

  it('el alto es el del contenido, con un tope que se despliega', () => {
    expect(fit(300, false)).toEqual({ height: 300, over: false });
    expect(fit(CAP + 60, false)).toEqual({ height: CAP + 60, over: false });
    expect(fit(900, false)).toEqual({ height: CAP, over: true });
    expect(fit(900, true)).toEqual({ height: 900, over: true });
    expect(fit(9000, true)).toEqual({ height: OPEN_CAP, over: true });
  });

  it('las portadas llenan sus filas', () => {
    expect(tile(12, 104, 1160).cols).toBe(6);
    expect(tile(12, 104, 1556).cols).toBe(12);
    expect(tile(2, 104, 350).cols).toBe(2);
    expect(tile(7, 104, 700).cols).toBe(4);
  });

  it('el caso del propietario: el ancho ocupa toda la fila, no deja un hueco a su izquierda', () => {
    const last: Box = { span: 4, height: (s) => [0, 440, 440, 500, 250][s] };
    const cells = pack([box(1, 150), box(1, 100), box(1, 200), box(1, 200), last], 4);
    expect(cells.slice(0, 4).map((c) => [c.column, c.top, c.height])).toEqual(
      [0, 1, 2, 3].map((column) => [column, 0, 200]),
    );
    expect(cells[4]).toEqual({ column: 0, span: 4, top: 200 + GAP, height: 250 });
  });

  it('los bajos se apilan al lado de uno alto', () => {
    const [a, tall, b] = pack([box(1, 150), box(1, 400), box(1, 200)], 2);
    expect([a.column, b.column, tall.column]).toEqual([0, 0, 1]);
    expect(end(b)).toBe(end(tall));
  });

  it('prefiere el ancho con el que se ve entero', () => {
    const news: Box = {
      span: 2,
      height: (s) => (s === 1 ? 440 : 400),
      hidden: (s) => (s === 1 ? 900 : 0),
    };
    expect(pack([news, box(1, 380)], 3)[0].span).toBe(2);
  });

  it('si sobra pantalla la llena justo, y lo gana lo que lo aprovecha (ADR-375)', () => {
    const news = { ...box(2, 300), grow: () => 4 };
    const empty = { ...box(1, 120), grow: () => 0 };
    const cells = pack([box(1, 300), news, empty, box(1, 164)], 4, 900);
    expect(endOfCells(cells)).toBe(900);
    expect(cells[1].height).toBeGreaterThan(2 * cells[2].height);
    // Si no cabe, mide lo de siempre
    expect(endOfCells(pack([box(1, 500), box(1, 500)], 1, 900))).toBe(1000 + GAP);
  });

  it('las portadas se reparten para salir lo más grandes posible (ADR-375)', () => {
    expect(tileIn(5, 104, 700, 280).cols).toBe(5);
    expect(tileIn(5, 104, 700, 620).cols).toBe(3);
    expect(tileIn(6, 104, 700, 620)).toMatchObject({ cols: 3, tall: false });
    expect(tileIn(1, 104, 300, 460).tall).toBe(true);
    expect(tileIn(1, 104, 300, 160).tall).toBe(false);
    // Ya ocupan todo el ancho: estirarlas sería dejar un hueco
    expect(widens(3, 104, 400, 200)).toBe(false);
    expect(widens(3, 104, 1100, 200)).toBe(true);
  });

  it('un bloque sin nada que enseñar no crece (ADR-375)', () => {
    const data = (d: object) => ({ state: 'OK', ...d }) as unknown as WidgetDataView;
    expect(growOf('NEWS', data({ news: [{}] }))).toBeGreaterThan(
      growOf('GOALS', data({ goals: [{}] })),
    );
    expect(growOf('NEWS', data({ news: [] }))).toBe(0);
    expect(growOf('WISHLIST_TOP', { state: 'PRIVATE' } as WidgetDataView)).toBe(0);
  });

  it('nunca se pisan ni dejan un hueco', () => {
    let seed = 7;
    const next = (n: number) => (seed = (seed * 48271) % 2147483647) % n;
    for (let round = 0; round < 300; round++) {
      const columns = 2 + next(3);
      const boxes = Array.from({ length: 1 + next(12) }, () => box(1 + next(3), 90 + next(350)));
      const room = round % 2 ? 1600 : 0;
      const cells = pack(boxes, columns, room);
      if (endOfCells(pack(boxes, columns)) <= room) expect(endOfCells(cells)).toBe(room);
      cells.forEach((c, i) => expect(c.height).toBeGreaterThanOrEqual(boxes[i].height(c.span)!));
      const bottom = Math.max(...cells.map(end));
      for (let column = 0; column < columns; column++) {
        const inColumn = cells
          .filter((c) => c.column <= column && column < c.column + c.span)
          .sort((a, b) => a.top - b.top);
        expect(inColumn[0].top).toBe(0);
        expect(end(inColumn.at(-1)!)).toBe(bottom);
        for (let k = 1; k < inColumn.length; k++)
          expect(inColumn[k].top).toBe(end(inColumn[k - 1]) + GAP);
      }
    }
  });
});
