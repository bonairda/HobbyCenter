import type { Call, CameraOverlay, Film } from './camera-mirror';
import { FilmSource, Said, sendFilm } from './film-sender';

/** Entrega las imágenes de la cámara a otro hilo; Safari y Firefox no la tienen así. */
interface TrackProcessor {
  new (init: { track: MediaStreamTrack; maxBufferSize?: number }): {
    readable: ReadableStream<VideoFrame>;
  };
}
const processor = () =>
  (globalThis as { MediaStreamTrackProcessor?: TrackProcessor }).MediaStreamTrackProcessor;

export interface ToThread {
  start?: {
    frames: ReadableStream<VideoFrame>;
    url: string;
    short: number;
    lines: number;
    asked: number;
    broken: string[];
  };
  overlay?: CameraOverlay;
  token?: string;
  stop?: true;
}

export interface FromThread {
  calls?: Call[];
  expired?: true;
  /** Ha acabado, y cómo ha ido. */
  how?: string;
  broken?: string[];
}

/** Lo que necesita de la página quien envía. */
export interface FilmPost {
  url: string;
  token: () => string;
  renew: () => Promise<unknown>;
  heard: (calls: Call[]) => void;
  /** El mismo envío, desde la página. */
  here: (query: string, bytes: Uint8Array<ArrayBuffer>) => Promise<Said>;
}

const LOOK_MS = 50;
/** Lo que se le deja para despedirse. */
const BYE_MS = 1_000;

const broken = new Set<string>();
let noThread = false;

/** Envía la cámara por el servidor: en su propio hilo si se puede (ADR-372). @returns cómo ha ido */
export async function shareFilm(
  film: Film,
  on: () => boolean,
  post: FilmPost,
  asked: number,
): Promise<string> {
  const Processor = processor();
  if (Processor && typeof OffscreenCanvas !== 'undefined' && !noThread) {
    const how = await inThread(new Processor({ track: film.track, maxBufferSize: 1 }).readable);
    if (how !== null) return how;
    noThread = true;
  }
  return 'page, ' + (await sendFilm(fromVideo(film), on, post.here, asked, broken));

  /** null si el hilo no arranca. */
  function inThread(frames: ReadableStream<VideoFrame>): Promise<string | null> {
    return new Promise((done) => {
      const worker = new Worker(new URL('./film.worker', import.meta.url), { type: 'module' });
      const tell = (message: ToThread, move: Transferable[] = []) =>
        worker.postMessage(message, move);
      let bye: ReturnType<typeof setTimeout> | undefined;
      const end = (how: string | null) => {
        clearInterval(look);
        clearTimeout(bye);
        worker.terminate();
        done(how);
      };
      worker.onerror = () => end(null);
      worker.onmessage = ({ data }: MessageEvent<FromThread>) => {
        if (data.calls) post.heard(data.calls);
        if (data.expired) void post.renew().finally(() => tell({ token: post.token() }));
        data.broken?.forEach((name) => broken.add(name));
        if (data.how !== undefined) end(data.how);
      };
      let sent = '';
      const overlay = () => {
        const now = film.overlay();
        const text = JSON.stringify(now);
        if (text !== sent) tell({ overlay: now });
        sent = text;
      };
      overlay();
      tell({ token: post.token() });
      const { short, lines } = film;
      tell({ start: { frames, url: post.url, short, lines, asked, broken: [...broken] } }, [
        frames,
      ]);
      const look = setInterval(() => {
        if (on()) return overlay();
        tell({ stop: true });
        bye ??= setTimeout(() => end('stopped'), BYE_MS);
      }, LOOK_MS);
    });
  }
}

/** Lo que se ve en la página, imagen a imagen. */
function fromVideo(film: Film): FilmSource {
  const { short, lines, overlay } = film;
  return {
    short,
    lines,
    overlay,
    next: async () => {
      await nextPicture(film.picture());
      const video = film.picture();
      return (
        video && {
          image: video,
          width: video.videoWidth,
          height: video.videoHeight,
          at: performance.now(),
        }
      );
    },
  };
}

/** La siguiente imagen de la cámara; o un momento, si no hay. */
function nextPicture(video: HTMLVideoElement | null): Promise<unknown> {
  return new Promise((done) => {
    setTimeout(done, 200);
    if (video?.requestVideoFrameCallback) video.requestVideoFrameCallback(done);
    else if (video) requestAnimationFrame(done);
  });
}
