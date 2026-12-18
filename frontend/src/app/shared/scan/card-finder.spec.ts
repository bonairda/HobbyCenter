import { describe, expect, it } from 'vitest';
import { cardZones, findCard } from './card-finder';

const W = 120;
const H = 160;

/** Mesa con ruido y, encima, una carta con marco y dibujo, girada unos grados. */
function scene(card: { x: number; y: number; w: number } | null, degrees = 0): Uint8Array {
  const gray = new Uint8Array(W * H);
  const angle = (degrees * Math.PI) / 180;
  for (let y = 0; y < H; y++) {
    for (let x = 0; x < W; x++) {
      let v = 95 + ((x * 7 + y * 13) % 11);
      if (card) {
        const h = (card.w * 88) / 63;
        const dx = x - card.x - card.w / 2;
        const dy = y - card.y - h / 2;
        const u = (dx * Math.cos(angle) + dy * Math.sin(angle)) / card.w + 0.5;
        const t = (dy * Math.cos(angle) - dx * Math.sin(angle)) / h + 0.5;
        if (u >= 0 && u < 1 && t >= 0 && t < 1) {
          v = 25;
          if (u > 0.05 && u < 0.95 && t > 0.04 && t < 0.92) v = 200;
          if (u > 0.1 && u < 0.9 && t > 0.14 && t < 0.55) v = 60 + ((x * 31 + y * 17) % 120);
        }
      }
      gray[y * W + x] = v;
    }
  }
  return gray;
}

describe('findCard', () => {
  it.each([
    ['centrada y grande', { x: 10, y: 10, w: 98 }, 0],
    ['pequeña y en una esquina', { x: 50, y: 60, w: 62 }, 0],
    ['algo torcida', { x: 25, y: 25, w: 75 }, 2],
  ])('encuentra la carta %s', (_, card, degrees) => {
    const found = findCard(scene(card, degrees), W, H)!;
    expect(found).not.toBeNull();
    expect(Math.abs(found.x * W - card.x)).toBeLessThan(6);
    expect(Math.abs(found.y * H - card.y)).toBeLessThan(8);
    expect(Math.abs(found.w * W - card.w)).toBeLessThan(10);
  });

  it('una carta con el dibujo hasta el borde: el contorno, no el marco de dentro (ADR-158)', () => {
    const card = { x: 14, y: 12, w: 90 };
    const gray = new Uint8Array(W * H);
    const h = (card.w * 88) / 63;
    for (let y = 0; y < H; y++) {
      for (let x = 0; x < W; x++) {
        const u = (x - card.x) / card.w;
        const t = (y - card.y) / h;
        let v = 95 + ((x * 7 + y * 13) % 11);
        // Borde fino y claro y, dentro, el dibujo oscuro: el marco de dentro se ve más que el contorno
        if (u >= 0 && u < 1 && t >= 0 && t < 1)
          v = u > 0.05 && u < 0.95 && t > 0.04 && t < 0.92 ? 20 : 138;
        gray[y * W + x] = v;
      }
    }
    const found = findCard(gray, W, H)!;
    expect(Math.abs(found.w * W - card.w)).toBeLessThan(5);
    expect(Math.abs(found.x * W - card.x)).toBeLessThan(4);
  });

  it('no se inventa una en una mesa vacía', () => {
    expect(findCard(scene(null), W, H)).toBeNull();
  });
});

describe('cardZones', () => {
  it('no se sale de la imagen', () => {
    const { name, footers } = cardZones({ x: 0.02, y: 0.02, w: 0.96, h: 0.96 }, false);
    for (const z of [name, ...footers]) {
      expect(z.x).toBeGreaterThanOrEqual(0);
      expect(z.x + z.w).toBeLessThanOrEqual(1.0001);
      expect(z.y + z.h).toBeLessThanOrEqual(1.0001);
    }
  });
});
