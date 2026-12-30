import { bands } from './pair-chart';

describe('bands', () => {
  it('keeps one stretch while the value stays above what was paid', () => {
    const r = bands([
      { x: 0, out: 10, in: 12 },
      { x: 10, out: 10, in: 20 },
    ]);
    expect(r).toEqual([
      {
        gain: true,
        points: [
          [0, 12],
          [10, 20],
          [10, 10],
          [0, 10],
        ],
      },
    ]);
  });

  it('splits where the two lines cross', () => {
    const r = bands([
      { x: 0, out: 10, in: 20 },
      { x: 10, out: 20, in: 10 },
    ]);
    expect(r.map((b) => b.gain)).toEqual([true, false]);
    // Se cruzan a mitad de camino
    expect(r[0].points).toContainEqual([5, 15]);
    expect(r[1].points[0]).toEqual([5, 15]);
  });

  it('touching without crossing does not change the side', () => {
    const r = bands([
      { x: 0, out: 10, in: 20 },
      { x: 5, out: 10, in: 10 },
      { x: 10, out: 10, in: 20 },
    ]);
    expect(r.map((b) => b.gain)).toEqual([true]);
  });

  it('draws nothing with a single day', () => {
    expect(bands([{ x: 0, out: 1, in: 2 }])).toEqual([]);
  });
});
