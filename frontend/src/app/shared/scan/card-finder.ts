import { Box } from './barcode';

/**
 * Encuentra una carta en una imagen por sus cuatro bordes (ADR-152): no hace falta encajarla en el
 * recuadro. Se mira la imagen reducida, con su cambio de tono en cada punto, y se busca el rectángulo
 * de 63 × 88 con más borde en los cuatro lados. Barato: se hace varias veces por segundo.
 */
const RATIO = 88 / 63;
/** Ancho de la imagen reducida. */
export const FINDER_WIDTH = 120;
/** Cambio de tono a partir del que un borde cuenta entero: así el dibujo no pesa más que el contorno. */
const STRONG = 40;
/** Parte del borde que tiene que verse, de media, para darlo por bueno. */
const ENOUGH = 0.45;
/**
 * Borde que se ve casi entero: de los rectángulos así, la carta es el mayor. En las cartas con el
 * dibujo hasta el borde, el marco de dentro se ve tanto como el contorno (ADR-158).
 */
const CLEAR = 0.85;

/** @param gray tonos (0-255) por filas; @returns la carta, en proporción 0-1, o null */
export function findCard(gray: ArrayLike<number>, w: number, h: number): Box | null {
  const at = (x: number, y: number) => gray[y * w + x];
  // Sumas acumuladas de los bordes verticales (por columnas) y horizontales (por filas)
  const vertical = new Float32Array(w * (h + 1));
  const horizontal = new Float32Array((w + 1) * h);
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      // El mayor de los puntos de al lado: una carta algo torcida también da una línea
      let dx = 0;
      for (let i = Math.max(1, x - 1); i <= Math.min(w - 2, x + 1); i++) {
        dx = Math.max(dx, Math.abs(at(i + 1, y) - at(i - 1, y)));
      }
      let dy = 0;
      for (let i = Math.max(1, y - 1); i <= Math.min(h - 2, y + 1); i++) {
        dy = Math.max(dy, Math.abs(at(x, i + 1) - at(x, i - 1)));
      }
      vertical[(y + 1) * w + x] = vertical[y * w + x] + Math.min(1, dx / STRONG);
      horizontal[y * (w + 1) + x + 1] = horizontal[y * (w + 1) + x] + Math.min(1, dy / STRONG);
    }
  }
  let best: Box | null = null;
  let bestScore = 0;
  let clear: Box | null = null;
  let clearScore = 0;
  for (let cw = Math.round(w * 0.4); cw < w - 2; cw += 2) {
    for (const stretch of [0.96, 1, 1.04]) {
      const ch = Math.round(cw * RATIO * stretch);
      if (ch >= h - 2) continue;
      // Sin las esquinas, que son redondas
      const mx = Math.round(cw * 0.06);
      const my = Math.round(ch * 0.06);
      for (let y = 1; y + ch < h - 1; y += 2) {
        const top = y * (w + 1);
        const bottom = (y + ch) * (w + 1);
        for (let x = 1; x + cw < w - 1; x++) {
          const a = x + mx;
          const b = x + cw - mx;
          const t = (horizontal[top + b] - horizontal[top + a]) / (b - a);
          if (t < 0.25) continue;
          const d = (horizontal[bottom + b] - horizontal[bottom + a]) / (b - a);
          if (d < 0.25) continue;
          const from = (y + my) * w;
          const to = (y + ch - my) * w;
          const tall = ch - 2 * my;
          const l = (vertical[to + x] - vertical[from + x]) / tall;
          const r = (vertical[to + x + cw] - vertical[from + x + cw]) / tall;
          const support = ((t + d + l + r) / 4 + Math.min(t, d, l, r)) / 2;
          if (support < ENOUGH) continue;
          // El mayor de los que se ven claros y, a igual tamaño, el que más
          if (support >= CLEAR && cw + support > clearScore) {
            clearScore = cw + support;
            clear = { x: x / w, y: y / h, w: cw / w, h: ch / h };
          }
          // A igual borde, el rectángulo mayor: el contorno, no el marco de dentro
          const score = support * (0.75 + (0.25 * cw) / w);
          if (score > bestScore) {
            bestScore = score;
            best = { x: x / w, y: y / h, w: cw / w, h: ch / h };
          }
        }
      }
    }
  }
  return clear ?? best;
}

/** La carta que se ve en la imagen, en proporción 0-1 de ella. */
export function findCardIn(image: HTMLCanvasElement): Box | null {
  const w = FINDER_WIDTH;
  const h = Math.round((image.height / image.width) * w);
  if (!image.width || h < 40 || h > 4 * w) return null;
  const canvas = document.createElement('canvas');
  canvas.width = w;
  canvas.height = h;
  const context = canvas.getContext('2d', { willReadFrequently: true });
  if (!context) return null;
  context.imageSmoothingQuality = 'high';
  context.drawImage(image, 0, 0, w, h);
  const { data } = context.getImageData(0, 0, w, h);
  const gray = new Uint8Array(w * h);
  for (let i = 0; i < gray.length; i++) {
    gray[i] = 0.299 * data[i * 4] + 0.587 * data[i * 4 + 1] + 0.114 * data[i * 4 + 2];
  }
  return findCard(gray, w, h);
}

/** Dónde está escrito, en proporción de la carta: con margen, porque los bordes no son exactos. */
const NAME = { x: 0, y: -0.02, w: 1, h: 0.16 };
const FOOTER = [0.83, 0.9, 0.95].map((y) => ({ x: 0, y, w: 1, h: 0.1 }));
/** Si la carta no se ha encontrado, se lee más alto: puede estar en cualquier parte. */
const WIDE_NAME = { x: -0.06, y: -0.06, w: 1.12, h: 0.28 };
const WIDE_FOOTER = [0.72, 0.8, 0.88, 0.96].map((y) => ({ x: -0.06, y, w: 1.12, h: 0.11 }));

export interface CardZones {
  name: Box;
  footers: Box[];
}

/** Zonas que leer de una carta encontrada o, si no se encuentra, alrededor del recuadro guía. */
export function cardZones(card: Box, exact: boolean): CardZones {
  return {
    name: inside(card, exact ? NAME : WIDE_NAME),
    footers: (exact ? FOOTER : WIDE_FOOTER).map((f) => inside(card, f)).filter((z) => z.h > 0.01),
  };
}

/** Una parte de un recuadro, sin salirse de la imagen. */
export function inside(box: Box, part: Box): Box {
  const x = Math.min(1, Math.max(0, box.x + part.x * box.w));
  const y = Math.min(1, Math.max(0, box.y + part.y * box.h));
  return {
    x,
    y,
    w: Math.max(0, Math.min(1, box.x + (part.x + part.w) * box.w) - x),
    h: Math.max(0, Math.min(1, box.y + (part.y + part.h) * box.h) - y),
  };
}
