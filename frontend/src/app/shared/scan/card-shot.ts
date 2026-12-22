import { Box, toCanvas } from './barcode';
import { cardZones, findCardIn } from './card-finder';
import { cardPicture } from './card-picture';
import {
  boxQuad,
  findQuads,
  homography,
  Pixels,
  Quad,
  quadPixels,
  shift,
  straighten,
} from './card-quad';

/** Recuadro guía de la pantalla (el mismo que el de los estilos), en proporción de lo que se ve. */
export const GUIDE: Box = { x: 0.1, y: 0.08, w: 0.8, h: 0.84 };

/** Lado mayor de la foto: sobra para la letra del pie y caben varias en la memoria de un móvil. */
const PHOTO_MAX = 1900;
/** Por debajo de esto, lo encontrado no es el borde de una carta. */
const MIN_SCORE = 0.35;

/** Una foto por leer: solo está en la memoria, hasta que se sabe qué carta es (ADR-059). */
export interface Shot {
  photo: HTMLCanvasElement;
  /** Dónde puede estar la carta, lo más probable primero. */
  quads: Quad[];
}

/** El fotograma que se ve en pantalla, con la carta donde se estaba viendo. */
export function frameShot(video: HTMLVideoElement, view: Box, seen: Box | null): Shot {
  return shotOf(toCanvas(video, view, PHOTO_MAX), seen ? [seen, GUIDE] : [GUIDE]);
}

/** Una foto de la galería: la carta puede ocuparla entera o tener fondo alrededor. */
export function photoShot(image: HTMLImageElement): Shot {
  const photo = toCanvas(image, undefined, PHOTO_MAX);
  return shotOf(photo, [centered(photo, 0.96), centered(photo, 0.8), centered(photo, 0.62)]);
}

function shotOf(photo: HTMLCanvasElement, places: Box[]): Shot {
  const box = findCardIn(photo);
  const pixels = quadPixels(photo);
  const found = pixels
    ? [...places, ...(box ? [box] : [])]
        .flatMap((place) => findQuads(pixels, place, 2))
        .filter((f) => f.score > MIN_SCORE)
        .sort((a, b) => b.score - a.score)
    : [];
  const quads: Quad[] = [];
  for (const { corners } of found) {
    if (quads.length < 3 && quads.every((q) => shift(q, corners) > 0.02)) quads.push(corners);
  }
  // Sin bordes a la vista (una carta escaneada llena la imagen): donde debería estar
  if (!quads.length) quads.push(boxQuad(box ?? places[0]));
  return { photo, quads };
}

/** El hueco de una carta en el centro de la imagen, de esa parte de lo que cabe. */
function centered(image: { width: number; height: number }, part: number): Box {
  const width = Math.min(image.width, (image.height * 63) / 88) * part;
  const w = width / image.width;
  const h = (width * 88) / 63 / image.height;
  return { x: (1 - w) / 2, y: (1 - h) / 2, w, h };
}

const WHOLE: Box = { x: 0, y: 0, w: 1, h: 1 };

export function shotPicture(shot: Shot, quad: Quad): string | null {
  const sheet = straighten(shot.photo, quad, WHOLE, 280);
  try {
    return cardPicture(sheet);
  } finally {
    discard(sheet);
  }
}

/** El nombre y las franjas del pie, la del medio primero: es la que suele tener el número. */
export function shotTexts(
  shot: Shot,
  quad: Quad,
): { name: HTMLCanvasElement; footers: HTMLCanvasElement[] } {
  const zones = cardZones(WHOLE, true);
  const [first, middle, last] = zones.footers.map((z) => straighten(shot.photo, quad, z, 1300));
  return { name: straighten(shot.photo, quad, zones.name, 1200), footers: [middle, last, first] };
}

/** La mitad de abajo, donde está escrito el idioma: el texto de la carta y su pie. */
export function shotRules(shot: Shot, quad: Quad): HTMLCanvasElement {
  return straighten(shot.photo, quad, { x: 0.03, y: 0.56, w: 0.94, h: 0.43 }, 1200);
}

/** Borra una imagen de la memoria: el lienzo vacío deja de ocupar sus píxeles. */
export function discard(...canvases: (HTMLCanvasElement | null | undefined)[]): void {
  for (const canvas of canvases) {
    if (!canvas) continue;
    canvas.width = 0;
    canvas.height = 0;
  }
}

const COLS = 7;
const ROWS = 9;

/**
 * Cómo se ve la carta, en unos pocos colores: para saber si la que hay delante es la misma de la foto
 * anterior o ya han puesto otra encima.
 */
export function glance(pixels: Pixels, quad: Quad): Float32Array {
  const m = homography(
    boxQuad(WHOLE),
    quad.map((p) => ({ x: p.x * pixels.width, y: p.y * pixels.height })),
  );
  const out = new Float32Array(COLS * ROWS * 3);
  for (let r = 0; r < ROWS; r++) {
    for (let c = 0; c < COLS; c++) {
      const sum = [0, 0, 0];
      for (let j = 0; j < 4; j++) {
        for (let i = 0; i < 4; i++) {
          const u = 0.06 + (0.88 * (c + (i + 0.5) / 4)) / COLS;
          const v = 0.06 + (0.88 * (r + (j + 0.5) / 4)) / ROWS;
          const z = m[6] * u + m[7] * v + 1;
          const x = Math.min(pixels.width - 1, Math.max(0, ((m[0] * u + m[1] * v + m[2]) / z) | 0));
          const y = Math.min(
            pixels.height - 1,
            Math.max(0, ((m[3] * u + m[4] * v + m[5]) / z) | 0),
          );
          for (let k = 0; k < 3; k++) sum[k] += pixels.data[(y * pixels.width + x) * 4 + k];
        }
      }
      for (let k = 0; k < 3; k++) out[(r * COLS + c) * 3 + k] = sum[k];
    }
  }
  const mean = out.reduce((a, b) => a + b, 0) / out.length;
  let norm = 0;
  for (let i = 0; i < out.length; i++) norm += (out[i] -= mean) ** 2;
  norm = Math.sqrt(norm) || 1;
  return out.map((v) => v / norm);
}

/** Dos vistazos son de la misma carta. */
export function sameGlance(a: Float32Array, b: Float32Array, min = 0.9): boolean {
  return a.reduce((sum, v, i) => sum + v * b[i], 0) > min;
}
