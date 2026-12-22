import { describe, expect, it } from 'vitest';
import { AutoShot, STILL_MS } from './auto-shot';
import { boxQuad, findQuads, homography, Pixels, Quad, shift } from './card-quad';
import { glance, sameGlance } from './card-shot';

const W = 315;
const H = 420;
const GUIDE = { x: 0.1, y: 0.08, w: 0.8, h: 0.84 };

/** Una carta con marco claro y un dibujo, girada, sobre un fondo con algo de ruido. */
function scene(tilt: number, width = 0.72, art = 1, card = true): { pixels: Pixels; quad: Quad } {
  const w = W * width;
  const h = (w * 88) / 63;
  const a = (tilt * Math.PI) / 180;
  const quad = [
    [-1, -1],
    [1, -1],
    [1, 1],
    [-1, 1],
  ].map(([u, v]) => {
    const [x, y] = [(u * w) / 2, (v * h) / 2];
    return {
      x: (W / 2 + x * Math.cos(a) - y * Math.sin(a)) / W,
      y: (H / 2 + x * Math.sin(a) + y * Math.cos(a)) / H,
    };
  }) as Quad;
  const m = homography(
    quad.map((p) => ({ x: p.x * W, y: p.y * H })),
    boxQuad({ x: 0, y: 0, w: 1, h: 1 }),
  );
  const data = new Uint8ClampedArray(W * H * 4);
  for (let y = 0; y < H; y++) {
    for (let x = 0; x < W; x++) {
      const z = m[6] * x + m[7] * y + 1;
      const u = (m[0] * x + m[1] * y + m[2]) / z;
      const v = (m[3] * x + m[4] * y + m[5]) / z;
      const i = (y * W + x) * 4;
      let c = [70 + ((x * 7 + y * 13) % 9), 55, 45];
      if (card && u >= 0 && u <= 1 && v >= 0 && v <= 1) {
        c = [235, 215, 120];
        if (u > 0.08 && u < 0.92 && v > 0.1 && v < 0.5) {
          c = [40 * art + 100 * u, 200 - 60 * art * v, 90 + 50 * Math.sin(u * 9 * art)];
        }
      }
      data.set([...c, 255], i);
    }
  }
  return { pixels: { data, width: W, height: H }, quad };
}

describe('findQuads', () => {
  for (const tilt of [0, 3, -6, 9]) {
    it(`encuentra las esquinas con la carta girada ${tilt}°`, () => {
      const { pixels, quad } = scene(tilt);
      const [found] = findQuads(pixels, GUIDE);
      expect(found.score).toBeGreaterThan(0.6);
      expect(shift(found.corners, quad)).toBeLessThan(0.012);
    });
  }

  it('sin carta no se inventa una', () => {
    expect(findQuads(scene(0, 0.72, 1, false).pixels, GUIDE)).toEqual([]);
  });
});

describe('homography', () => {
  it('lleva cada esquina a la suya', () => {
    const { quad } = scene(5);
    const m = homography(boxQuad({ x: 0, y: 0, w: 1, h: 1 }), quad);
    const z = m[6] + m[7] + 1;
    expect((m[0] + m[1] + m[2]) / z).toBeCloseTo(quad[2].x, 6);
    expect((m[3] + m[4] + m[5]) / z).toBeCloseTo(quad[2].y, 6);
  });
});

describe('AutoShot (ADR-213)', () => {
  const look = (auto: AutoShot, s: ReturnType<typeof scene>, now: number, card = true) =>
    auto.look(card ? { corners: s.quad, score: 0.9 } : null, () => glance(s.pixels, s.quad), now);

  it('espera a que esté quieta y no repite la misma carta', () => {
    const auto = new AutoShot();
    const one = scene(0);
    expect(look(auto, one, 0)).toBe('good');
    expect(look(auto, one, STILL_MS + 1)).toBe('shoot');
    auto.taken(glance(one.pixels, one.quad));
    look(auto, one, 600);
    expect(look(auto, one, 2000)).toBe('good');
  });

  it('otra encima sí se fotografía, y la misma después de retirarla', () => {
    const auto = new AutoShot();
    const one = scene(0);
    const two = scene(1, 0.72, 3);
    expect(sameGlance(glance(one.pixels, one.quad), glance(two.pixels, two.quad))).toBe(false);
    auto.taken(glance(one.pixels, one.quad));
    look(auto, two, 100);
    expect(look(auto, two, 700)).toBe('shoot');
    auto.taken(glance(two.pixels, two.quad));
    look(auto, two, 800, false);
    look(auto, two, 1300, false);
    look(auto, two, 1400);
    expect(look(auto, two, 2000)).toBe('shoot');
  });

  it('lejos o cortada por el borde, no', () => {
    const auto = new AutoShot();
    expect(look(auto, scene(0, 0.35), 0)).toBe('far');
    expect(look(auto, scene(0, 1.1), 0)).toBe('none');
  });
});
