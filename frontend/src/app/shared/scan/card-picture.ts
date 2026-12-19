/**
 * Huella del dibujo de una carta para reconocerla aunque el texto no se lea (ADR-159).
 *
 * Es lo mismo que calcula el servidor con las portadas (`CardPicture.java`): la zona del dibujo se
 * divide en una cuadrícula y se guarda el color medio de cada celda, centrado y normalizado por
 * canal (da igual la luz de la foto). Como el recorte de la foto nunca es exacto, se calculan
 * {@link VARIANTS} variantes con la zona un poco movida y escalada, y el servidor se queda con la
 * mejor. Solo sale del móvil esta huella (unos números por celda), nunca la foto. Si se cambia
 * algo aquí, también en el servidor: tienen que dar los mismos números.
 */

/** Zona del dibujo en fracciones de la carta: x0, y0, x1, y1. */
export const PICTURE_REGION = [0.05, 0.06, 0.95, 0.62] as const;
const FINE = 12;
const COARSE = 6;
const SHIFTS = [-0.02, 0, 0.02];
const SCALES = [0.97, 1, 1.03];
export const VARIANTS = SHIFTS.length * SHIFTS.length * SCALES.length;
export const PICTURE_BYTES = VARIANTS * (FINE * FINE + COARSE * COARSE) * 3;
/** Ancho al que se reduce la carta antes de calcularla: sobra para una cuadrícula de 12. */
const WORK_WIDTH = 400;

type Region = readonly [number, number, number, number];

/** Huella (base64) de una carta recortada; null si no se puede dibujar. */
export function cardPicture(sheet: HTMLCanvasElement): string | null {
  if (!sheet.width || !sheet.height) return null;
  const scale = Math.min(1, WORK_WIDTH / sheet.width);
  const canvas = document.createElement('canvas');
  canvas.width = Math.max(1, Math.round(sheet.width * scale));
  canvas.height = Math.max(1, Math.round(sheet.height * scale));
  const ctx = canvas.getContext('2d', { willReadFrequently: true });
  if (!ctx) return null;
  try {
    ctx.imageSmoothingEnabled = true;
    ctx.imageSmoothingQuality = 'high';
    ctx.drawImage(sheet, 0, 0, canvas.width, canvas.height);
    const data = ctx.getImageData(0, 0, canvas.width, canvas.height).data;
    return toBase64(pictureBytes(data, canvas.width, canvas.height));
  } catch {
    return null;
  } finally {
    canvas.width = 0;
    canvas.height = 0;
  }
}

/** Las variantes seguidas, cada una la huella fina y luego la gruesa, en bytes con signo. */
export function pictureBytes(rgba: ArrayLike<number>, width: number, height: number): Int8Array {
  const sums = integral(rgba, width, height);
  const out = new Int8Array(PICTURE_BYTES);
  let at = 0;
  for (const region of variantRegions()) {
    for (const cells of [FINE, COARSE]) {
      out.set(describe(sums, width, height, region, cells), at);
      at += cells * cells * 3;
    }
  }
  return out;
}

/** Zonas de las variantes en el mismo orden que el servidor: desplazamiento x, y, escala. */
export function variantRegions(): Region[] {
  const [x0, y0, x1, y1] = PICTURE_REGION;
  const cx = (x0 + x1) / 2;
  const cy = (y0 + y1) / 2;
  const hw = (x1 - x0) / 2;
  const hh = (y1 - y0) / 2;
  const out: Region[] = [];
  for (const dx of SHIFTS) {
    for (const dy of SHIFTS) {
      for (const s of SCALES) {
        out.push([cx + dx - hw * s, cy + dy - hh * s, cx + dx + hw * s, cy + dy + hh * s]);
      }
    }
  }
  return out;
}

/** Sumas acumuladas por canal ((w+1)×(h+1)), para sumar cualquier rectángulo al momento. */
function integral(rgba: ArrayLike<number>, w: number, h: number): Uint32Array[] {
  const stride = w + 1;
  const tables = [0, 1, 2].map(() => new Uint32Array(stride * (h + 1)));
  for (let ch = 0; ch < 3; ch++) {
    const t = tables[ch];
    for (let y = 0; y < h; y++) {
      let row = 0;
      for (let x = 0; x < w; x++) {
        row += rgba[(y * w + x) * 4 + ch];
        t[(y + 1) * stride + x + 1] = t[y * stride + x + 1] + row;
      }
    }
  }
  return tables;
}

/**
 * Primer píxel cuyo centro cae en o después del borde {@code edge} (fracción): un píxel cuenta en
 * la celda donde cae su centro, como en el servidor.
 */
function firstPixel(edge: number, size: number): number {
  return Math.min(size, Math.max(0, Math.ceil(edge * size - 0.5)));
}

function describe(
  sums: Uint32Array[],
  w: number,
  h: number,
  region: Region,
  cells: number,
): Int8Array {
  const [x0, y0, x1, y1] = region;
  const xs = Array.from({ length: cells + 1 }, (_, c) =>
    firstPixel(x0 + ((x1 - x0) * c) / cells, w),
  );
  const ys = Array.from({ length: cells + 1 }, (_, c) =>
    firstPixel(y0 + ((y1 - y0) * c) / cells, h),
  );
  const n = cells * cells;
  const stride = w + 1;
  const v = new Float64Array(n * 3);
  for (let ch = 0; ch < 3; ch++) {
    const t = sums[ch];
    let mean = 0;
    for (let cy = 0; cy < cells; cy++) {
      for (let cx = 0; cx < cells; cx++) {
        const a = xs[cx];
        const b = xs[cx + 1];
        const c = ys[cy];
        const d = ys[cy + 1];
        const count = (b - a) * (d - c);
        const sum = t[d * stride + b] - t[c * stride + b] - t[d * stride + a] + t[c * stride + a];
        const avg = count > 0 ? sum / count : 0;
        v[ch * n + cy * cells + cx] = avg;
        mean += avg;
      }
    }
    mean /= n;
    let norm = 0;
    for (let i = 0; i < n; i++) {
      v[ch * n + i] -= mean;
      norm += v[ch * n + i] ** 2;
    }
    norm = Math.sqrt(norm);
    for (let i = 0; i < n; i++) v[ch * n + i] = norm < 1e-6 ? 0 : v[ch * n + i] / norm;
  }
  let max = 0;
  for (const x of v) max = Math.max(max, Math.abs(x));
  const out = new Int8Array(v.length);
  for (let i = 0; i < v.length; i++) out[i] = max === 0 ? 0 : Math.round((v[i] / max) * 127);
  return out;
}

function toBase64(bytes: Int8Array): string {
  const u8 = new Uint8Array(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  let s = '';
  for (let i = 0; i < u8.length; i += 4096) {
    s += String.fromCharCode(...u8.subarray(i, i + 4096));
  }
  return btoa(s);
}
