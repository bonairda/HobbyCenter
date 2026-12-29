import { WidgetDataView } from '../../api/models/widget-data-view';
import { Box, CAP, Cell, GAP, OPEN_CAP, columnsFor, fit, pack, spanOf } from './layout';

const box = (span: number, height: number): Box => ({ span, height: () => height });
const end = (c: Cell) => c.top + c.height;

describe('dashboards que se ajustan a sus datos (ADR-370)', () => {
  it('el ancho sale de lo que hay', () => {
    const items = (n: number) =>
      ({ state: 'OK', items: new Array(n).fill({}) }) as unknown as WidgetDataView;
    expect([0, 3, 4, 8, 9].map((n) => spanOf('WISHLIST_TOP', items(n)))).toEqual([1, 1, 2, 2, 3]);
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

  it('dos que acaban casi a la vez acaban a la vez, y lo siguiente empieza igual', () => {
    const [a, b, c, d] = pack([box(1, 200), box(1, 220), box(1, 100), box(1, 100)], 2);
    expect(end(a)).toBe(end(b));
    expect([c.top, d.top]).toEqual([220 + GAP, 220 + GAP]);
  });

  it('lo que quedaría vacío a la derecha se ocupa', () => {
    const cells = pack([box(1, 200), box(1, 200), box(1, 200), box(1, 200)], 3);
    expect(cells[3]).toMatchObject({ column: 0, span: 3 });
  });

  it('no se ensancha si así mediría más de lo que cabe', () => {
    const tall: Box = { span: 1, height: (s) => (s === 1 ? 100 : 400) };
    const [first] = pack([tall, box(2, 100)], 2);
    expect(first.span).toBe(1);
  });

  it('sin saber aún cuánto mide todo, nada se ensancha', () => {
    const unseen: Box = { span: 1, height: () => undefined };
    expect(pack([unseen], 3)[0].span).toBe(1);
  });

  it('nunca se pisan ni dejan huecos entre medias', () => {
    let seed = 7;
    const next = (n: number) => (seed = (seed * 48271) % 2147483647) % n;
    for (let round = 0; round < 300; round++) {
      const columns = 2 + next(3);
      const boxes = Array.from({ length: 1 + next(12) }, () => box(1 + next(3), 90 + next(350)));
      const cells = pack(boxes, columns);
      cells.forEach((a, i) => {
        expect(a.column + a.span).toBeLessThanOrEqual(columns);
        expect(a.height).toBeGreaterThanOrEqual(boxes[i].height(a.span)!);
        for (const b of cells.slice(i + 1)) {
          const apart =
            a.column + a.span <= b.column ||
            b.column + b.span <= a.column ||
            end(a) + GAP <= b.top ||
            end(b) + GAP <= a.top;
          expect(apart).toBe(true);
        }
      });
    }
  });
});
