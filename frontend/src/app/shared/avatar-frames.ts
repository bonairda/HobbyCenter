/**
 * Marcos de la foto que dan los logros (ADR-314). Cada uno es un aro (un fondo CSS) y unos adornos
 * repartidos por él; se dibuja detrás de la foto, así que solo se ve lo que sobresale. Las medidas,
 * con la foto de radio 50. El código es el de `achievements.frame`.
 */
interface Mark {
  /** Trazado alrededor del origen, con «arriba» hacia fuera. */
  d: string;
  fill: string;
  stroke?: string;
  /** Ángulos en los que va (0 = arriba, en el sentido del reloj). */
  at: number[];
  /** Tamaño en cada ángulo, si no es siempre el mismo. */
  scale?: number[];
  /** Distancia al centro (por defecto, en medio del aro). */
  r?: number;
  /** Giro sobre sí mismo (los pétalos de una flor). */
  turn?: number;
}

interface FrameArt {
  ring: string;
  marks?: Mark[];
}

export interface FrameShape {
  d: string;
  fill: string;
  stroke?: string;
  transform: string;
}

export interface AvatarFrame {
  ring: string;
  shapes: FrameShape[];
}

const every = (n: number, from = 0) => Array.from({ length: n }, (_, i) => from + (360 / n) * i);
const metal = (...c: string[]) => `conic-gradient(from 210deg, ${[...c, ...c, c[0]].join(', ')})`;
const circle = (r: number) => `M${-r} 0a${r} ${r} 0 1 0 ${2 * r} 0a${r} ${r} 0 1 0 ${-2 * r} 0`;
const box = (w: number, h: number) => `M${-w / 2} ${-h / 2}h${w}v${h}h${-w}z`;
const star = (r: number) =>
  'M' +
  Array.from({ length: 10 }, (_, i) => {
    const a = (Math.PI / 5) * i;
    const q = i % 2 ? r * 0.45 : r;
    return `${(Math.sin(a) * q).toFixed(2)} ${(-Math.cos(a) * q).toFixed(2)}`;
  }).join('L') +
  'z';
const LEAF = 'M0 7C-6 2-5-5 0-10C5-5 6 2 0 7z';
const FLAME = 'M-6 4C-8-3-2-5-2-14C4-10 8-3 6 4z';
const PETAL = 'M0 0C-5-3-4-9 0-8C4-9 5-3 0 0z';

const ART: Record<string, FrameArt> = {
  BRONZE: { ring: metal('#7a4a22', '#d9975b', '#a4632f', '#f0c08d') },
  SILVER: {
    ring: metal('#7d8794', '#f4f7fa', '#a5afbb', '#dfe5eb'),
    marks: [{ d: 'M0-7L5 0L0 7L-5 0z', fill: '#eef2f6', stroke: '#7d8794', at: [0, 90, 180, 270] }],
  },
  GOLD: {
    ring: metal('#a8740a', '#ffe9a3', '#d9a21b', '#fff6d0'),
    marks: [
      {
        d: 'M-15 6L-18-9L-8-2L0-14L8-2L18-9L15 6z',
        fill: '#f6c431',
        stroke: '#8f6208',
        at: [0],
        r: 57,
      },
      { d: circle(2.6), fill: '#d6334c', at: [0], r: 56 },
      { d: circle(3.2), fill: '#ffe48a', stroke: '#8f6208', at: [120, 180, 240] },
    ],
  },
  LAUREL: {
    ring: 'linear-gradient(#5f8f3b, #2f6b2f)',
    marks: [
      { d: LEAF, fill: '#7cb342', stroke: '#2f6b2f', at: [35, 58, 81, 104, 127, 150] },
      { d: LEAF, fill: '#7cb342', stroke: '#2f6b2f', at: [-35, -58, -81, -104, -127, -150] },
      { d: circle(3), fill: '#e0b33a', at: [180, 172, 188], r: 57 },
    ],
  },
  STARS: {
    ring: 'linear-gradient(#27337a, #5b3fa8)',
    marks: [
      {
        d: star(10),
        fill: '#ffd54a',
        stroke: '#8a5d00',
        at: [-56, -28, 0, 28, 56],
        scale: [0.7, 0.85, 1.1, 0.85, 0.7],
        r: 55,
      },
    ],
  },
  CHAT: {
    ring: 'linear-gradient(135deg, #1fa2ff, #12d8b0)',
    marks: [
      {
        d: 'M-13-8Q-13-12-9-12H9Q13-12 13-8V2Q13 6 9 6H2L-5 13V6H-9Q-13 6-13 2z',
        fill: '#fff',
        stroke: '#1287c9',
        at: [45],
        r: 55,
      },
      { d: circle(2.1), fill: '#1287c9', at: [38.5, 45, 51.5], r: 57 },
    ],
  },
  FLAME: {
    ring: 'linear-gradient(#ffb300, #e53919)',
    marks: [
      {
        d: FLAME,
        fill: '#e53919',
        at: every(14),
        scale: [1.25, 1, 1.15, 0.9, 0.8, 0.7, 0.6, 0.55, 0.6, 0.7, 0.8, 0.9, 1.15, 1],
      },
      {
        d: FLAME,
        fill: '#ffc93c',
        at: every(14, 9),
        scale: [0.7, 0.75, 0.65, 0.5, 0.45, 0.4, 0.35, 0.35, 0.4, 0.45, 0.5, 0.65, 0.75, 0.7],
      },
    ],
  },
  PRISM: {
    ring: 'conic-gradient(#ff5f6d, #ffc371, #f9f871, #5ee7a0, #4facfe, #a66bff, #ff5f6d)',
    marks: [
      {
        d: 'M0-11L2.4-2.4L11 0L2.4 2.4L0 11L-2.4 2.4L-11 0L-2.4-2.4z',
        fill: '#fff',
        at: [45, 225],
      },
    ],
  },
  PIXEL: {
    ring: '#1d2b53',
    marks: [
      { d: box(9, 9), fill: '#00e436', at: every(12) },
      { d: box(9, 9), fill: '#ff2f7d', at: every(12, 15) },
    ],
  },
  SAKURA: {
    ring: 'linear-gradient(#ffd0de, #f48fb1)',
    marks: [
      ...[0, 72, 144, 216, 288].map((turn) => ({
        d: PETAL,
        fill: '#ff9fc0',
        stroke: '#d6507f',
        at: [-48, 20, 62, 150, 205],
        scale: [1.35, 0.9, 1.2, 1, 1.3],
        turn,
      })),
      { d: circle(1.8), fill: '#ffe082', at: [-48, 20, 62, 150, 205] },
    ],
  },
  ARCANE: {
    ring: 'conic-gradient(#4a148c, #b388ff, #311b92, #ea80fc, #4a148c)',
    marks: [
      { d: 'M0-13L6 0L0 9L-6 0z', fill: '#e1bee7', stroke: '#4a148c', at: every(4) },
      { d: circle(2.6), fill: '#fff59d', at: every(4, 45) },
    ],
  },
  BRICKS: {
    ring: 'conic-gradient(#d32f2f 0 25%, #fbc02d 0 50%, #1976d2 0 75%, #388e3c 0)',
    marks: [
      { d: box(8, 7), fill: '#d32f2f', at: [11, 34, 56, 79], r: 58 },
      { d: box(8, 7), fill: '#fbc02d', at: [101, 124, 146, 169], r: 58 },
      { d: box(8, 7), fill: '#1976d2', at: [191, 214, 236, 259], r: 58 },
      { d: box(8, 7), fill: '#388e3c', at: [281, 304, 326, 349], r: 58 },
    ],
  },
  PAPER: {
    ring: 'repeating-conic-gradient(#fff8e1 0 5deg, #d7b98a 5deg 6deg)',
    marks: [{ d: 'M-6-12H6V12L0 6L-6 12z', fill: '#b3261e', stroke: '#6d120d', at: [38], r: 54 }],
  },
  FILM: {
    ring: '#17181c',
    marks: [
      { d: circle(6.5), fill: '#17181c', at: every(24), r: 55 },
      { d: box(4.5, 5), fill: '#f1f1f1', at: every(24), r: 55.5 },
    ],
  },
  BRUSH: {
    ring: 'conic-gradient(#ff7043, #ffca28, #66bb6a, #29b6f6, #ab47bc, #ff7043)',
    marks: [
      { d: circle(7), fill: '#ff7043', at: [12, 130], scale: [1.1, 0.6] },
      { d: circle(7), fill: '#ffca28', at: [70, 175], scale: [0.8, 1] },
      { d: circle(7), fill: '#66bb6a', at: [100, 235], scale: [1.1, 0.7] },
      { d: circle(7), fill: '#29b6f6', at: [265, 40], scale: [1.1, 0.55] },
      { d: circle(7), fill: '#ab47bc', at: [320, 210], scale: [0.95, 0.5] },
    ],
  },
  VINYL: {
    ring: 'conic-gradient(#111, #555 8%, #111 16% 50%, #555 58%, #111 66%)',
    marks: [
      { d: circle(60), fill: 'none', stroke: '#666', at: [0], r: 0 },
      { d: circle(55), fill: 'none', stroke: '#444', at: [0], r: 0 },
      { d: box(4, 13), fill: '#e53935', at: [45], r: 57 },
    ],
  },
  COMIC: {
    ring: '#ffd600',
    marks: [
      { d: 'M-9 4L0-12L9 4z', fill: '#ffd600', stroke: '#111', at: every(18) },
      { d: circle(54), fill: '#ffd600', at: [0], r: 0 },
    ],
  },
  DICE: {
    ring: 'linear-gradient(#c62828, #8e1c1c)',
    marks: [
      { d: box(17, 17), fill: '#fff', stroke: '#8e1c1c', at: [-35, 145], r: 54 },
      { d: circle(1.9), fill: '#222', at: [-35, -40, -30, 145], r: 54 },
      { d: circle(1.9), fill: '#222', at: [-35, 140, 150], r: 59 },
      { d: circle(1.9), fill: '#222', at: [-35, 140, 150], r: 49.5 },
    ],
  },
};

const drawn = new Map<string, AvatarFrame>();

/** El marco listo para pintar; null si no hay, o si es uno que esta versión no conoce. */
export function avatarFrame(code: string | null | undefined): AvatarFrame | null {
  const art = code ? ART[code] : undefined;
  if (!code || !art) return null;
  let frame = drawn.get(code);
  if (!frame) {
    const shapes = (art.marks ?? []).flatMap((m) =>
      m.at.map((a, i) => ({
        d: m.d,
        fill: m.fill,
        stroke: m.stroke,
        transform: `rotate(${a}) translate(0 ${-(m.r ?? 54)}) rotate(${m.turn ?? 0}) scale(${m.scale?.[i] ?? 1})`,
      })),
    );
    drawn.set(code, (frame = { ring: art.ring, shapes }));
  }
  return frame;
}
