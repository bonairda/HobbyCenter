import type { CameraOverlay } from './camera-mirror';
import { uuid } from './uuid';

/**
 * Lo que comprime la cámara y lo envía (ADR-366). Sin nada de Angular ni de la página: va en su propio hilo
 * (`film.worker.ts`, ADR-372) o, donde no se puede, en el de la página.
 */

/** Una imagen de la cámara. */
export interface Shot {
  image: CanvasImageSource;
  width: number;
  height: number;
  /** Cuándo se hizo, en milisegundos. */
  at: number;
  close?: () => void;
}

export interface FilmSource {
  /** La siguiente imagen; null si de momento no hay. */
  next: () => Promise<Shot | null>;
  overlay: () => CameraOverlay;
  /** Lado corto de la cámara, y el que se envía si nadie pide otro. */
  short: number;
  lines: number;
}

/** Lo que contesta el servidor a cada envío; null si no ha llegado. */
export type Said = { wanted: boolean; key: boolean; lines?: number } | null;

const FPS = 30;

/** Las que da la cámara, sin altibajos: al empezar salen menos, y no es por la luz. */
export const steady = (before: number | undefined, now: number) =>
  Math.round((before ?? FPS) * 0.6 + now * 0.4);

/** Lado corto de lo que se envía si nadie pide otro (ADR-371). */
const SHORT = 480;
const MIN_BITRATE = 200_000;
/** Bits por segundo, como mucho, según el lado corto; se empieza a algo más de la mitad. */
const most = (short: number) =>
  short > 720 ? 4_000_000 : short > 480 ? 2_500_000 : short > 360 ? 1_500_000 : 700_000;
/** Envíos a la vez, y cada cuánto sale lo que haya. */
const IN_FLIGHT = 4;
const SEND_MS = 60;
/** Imágenes sin salir: con más, no se comprimen nuevas y se baja la calidad. */
const BACKLOG = 6;
const CHECK_MS = 2_000;
const KEY_MS = 1_000;
const TRIES = 5;
/** Sin que el codificador dé una sola imagen en este tiempo, se prueba con otro. */
const SILENT_S = 3;
export const enum Kind {
  Config,
  Key,
  Delta,
  Overlay,
}

export interface Piece {
  kind: number;
  /** En milisegundos, según el reloj del móvil. */
  at: number;
  data: Uint8Array<ArrayBuffer>;
}

export const HEAD = 13;

/** Cada pieza: su tamaño (4 bytes), qué es (1), cuándo (8) y el contenido. */
export function pack({ kind, at, data }: Piece): Uint8Array<ArrayBuffer> {
  const out = new Uint8Array(HEAD + data.length);
  const view = new DataView(out.buffer);
  view.setUint32(0, data.length);
  view.setUint8(4, kind);
  view.setFloat64(5, at);
  out.set(data, HEAD);
  return out;
}

const text = (value: unknown) => new TextEncoder().encode(JSON.stringify(value));
/** Múltiplo de 16: los chips de vídeo de algunos móviles no admiten otra cosa. */
const round16 = (n: number) => Math.max(160, Math.round(n / 16) * 16);

const named = (c: VideoEncoderConfig) => `${c.codec} ${c.hardwareAcceleration ?? 'any'}`;

/** H.264 con el nivel que pide ese tamaño: el 3.1 llega a 1280×720. */
const h264For = (width: number, height: number) =>
  (width * height) / 256 > 3600 ? 'avc1.42e028' : 'avc1.42e01f';

async function encoding(
  width: number,
  height: number,
  bitrate: number,
  broken: Set<string>,
): Promise<VideoEncoderConfig | null> {
  if (typeof VideoEncoder === 'undefined') return null;
  const base = {
    width,
    height,
    bitrate,
    framerate: FPS,
    latencyMode: 'realtime' as const,
  };
  const h264 = { ...base, codec: h264For(width, height), avc: { format: 'annexb' as const } };
  // Con chip, si lo hay: el procesador ya lee la carta
  const options: VideoEncoderConfig[] = [
    { ...h264, hardwareAcceleration: 'prefer-hardware' },
    { ...base, codec: 'vp8' },
    h264,
  ];
  for (const option of options) {
    if (broken.has(named(option))) continue;
    const ok = await VideoEncoder.isConfigSupported(option).catch(() => null);
    if (ok?.supported) return option;
  }
  return null;
}

/**
 * Envía lo que se ve en la cámara mientras {@code on} y alguien mire. {@code post} da null si no ha llegado.
 * Acaba al dejar de mirar, si falla varias veces o si este móvil no sabe comprimir vídeo.
 * @returns cómo ha ido; «none», si no sabe: no sirve volver a probar
 */
export async function sendFilm(
  film: FilmSource,
  on: () => boolean,
  post: (query: string, bytes: Uint8Array<ArrayBuffer>) => Promise<Said>,
  lines = 0,
  /** Los que han dicho que sí y luego han fallado: se apuntan aquí y no se vuelven a usar. */
  broken = new Set<string>(),
): Promise<string> {
  const canvas = surface();
  const context = canvas.getContext('2d', { alpha: false }) as CanvasRenderingContext2D | null;
  const size = ({ width, height }: { width: number; height: number }) => {
    const { crop } = film.overlay();
    const [w, h] = [crop.w * width, crop.h * height];
    // Sin pedir nada, lo mismo que se enviaría directamente si es menos
    const short = lines || Math.min(SHORT, (film.lines * Math.min(w, h)) / film.short);
    const scale = Math.min(1, short / Math.min(w, h));
    return { w: round16(w * scale), h: round16(h * scale) };
  };
  const top = () => most(lines || SHORT);
  let shot = await film.next();
  for (let i = 0; !shot && i < 10 && on(); i++) shot = await film.next();
  if (!shot) return 'no picture';
  /** Lo que mide la cámara. */
  let real = { width: shot.width, height: shot.height };
  shot.close?.();
  const first = size(real);
  let config = await encoding(first.w, first.h, top() * 0.6, broken);
  if (!config || !context) return 'none';
  const name = named(config);
  const started = performance.now();
  let shots = 0;
  let made = 0;
  let problem = '';

  let id = uuid();
  let n = 0;
  let over = false;
  let wantKey = true;
  let keyAt = -Infinity;
  let flying = 0;
  let failed = 0;
  let pausedUntil = 0;
  let skipped = 0;
  let calm = 0;
  let overlay = '';
  /** Lo que va encima, hasta que salga la siguiente imagen. */
  let above: Uint8Array<ArrayBuffer> | null = null;
  let batches: { key: boolean; frames: number; parts: Uint8Array<ArrayBuffer>[] }[] = [];

  const encoder = new VideoEncoder({
    output: (chunk) => {
      const data = new Uint8Array(chunk.byteLength);
      chunk.copyTo(data);
      const key = chunk.type === 'key';
      const at = chunk.timestamp / 1000;
      if (key) {
        const about = pack({ kind: Kind.Config, at, data: text({ codec: config!.codec }) });
        batches.push({ key, frames: 0, parts: [about] });
      } else if (!batches.length) {
        batches.push({ key, frames: 0, parts: [] });
      }
      const batch = batches[batches.length - 1];
      batch.parts.push(pack({ kind: key ? Kind.Key : Kind.Delta, at, data }));
      if (above) batch.parts.push(above);
      above = null;
      batch.frames++;
      made++;
    },
    error: (e) => {
      // La próxima vez, con otro
      broken.add(name);
      problem = e.message;
      over = true;
    },
  });
  encoder.configure(config);
  canvas.width = config.width;
  canvas.height = config.height;

  /** Otra resolución, si este móvil puede con ella. */
  let asked = lines;
  const ask = async (next: number) => {
    asked = next;
    const before = lines;
    lines = next;
    const to = size(real);
    lines = before;
    const codec = config!.codec === 'vp8' ? 'vp8' : h264For(to.w, to.h);
    const trial = { ...config!, codec, width: to.w, height: to.h, bitrate: most(next || SHORT) };
    const ok = await VideoEncoder.isConfigSupported(trial).catch(() => null);
    if (ok?.supported && asked === next) lines = next;
  };

  const restart = () => {
    id = uuid();
    n = 0;
    batches = [];
    wantKey = true;
    keyAt = -Infinity;
  };
  const flush = () => {
    if (performance.now() < pausedUntil) return;
    while (flying < IN_FLIGHT && batches.length) {
      const batch = batches.shift()!;
      const bytes = new Uint8Array(batch.parts.reduce((sum, p) => sum + p.length, 0));
      let i = 0;
      for (const part of batch.parts) {
        bytes.set(part, i);
        i += part.length;
      }
      const mine = id;
      flying++;
      void post(`film=${id}&n=${n++}&key=${batch.key}`, bytes).then((said) => {
        flying--;
        if (said) {
          failed = 0;
          if (!said.wanted) over = true;
          if (said.key && mine === id) wantKey = true;
          if (said.lines !== undefined && said.lines !== asked) void ask(said.lines);
        } else if (mine === id) {
          // Falta un trozo: se empieza otra vez desde una imagen completa
          if (++failed >= TRIES) {
            problem = 'not sent';
            over = true;
          }
          pausedUntil = performance.now() + 500 * failed;
          restart();
        }
      });
    }
  };
  const tune = () => {
    calm = skipped > 2 ? 0 : calm + 1;
    const now = config!.bitrate!;
    const next =
      skipped > 2
        ? Math.max(MIN_BITRATE, now * 0.6)
        : calm >= 4
          ? Math.min(top(), now * 1.3)
          : Math.min(top(), now);
    skipped = 0;
    if (next === now || encoder.state !== 'configured') return;
    calm = 0;
    encoder.configure((config = { ...config!, bitrate: Math.round(next) }));
  };

  let lastAt = -Infinity;
  const shoot = ({ image, width, height, at }: Shot) => {
    if (encoder.state !== 'configured') return;
    // Un poco antes de tiempo también vale: si no, se saltaría una de cada dos
    if (at - lastAt < 1000 / FPS - 9) return;
    if (batches.reduce((sum, b) => sum + b.frames, 0) >= BACKLOG || encoder.encodeQueueSize > 2) {
      skipped++;
      return;
    }
    lastAt = at;
    real = { width, height };
    const to = size(real);
    if (to.w !== canvas.width || to.h !== canvas.height) {
      // Se ha girado el móvil, o se ha pedido otra resolución
      const bigger = to.w * to.h > canvas.width * canvas.height * 1.2;
      canvas.width = to.w;
      canvas.height = to.h;
      const codec = config!.codec === 'vp8' ? 'vp8' : h264For(to.w, to.h);
      const bitrate = Math.round(bigger ? top() * 0.6 : Math.min(top(), config!.bitrate!));
      encoder.configure((config = { ...config!, codec, bitrate, width: to.w, height: to.h }));
      wantKey = true;
      keyAt = -Infinity;
    }
    const { crop, ...rest } = film.overlay();
    context.drawImage(
      image,
      crop.x * width,
      crop.y * height,
      crop.w * width,
      crop.h * height,
      0,
      0,
      canvas.width,
      canvas.height,
    );
    const frame = new VideoFrame(canvas, { timestamp: Math.round(at * 1000) });
    const now = performance.now();
    const keyFrame = wantKey && now - keyAt > KEY_MS;
    if (keyFrame) {
      wantKey = false;
      keyAt = now;
      overlay = '';
    }
    encoder.encode(frame, { keyFrame });
    shots++;
    frame.close();
    // Ya va recortado: allí se enseña entero, con el contorno encima
    const shown = JSON.stringify({ crop: { x: 0, y: 0, w: 1, h: 1 }, ...rest });
    if (shown !== overlay) {
      overlay = shown;
      const data = new TextEncoder().encode(shown);
      above = pack({ kind: Kind.Overlay, at, data });
    }
  };

  // No falla ni da nada: tampoco vale
  const silent = () => {
    if (made || shots < 3 || performance.now() - started < SILENT_S * 1000) return;
    broken.add(name);
    problem = 'silent';
    over = true;
  };
  const timers = [
    setInterval(flush, SEND_MS),
    setInterval(tune, CHECK_MS),
    setInterval(silent, 500),
  ];
  try {
    while (!over && on()) {
      const shot = await film.next();
      if (shot && !over && on()) shoot(shot);
      // La cámara tiene pocas: sin devolverla, se para
      shot?.close?.();
    }
  } finally {
    timers.forEach(clearInterval);
    if (encoder.state !== 'closed') encoder.close();
  }
  const seconds = (performance.now() - started) / 1000;
  return `${name}, ${Math.round(made / seconds)} fps, ${Math.round(seconds)} s ${problem}`;
}

const surface = () =>
  typeof OffscreenCanvas === 'undefined'
    ? document.createElement('canvas')
    : new OffscreenCanvas(16, 16);
