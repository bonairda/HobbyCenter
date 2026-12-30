import { signal } from '@angular/core';
import type { CameraOverlay, LiveCamera } from './camera-mirror';
import { HEAD, Kind, Piece } from './film-sender';

/**
 * El vídeo de la cámara por el servidor, para cuando los dos dispositivos no se pueden conectar directamente
 * (ADR-366): comprimido, a trozos y sin esperar a que llegue el anterior. Las imágenes sueltas pesan unas diez
 * veces más y cada una espera la ida y vuelta de la anterior.
 */

/** Sin nada nuevo en este tiempo, el móvil ya no envía. */
const GONE_MS = 5_000;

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

const read = <T>(data: Uint8Array) => JSON.parse(new TextDecoder().decode(data)) as T;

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
    const camera = overlay()?.camera;
    health.set(
      `${frames} fps · ${name} · ${rate} kb/s · server · ${size}` +
        (camera ? ` · camera ${camera} fps` : ''),
    );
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
