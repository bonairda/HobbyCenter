import { signal } from '@angular/core';
import type { CameraOverlay, Film, LiveCamera } from './camera-mirror';
import { uuid } from './uuid';

/**
 * El vídeo de la cámara por el servidor, para cuando los dos dispositivos no se pueden conectar directamente
 * (ADR-366): comprimido, a trozos y sin esperar a que llegue el anterior. Las imágenes sueltas pesan unas diez
 * veces más y cada una espera la ida y vuelta de la anterior.
 */

const FPS = 30;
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
/** Sin nada nuevo en este tiempo, el móvil ya no envía. */
const GONE_MS = 5_000;

const enum Kind {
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

const HEAD = 13;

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

/** Junta lo que va llegando, cortado por cualquier sitio, y da las piezas completas. */
export class Unpacker {
  private rest = new Uint8Array(0);

  add(bytes: Uint8Array): Piece[] {
    const all = new Uint8Array(this.rest.length + bytes.length);
    all.set(this.rest);
    all.set(bytes, this.rest.length);
    const view = new DataView(all.buffer);
    const out: Piece[] = [];
    let i = 0;
    while (all.length - i >= HEAD) {
      const end = i + HEAD + view.getUint32(i);
      if (end > all.length) break;
      out.push({
        kind: view.getUint8(i + 4),
        at: view.getFloat64(i + 5),
        data: all.slice(i + HEAD, end),
      });
      i = end;
    }
    this.rest = all.slice(i);
    return out;
  }
}

/**
 * Cuándo enseñar cada imagen para que vayan seguidas aunque lleguen a golpes: con el retraso justo para lo que
 * se retrasa la red, que se ajusta solo.
 */
export class Pacer {
  private base = Infinity;
  private delay = 100;
  private last = 0;

  /** @returns a qué hora de aquí toca la que allí se hizo a las {@code at} */
  when(at: number, now: number): number {
    // Los dos relojes no van exactamente igual
    this.base = Math.min(this.base + 0.05, now - at);
    const late = now - at - this.base;
    this.delay = Math.max(this.delay * 0.998, Math.min(800, late + 30), 60);
    this.last = Math.max(this.last, at + this.base + this.delay);
    return this.last;
  }
}

const text = (value: unknown) => new TextEncoder().encode(JSON.stringify(value));
const read = <T>(data: Uint8Array) => JSON.parse(new TextDecoder().decode(data)) as T;

/** Múltiplo de 16: los chips de vídeo de algunos móviles no admiten otra cosa. */
const round16 = (n: number) => Math.max(160, Math.round(n / 16) * 16);

/** Los que han dicho que sí y luego han fallado. */
const broken = new Set<string>();
const named = (c: VideoEncoderConfig) => `${c.codec} ${c.hardwareAcceleration ?? 'any'}`;

/** H.264 con el nivel que pide ese tamaño: el 3.1 llega a 1280×720. */
const h264For = (width: number, height: number) =>
  (width * height) / 256 > 3600 ? 'avc1.42e028' : 'avc1.42e01f';

async function encoding(
  width: number,
  height: number,
  bitrate: number,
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
  film: Film,
  on: () => boolean,
  post: (
    query: string,
    bytes: Uint8Array<ArrayBuffer>,
  ) => Promise<{ wanted: boolean; key: boolean; lines?: number } | null>,
  lines = 0,
): Promise<string> {
  const canvas = document.createElement('canvas');
  const context = canvas.getContext('2d', { alpha: false });
  const size = () => {
    const video = film.picture();
    if (!video) return null;
    const { crop } = film.overlay();
    const [w, h] = [crop.w * video.videoWidth, crop.h * video.videoHeight];
    // Sin pedir nada, lo mismo que se enviaría directamente si es menos
    const short = lines || Math.min(SHORT, (film.lines * Math.min(w, h)) / film.short);
    const scale = Math.min(1, short / Math.min(w, h));
    return { w: round16(w * scale), h: round16(h * scale) };
  };
  const top = () => most(lines || SHORT);
  const first = size();
  if (!first) return 'no picture';
  let config = await encoding(first.w, first.h, top() * 0.6);
  if (!config || !context) return 'none';
  const name = named(config);
  const started = performance.now();
  let shot = 0;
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
    const to = size();
    lines = before;
    if (!to) return;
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
  const shoot = () => {
    const now = performance.now();
    const video = film.picture();
    if (!video || encoder.state !== 'configured') return;
    // Un poco antes de tiempo también vale: si no, se saltaría una de cada dos
    if (now - lastAt < 1000 / FPS - 9) return;
    if (batches.reduce((sum, b) => sum + b.frames, 0) >= BACKLOG || encoder.encodeQueueSize > 2) {
      skipped++;
      return;
    }
    lastAt = now;
    const to = size()!;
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
    const { crop, ratio, mark, phone } = film.overlay();
    const [vw, vh] = [video.videoWidth, video.videoHeight];
    context.drawImage(
      video,
      crop.x * vw,
      crop.y * vh,
      crop.w * vw,
      crop.h * vh,
      0,
      0,
      canvas.width,
      canvas.height,
    );
    const frame = new VideoFrame(canvas, { timestamp: Math.round(now * 1000) });
    const keyFrame = wantKey && now - keyAt > KEY_MS;
    if (keyFrame) {
      wantKey = false;
      keyAt = now;
      overlay = '';
    }
    encoder.encode(frame, { keyFrame });
    shot++;
    frame.close();
    // Ya va recortado: allí se enseña entero, con el contorno encima
    const shown = JSON.stringify({ crop: { x: 0, y: 0, w: 1, h: 1 }, ratio, mark, phone });
    if (shown !== overlay && batches.length) {
      overlay = shown;
      const data = new TextEncoder().encode(shown);
      batches[batches.length - 1].parts.push(pack({ kind: Kind.Overlay, at: now, data }));
    }
  };

  // No falla ni da nada: tampoco vale
  const silent = () => {
    if (made || shot < 3 || performance.now() - started < SILENT_S * 1000) return;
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
      await nextPicture(film.picture());
      if (!over && on()) shoot();
    }
  } finally {
    timers.forEach(clearInterval);
    if (encoder.state !== 'closed') encoder.close();
  }
  const seconds = (performance.now() - started) / 1000;
  return `${name}, ${Math.round(made / seconds)} fps, ${Math.round(seconds)} s ${problem}`;
}

/** La siguiente imagen de la cámara; o un momento, si no hay. */
function nextPicture(video: HTMLVideoElement | null): Promise<unknown> {
  return new Promise((done) => {
    setTimeout(done, 200);
    if (video?.requestVideoFrameCallback) video.requestVideoFrameCallback(done);
    else if (video) requestAnimationFrame(done);
  });
}

export const canPlayFilm = () => typeof VideoDecoder !== 'undefined';

/** Enseña el vídeo que llega. {@code live}, con la primera imagen; su promesa acaba cuando deja de llegar. */
export async function playFilm(
  response: Response,
  stop: AbortController,
  live: (camera: LiveCamera, ended: Promise<void>) => void,
): Promise<void> {
  if (!response.ok || !response.body) return;
  const canvas = document.createElement('canvas');
  const context = canvas.getContext('2d', { alpha: false })!;
  const overlay = signal<CameraOverlay | null>(null);
  const health = signal('');
  const pacer = new Pacer();
  const unpacker = new Unpacker();
  const reader = response.body.getReader();
  let end: () => void = () => undefined;
  const ended = new Promise<void>((r) => (end = r));
  let seen = false;
  let codec = '';
  let frames = 0;
  let bytes = 0;

  const decoder = new VideoDecoder({
    output: (frame) => {
      if (canvas.width !== frame.displayWidth || canvas.height !== frame.displayHeight) {
        canvas.width = frame.displayWidth;
        canvas.height = frame.displayHeight;
      }
      context.drawImage(frame, 0, 0);
      frame.close();
      frames++;
      if (seen || stop.signal.aborted) return;
      seen = true;
      live({ stream: canvas.captureStream(), overlay, health }, ended);
    },
    error: () => stop.abort(),
  });
  const play = ({ kind, at, data }: Piece) => {
    if (stop.signal.aborted || decoder.state === 'closed') return;
    if (kind === Kind.Config) {
      const next = read<{ codec: string }>(data).codec;
      if (next === codec) return;
      codec = next;
      decoder.configure({ codec, optimizeForLatency: true });
    } else if (kind === Kind.Overlay) {
      overlay.set(read<CameraOverlay>(data));
    } else if (decoder.state === 'configured') {
      const type = kind === Kind.Key ? 'key' : 'delta';
      decoder.decode(new EncodedVideoChunk({ type, timestamp: at * 1000, data }));
    }
  };

  let gone = setTimeout(() => stop.abort(), GONE_MS * 2);
  const check = setInterval(() => {
    const name = /^avc/.test(codec) ? 'H264' : codec.toUpperCase();
    const rate = Math.round((bytes * 8) / 1000);
    const size = `${canvas.width}×${canvas.height}`;
    health.set(`${frames} fps · ${name} · ${rate} kb/s · server · ${size}`);
    frames = bytes = 0;
  }, 1000);
  const hidden = () => {
    if (document.hidden) stop.abort();
  };
  document.addEventListener('visibilitychange', hidden);
  try {
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      clearTimeout(gone);
      gone = setTimeout(() => stop.abort(), GONE_MS);
      bytes += value.length;
      const now = performance.now();
      for (const piece of unpacker.add(value)) {
        setTimeout(() => play(piece), pacer.when(piece.at, now) - now);
      }
    }
  } finally {
    clearTimeout(gone);
    clearInterval(check);
    document.removeEventListener('visibilitychange', hidden);
    stop.abort();
    if (decoder.state !== 'closed') decoder.close();
    end();
  }
}
