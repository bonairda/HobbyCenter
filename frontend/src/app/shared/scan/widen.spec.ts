import { widen } from './widen';

describe('widen (ADR-383)', () => {
  // Un móvil de pie da 9:16 y enseña el centro en 3:4
  const seen = { x: 0, y: 0.125, w: 1, h: 0.75 };

  it('girado, llena una pantalla de 16:9 con lo que el móvil no enseña', () => {
    const { crop, ratio } = widen(seen, 3 / 4, 9 / 16);
    expect(crop).toEqual({ x: 0, y: 0, w: 1, h: 1 });
    expect(ratio).toBeCloseTo(9 / 16);
  });

  it('crece por el lado que hace falta y se para donde acaba la imagen', () => {
    const { crop, ratio } = widen({ x: 0.5, y: 0, w: 0.4, h: 1 }, 1, 2);
    expect(crop.w).toBeCloseTo(0.8);
    expect(crop.x).toBeCloseTo(0.2);
    expect(ratio).toBeCloseTo(2);
    expect(widen(seen, 3 / 4, 1 / 4).crop.h).toBe(1);
  });

  it('si ya tiene esa forma, se queda igual', () => {
    expect(widen(seen, 3 / 4, 3 / 4).crop).toEqual(seen);
  });
});
