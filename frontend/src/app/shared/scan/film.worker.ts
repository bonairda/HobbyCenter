import type { CameraOverlay } from './camera-mirror';
import { FilmSource, Said, sendFilm, steady } from './film-sender';
import type { FromThread, ToThread } from './film-thread';

/**
 * El vídeo por el servidor, en su propio hilo (ADR-372): la cámara entrega aquí cada imagen sin pasar por la
 * página, y buscar la carta ya no la hace esperar.
 */
const tell = (message: FromThread) => (self as unknown as Worker).postMessage(message);

let overlay: CameraOverlay;
let token = '';
let wanted = true;
let renewed: ((token: string) => void) | null = null;
let renewing: Promise<string> | null = null;

addEventListener('message', ({ data }: MessageEvent<ToThread>) => {
  if (data.overlay) overlay = data.overlay;
  if (data.token !== undefined) {
    token = data.token;
    renewed?.(token);
  }
  if (data.stop) wanted = false;
  if (data.start) void run(data.start);
});

/** La sesión ha caducado: la renueva la página, una vez aunque fallen varios envíos a la vez. */
const renew = () =>
  (renewing ??= new Promise<string>((r) => (renewed = r)).finally(
    () => (renewing = renewed = null),
  ));

async function run({ frames, url, short, lines, asked, broken }: NonNullable<ToThread['start']>) {
  const reader = frames.getReader();
  let count = 0;
  let camera: number | undefined;
  // La primera cuenta no vale: la cámara acaba de empezar
  let since = performance.now() + 500;
  const next: FilmSource['next'] = async () => {
    const { value, done } = await reader.read();
    if (done) {
      wanted = false;
      return null;
    }
    count++;
    const time = performance.now() - since;
    if (time >= 1000) {
      camera = steady(camera, (count * 1000) / time);
    }
    if (time >= 1000 || time < 0) count = 0;
    if (time >= 1000) since = performance.now();
    return {
      image: value,
      width: value.displayWidth,
      height: value.displayHeight,
      at: value.timestamp / 1000,
      close: () => value.close(),
    };
  };
  const send = (query: string, bytes: Uint8Array<ArrayBuffer>) =>
    fetch(`${url}&${query}`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/octet-stream',
        Authorization: `Bearer ${token}`,
      },
      body: bytes,
    });
  const post = async (query: string, bytes: Uint8Array<ArrayBuffer>): Promise<Said> => {
    try {
      let response = await send(query, bytes);
      if (response.status === 401) {
        if (!renewing) tell({ expired: true });
        await renew();
        response = await send(query, bytes);
      }
      if (!response.ok) return null;
      const said = await response.json();
      if (said.calls?.length) tell({ calls: said.calls });
      return { wanted: !!said.film, key: !!said.key, lines: said.lines ?? 0 };
    } catch {
      return null;
    }
  };
  const bad = new Set(broken);
  const film = { next, overlay: () => ({ ...overlay, camera }), short, lines };
  const how = await sendFilm(film, () => wanted, post, asked, bad).catch((e) => `failed: ${e}`);
  tell({ how, broken: [...bad] });
}
