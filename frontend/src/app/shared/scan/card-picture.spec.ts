import { describe, expect, it } from 'vitest';
import { PICTURE_BYTES, pictureBytes, VARIANTS } from './card-picture';

/** Una imagen de prueba: degradados en rojo y verde y una mezcla en azul (la misma que en el servidor). */
function gradient(w = 40, h = 56): Uint8ClampedArray {
  const d = new Uint8ClampedArray(w * h * 4);
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const i = (y * w + x) * 4;
      d[i] = x * 6;
      d[i + 1] = y * 4;
      d[i + 2] = (x * y) % 256;
      d[i + 3] = 255;
    }
  }
  return d;
}

const VARIANT = PICTURE_BYTES / VARIANTS;

function cosine(a: Int8Array, b: Int8Array): number {
  let dot = 0;
  let na = 0;
  let nb = 0;
  for (let i = 0; i < a.length; i++) {
    dot += a[i] * b[i];
    na += a[i] * a[i];
    nb += b[i] * b[i];
  }
  return dot / Math.sqrt(na * nb);
}

describe('pictureBytes (ADR-159)', () => {
  it('da los mismos números que el servidor (CardPictureTests)', () => {
    const b = pictureBytes(gradient(), 40, 56);
    expect(b.length).toBe(PICTURE_BYTES);
    expect(VARIANTS).toBe(27);
    // Variante central, huella fina; variante 0, gruesa; variante 26, fina desde el 200
    expect(Array.from(b.slice(13 * VARIANT, 13 * VARIANT + 12))).toEqual([
      -101, -82, -64, -46, -27, -9, 9, 27, 46, 64, 82, 101,
    ]);
    expect(Array.from(b.slice(432, 444))).toEqual([
      -75, -46, -17, 14, 46, 77, -75, -46, -17, 14, 46, 77,
    ]);
    expect(Array.from(b.slice(26 * VARIANT + 200, 26 * VARIANT + 212))).toEqual([
      -27, -27, -27, -27, -11, -11, -11, -11, -11, -11, -11, -11,
    ]);
  });

  it('no cambia con la luz de la foto', () => {
    const normal = gradient();
    const dark = normal.map((v, i) => (i % 4 === 3 ? v : Math.round(v * 0.6) + 10));
    const a = pictureBytes(normal, 40, 56).slice(13 * VARIANT, 13 * VARIANT + 432);
    const b = pictureBytes(dark, 40, 56).slice(13 * VARIANT, 13 * VARIANT + 432);
    expect(cosine(a, b)).toBeGreaterThan(0.99);
  });

  it('una imagen lisa no tiene huella', () => {
    const flat = new Uint8ClampedArray(40 * 56 * 4).fill(128);
    expect(pictureBytes(flat, 40, 56).every((v) => v === 0)).toBe(true);
  });
});
