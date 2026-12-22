import { Box } from './barcode';

/**
 * La carta por sus cuatro lados, aunque esté girada o en perspectiva (ADR-213). Alrededor de donde
 * se espera (el marco de la pantalla, o donde se vio antes) se buscan, para cada lado, las rectas con
 * más borde; de sus cruces sale el cuadrilátero que más se parece a una carta de 63 × 88. Con él se
 * endereza: recortar un rectángulo recto de una carta girada 6° ya descolocaba el dibujo.
 */
export interface Point {
  x: number;
  y: number;
}
/** Esquinas en proporción de la imagen: arriba izquierda, arriba derecha, abajo derecha, abajo izquierda. */
export type Quad = [Point, Point, Point, Point];

export interface FoundQuad {
  corners: Quad;
  /** De 0 a 1, cuánto borde se ve en los cuatro lados. */
  score: number;
}

const RATIO = 88 / 63;
/** Alto en puntos de la imagen en la que se busca: sobra para situar el borde con un error del 0,5 %. */
const HEIGHT = 420;
/** Hasta dónde se busca cada lado, en proporción del ancho de la carta esperada. */
const BAND = 0.16;
/** Puntos en los que se mira cada lado. */
const PROBES = 48;
/** Giro que se admite: unos 10° a cada lado. */
const SLOPES = 14;
const SLOPE_STEP = 0.0125;
/** Rectas candidatas de cada lado. */
const LINES = 6;
/** Cambio de color a partir del que es un borde, y a partir del que cuenta entero. */
const FAINT = 9;
const STRONG = 35;

/** Una recta: a + b·(t − mid), con t a lo largo del lado. */
interface Line {
  a: number;
  b: number;
  mid: number;
  score: number;
}

/** Imagen reducida en la que buscar. */
export interface Pixels {
  data: ArrayLike<number>;
  width: number;
  height: number;
}

export function quadPixels(image: HTMLCanvasElement | HTMLVideoElement, view?: Box): Pixels | null {
  const sw = 'videoWidth' in image ? image.videoWidth : image.width;
  const sh = 'videoHeight' in image ? image.videoHeight : image.height;
  const crop = view ?? { x: 0, y: 0, w: 1, h: 1 };
  if (!sw || !sh || !crop.w || !crop.h) return null;
  const canvas = document.createElement('canvas');
  canvas.height = HEIGHT;
  canvas.width = Math.round((HEIGHT * sw * crop.w) / (sh * crop.h));
  const context = canvas.getContext('2d', { willReadFrequently: true });
  if (!context) return null;
  context.imageSmoothingQuality = 'high';
  context.drawImage(
    image,
    crop.x * sw,
    crop.y * sh,
    crop.w * sw,
    crop.h * sh,
    0,
    0,
    canvas.width,
    canvas.height,
  );
  const { data, width, height } = context.getImageData(0, 0, canvas.width, canvas.height);
  canvas.width = canvas.height = 0;
  return { data, width, height };
}

/**
 * Los cuadriláteros que pueden ser la carta, el mejor primero.
 * @param around dónde se espera, en proporción de la imagen
 */
export function findQuads(image: Pixels, around: Box, max = 1): FoundQuad[] {
  const { width: w, height: h } = image;
  const g = { x: around.x * w, y: around.y * h, w: around.w * w, h: around.h * h };
  const band = g.w * BAND;
  const left = lines(image, true, g.x, g.y, g.h, band);
  const right = lines(image, true, g.x + g.w, g.y, g.h, band);
  const top = lines(image, false, g.y, g.x, g.w, band);
  const bottom = lines(image, false, g.y + g.h, g.x, g.w, band);
  const found: (FoundQuad & { rank: number })[] = [];
  for (const l of left) {
    for (const r of right) {
      if (Math.abs(l.b - r.b) > 0.09) continue;
      for (const t of top) {
        for (const b of bottom) {
          // Los lados de enfrente, casi paralelos; los de al lado, casi en ángulo recto
          if (Math.abs(t.b - b.b) > 0.09 || Math.abs((l.b + r.b + t.b + b.b) / 2) > 0.06) continue;
          const q: Quad = [cross(l, t), cross(r, t), cross(r, b), cross(l, b)];
          const wide = (distance(q[0], q[1]) + distance(q[3], q[2])) / 2;
          const tall = (distance(q[0], q[3]) + distance(q[1], q[2])) / 2;
          const shape = Math.abs(tall / wide / RATIO - 1);
          if (shape > 0.07) continue;
          const weakest = Math.min(l.score, r.score, t.score, b.score);
          const score = ((l.score + r.score + t.score + b.score) / 4 + weakest) / 2;
          // A igual borde, el mayor (el contorno, no el marco de dentro) y el de mejor forma
          const rank = score * (0.6 + 0.4 * Math.min(1.15, wide / g.w)) * (1 - shape * 2);
          found.push({ corners: q, score, rank });
        }
      }
    }
  }
  found.sort((a, b) => b.rank - a.rank);
  const out: FoundQuad[] = [];
  for (const f of found) {
    const corners = f.corners.map((p) => ({ x: p.x / w, y: p.y / h })) as Quad;
    // El siguiente tiene que ser otro de verdad, no el mismo movido un punto
    if (out.every((o) => shift(o.corners, corners) > 0.03)) {
      out.push({ corners, score: Math.min(1, f.score) });
      if (out.length >= max) break;
    }
  }
  return out;
}

/** Lo que se mueven las esquinas de uno a otro, de media, en proporción de la imagen. */
export function shift(a: Quad, b: Quad): number {
  return a.reduce((sum, p, i) => sum + distance(p, b[i]), 0) / 4;
}

/** Un recuadro recto como cuadrilátero. */
export function boxQuad(b: Box): Quad {
  return [
    { x: b.x, y: b.y },
    { x: b.x + b.w, y: b.y },
    { x: b.x + b.w, y: b.y + b.h },
    { x: b.x, y: b.y + b.h },
  ];
}

/** El recuadro recto que ocupa. */
export function quadBox(q: Quad): Box {
  const xs = q.map((p) => p.x);
  const ys = q.map((p) => p.y);
  const x = Math.min(...xs);
  const y = Math.min(...ys);
  return { x, y, w: Math.max(...xs) - x, h: Math.max(...ys) - y };
}

/**
 * Las rectas con más borde cerca de un lado. En cada punto del lado se apuntan los cambios de color
 * de la franja y cada uno vota por las rectas que pasan por él.
 */
function lines(
  { data, width: w, height: h }: Pixels,
  vertical: boolean,
  at: number,
  from: number,
  length: number,
  band: number,
): Line[] {
  const mid = from + length / 2;
  const start = Math.round(at - band);
  const size = Math.round(band * 2) + 1;
  const probes: { t: number; edges: { p: number; s: number }[] }[] = [];
  const diff = new Float32Array(size);
  for (let i = 0; i < PROBES; i++) {
    const t = from + length * (0.06 + (0.88 * i) / (PROBES - 1));
    const fixed = Math.min((vertical ? h : w) - 1, Math.max(0, Math.round(t)));
    const limit = (vertical ? w : h) - 1;
    const offset = (p: number) => {
      const c = Math.min(limit, Math.max(0, p));
      return (vertical ? fixed * w + c : c * w + fixed) * 4;
    };
    for (let j = 0; j < size; j++) {
      const p = start + j;
      const [a1, a2, b1, b2] = [offset(p + 2), offset(p + 1), offset(p - 2), offset(p - 1)];
      let s = 0;
      for (let c = 0; c < 3; c++) {
        s = Math.max(s, Math.abs(data[a1 + c] + data[a2 + c] - data[b1 + c] - data[b2 + c]) / 2);
      }
      diff[j] = s;
    }
    const edges: { p: number; s: number }[] = [];
    for (let j = 1; j < size - 1; j++) {
      if (diff[j] > FAINT && diff[j] >= diff[j - 1] && diff[j] > diff[j + 1]) {
        edges.push({ p: start + j, s: Math.min(1, diff[j] / STRONG) });
      }
    }
    probes.push({ t, edges });
  }
  const base = Math.floor(at - band - length * 0.09) - 2;
  const bins = new Float32Array(Math.ceil(2 * (at - base)) + 4);
  const best = new Float32Array(bins.length);
  const found: Line[] = [];
  for (let k = -SLOPES; k <= SLOPES; k++) {
    const b = k * SLOPE_STEP;
    bins.fill(0);
    for (const { t, edges } of probes) {
      // Cada punto del lado vota una vez por recta, con su borde más fuerte
      const touched: number[] = [];
      for (const { p, s } of edges) {
        const bin = Math.round(p - b * (t - mid) - base);
        for (let e = Math.max(0, bin - 1); e <= Math.min(bins.length - 1, bin + 1); e++) {
          if (!best[e]) touched.push(e);
          best[e] = Math.max(best[e], s);
        }
      }
      for (const e of touched) {
        bins[e] += best[e];
        best[e] = 0;
      }
    }
    for (let e = 0; e < bins.length; e++) {
      if (bins[e] > PROBES * 0.3) found.push({ a: e + base, b, mid, score: bins[e] / PROBES });
    }
  }
  found.sort((x, y) => y.score - x.score);
  const kept: Line[] = [];
  for (const f of found) {
    if (kept.every((o) => Math.abs(o.a - f.a) > 3 || Math.abs(o.b - f.b) > 0.04)) kept.push(f);
    if (kept.length >= LINES) break;
  }
  return kept;
}

/** Cruce de un lado vertical con uno horizontal. */
function cross(v: Line, h: Line): Point {
  const y = (h.a + h.b * (v.a - v.b * v.mid - h.mid)) / (1 - h.b * v.b);
  return { x: v.a + v.b * (y - v.mid), y };
}

function distance(a: Point, b: Point): number {
  return Math.hypot(a.x - b.x, a.y - b.y);
}

/** Los 8 números que llevan cada punto de {@code from} al de {@code to} (el noveno es 1). */
export function homography(from: readonly Point[], to: readonly Point[]): number[] {
  const m: number[][] = [];
  for (let i = 0; i < 4; i++) {
    const { x, y } = from[i];
    const { x: u, y: v } = to[i];
    m.push([x, y, 1, 0, 0, 0, -u * x, -u * y, u], [0, 0, 0, x, y, 1, -v * x, -v * y, v]);
  }
  for (let i = 0; i < 8; i++) {
    let pivot = i;
    for (let r = i; r < 8; r++) if (Math.abs(m[r][i]) > Math.abs(m[pivot][i])) pivot = r;
    [m[i], m[pivot]] = [m[pivot], m[i]];
    for (let r = 0; r < 8; r++) {
      if (r === i) continue;
      const f = m[r][i] / m[i][i];
      for (let k = i; k < 9; k++) m[r][k] -= f * m[i][k];
    }
  }
  return m.map((row, i) => row[8] / row[i]);
}

/**
 * Una parte de la carta enderezada.
 * @param zone parte, en proporción de la carta
 * @param width ancho en puntos del resultado
 */
export function straighten(
  photo: HTMLCanvasElement,
  quad: Quad,
  zone: Box,
  width: number,
): HTMLCanvasElement {
  const w = Math.max(1, Math.round(width));
  const h = Math.max(1, Math.round((width * zone.h * RATIO) / zone.w));
  const out = document.createElement('canvas');
  out.width = w;
  out.height = h;
  const target = out.getContext('2d');
  const source = photo.getContext('2d', { willReadFrequently: true });
  if (!target || !source || !photo.width) return out;
  const corners = quad.map((p) => ({ x: p.x * photo.width, y: p.y * photo.height }));
  const m = homography(boxQuad({ x: 0, y: 0, w: 1, h: 1 }), corners);
  const at = (u: number, v: number): Point => {
    const z = m[6] * u + m[7] * v + 1;
    return { x: (m[0] * u + m[1] * v + m[2]) / z, y: (m[3] * u + m[4] * v + m[5]) / z };
  };
  // Solo se leen los puntos que hacen falta de la foto
  const area = boxQuad(zone).map((p) => at(p.x, p.y));
  const x0 = Math.max(0, Math.floor(Math.min(...area.map((p) => p.x))) - 1);
  const y0 = Math.max(0, Math.floor(Math.min(...area.map((p) => p.y))) - 1);
  const x1 = Math.min(photo.width, Math.ceil(Math.max(...area.map((p) => p.x))) + 1);
  const y1 = Math.min(photo.height, Math.ceil(Math.max(...area.map((p) => p.y))) + 1);
  if (x1 <= x0 || y1 <= y0) return out;
  const src = source.getImageData(x0, y0, x1 - x0, y1 - y0);
  const image = target.createImageData(w, h);
  // Al reducir se promedia: con un solo punto por píxel la letra y el dibujo salen con ruido
  const n = Math.min(2, Math.max(1, Math.round((x1 - x0) / w)));
  const from = new Uint32Array(src.data.buffer);
  const to = new Uint32Array(image.data.buffer);
  const across = w * n;
  const step = zone.w / across;
  const row = new Uint32Array(w * 3);
  const count = new Uint8Array(w);
  for (let y = 0; y < h; y++) {
    row.fill(0);
    count.fill(0);
    for (let j = 0; j < n; j++) {
      const v = zone.y + (zone.h * (y + (j + 0.5) / n)) / h;
      const u = zone.x + step / 2;
      // A lo largo de un renglón los tres términos crecen siempre lo mismo
      let px = m[0] * u + m[1] * v + m[2];
      let py = m[3] * u + m[4] * v + m[5];
      let pz = m[6] * u + m[7] * v + 1;
      for (let i = 0; i < across; i++) {
        const sx = Math.floor(px / pz) - x0;
        const sy = Math.floor(py / pz) - y0;
        px += m[0] * step;
        py += m[3] * step;
        pz += m[6] * step;
        if (sx < 0 || sy < 0 || sx >= src.width || sy >= src.height) continue;
        const color = from[sy * src.width + sx];
        const x = n === 1 ? i : (i / n) | 0;
        row[x * 3] += color & 255;
        row[x * 3 + 1] += (color >> 8) & 255;
        row[x * 3 + 2] += (color >> 16) & 255;
        count[x]++;
      }
    }
    for (let x = 0; x < w; x++) {
      const c = count[x] || 1;
      to[y * w + x] =
        (255 << 24) | ((row[x * 3 + 2] / c) << 16) | ((row[x * 3 + 1] / c) << 8) | (row[x * 3] / c);
    }
  }
  target.putImageData(image, 0, 0);
  return out;
}
