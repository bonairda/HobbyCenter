import { computed, inject, Injectable, Signal, signal } from '@angular/core';
import { AuthService } from '../../core/auth/auth.service';
import { Box } from './barcode';
import { uuid } from './uuid';

// Sin pasar por el service worker: quien mira se queda esperando la siguiente imagen
const HOST = '/api/v1/me/scan-camera';
const STREAM = HOST + '/stream';
const BYPASS = 'ngsw-bypass=true';
/** Unas quince imágenes por segundo, si la red da para ello: la siguiente sale al llegar la anterior. */
const EVERY_MS = 66;
/** Sin imagen nueva en este tiempo, la cámara se ha cerrado. */
const GONE_MS = 4_000;
const RETRY_MS = 3_000;
const TRIES = 5;
/** Lo que tardan, como mucho, en saberse las direcciones propias y en conectarse los dos dispositivos. */
const GATHER_MS = 1_500;
const CONNECT_MS = 10_000;
/** Si no se conectan a la primera, se vuelve a probar: la red del móvil puede estar despertando. */
const CALL_AGAIN_MS = 5_000;
const CALLS = 3;
const OVERLAY_MS = 50;
const MAX_BITRATE = 3_000_000;

/** Qué parte de la imagen se ve en el móvil, con qué forma, y el contorno de la carta en ella. */
export interface CameraOverlay {
  crop: Box;
  ratio: number;
  mark: { corners: readonly { x: number; y: number }[]; good: boolean } | null;
}

export interface LiveCamera {
  stream: MediaStream;
  overlay: Signal<CameraOverlay | null>;
}

/** Lo que ve la otra cámara: vídeo o la dirección de una imagen suelta. */
export type CameraPicture = LiveCamera | string;

/** La cámara de aquí, en vídeo. */
export interface Film {
  track: MediaStreamTrack;
  /** Cuántas veces más pequeña se envía. */
  scale: number;
  overlay: () => CameraOverlay;
}

/** Una pantalla de escanear que espera la cámara (ADR-364). */
export interface CameraVisit {
  id: string;
  hobby: string;
  section: string | null;
}

/** Una pantalla que pide el vídeo, o la respuesta del móvil. */
interface Call {
  id: string;
  sdp: string;
}

interface Watch {
  watching: boolean;
  visit?: CameraVisit | null;
  calls?: Call[];
}

const wait = (ms: number) => new Promise<void>((r) => setTimeout(r, ms));

/**
 * La cámara del móvil, en otra pantalla de la misma cuenta (ADR-359). El móvil solo envía mientras
 * alguien mira, y lo dice; nada se guarda en ningún sitio. Empieza con imágenes sueltas que pasan por el
 * servidor y, en cuanto los dos se conectan directamente, sigue en vídeo (ADR-362). Si no pueden, se queda
 * en las imágenes.
 */
@Injectable({ providedIn: 'root' })
export class CameraMirror {
  private readonly auth = inject(AuthService);
  private readonly posting = signal(false);
  private readonly screens = signal<readonly RTCPeerConnection[]>([]);
  /** Se está viendo en otra pantalla. */
  readonly sending = computed(() => this.posting() || this.screens().length > 0);
  /** No se conectan directamente: se ven imágenes sueltas. */
  readonly slow = signal(false);
  /** Se ha dicho que no, hasta volver a abrir la app. */
  private refused = false;
  private busy = false;
  /** Han vuelto a mirar mientras se terminaba de enviar. */
  private again = false;
  private film: Film | null = null;

  /** La pantalla de escanear que espera ahora esta cámara. */
  async waiting(): Promise<CameraVisit | null> {
    const status = await this.ask(HOST + '?' + BYPASS);
    return (status?.watching && status.visit) || null;
  }

  refuse(): void {
    this.refused = true;
    this.posting.set(false);
    this.hangUp();
  }

  /** La cámara se ha apagado. */
  hangUp(): void {
    this.screens().forEach((pc) => pc.close());
    this.screens.set([]);
    this.film?.track.stop();
    this.film = null;
  }

  /** Envía lo que da {@code frame} mientras alguien mira y la cámara siga {@code on}; en vídeo, {@code film}. */
  async send(
    on: () => boolean,
    frame: () => Promise<Blob | null>,
    film?: () => Film | null,
  ): Promise<void> {
    if (this.refused) return;
    if (this.busy) {
      this.again = true;
      return;
    }
    this.busy = true;
    this.again = false;
    try {
      let watching = (await this.ask(HOST + '?' + BYPASS))?.watching;
      let failed = 0;
      while (watching && on() && !this.refused) {
        const started = performance.now();
        const body = await frame();
        if (body) {
          const answer = await this.ask(STREAM + '?' + BYPASS, {
            method: 'PUT',
            headers: { 'Content-Type': 'image/jpeg' },
            body,
          });
          failed = answer === null ? failed + 1 : 0;
          if (answer === null && failed < TRIES) await wait(RETRY_MS);
          else watching = answer?.watching;
          for (const call of answer?.calls ?? []) {
            if (film) void this.pickUp(call, on, film).catch(() => undefined);
          }
        }
        this.posting.set(!!watching && !this.refused && failed === 0);
        await wait(Math.max(body ? 20 : 500, EVERY_MS - (performance.now() - started)));
      }
    } finally {
      this.busy = false;
      this.posting.set(false);
    }
    if (this.again && on()) await this.send(on, frame, film);
  }

  /** Contesta a una pantalla y le envía el vídeo hasta que deje de mirar. */
  private async pickUp(call: Call, on: () => boolean, film: () => Film | null): Promise<void> {
    if (typeof RTCPeerConnection === 'undefined') return;
    const pc = new RTCPeerConnection();
    const close = () => {
      pc.close();
      this.screens.update((all) => all.filter((p) => p !== pc));
      if (this.screens().length) return;
      this.film?.track.stop();
      this.film = null;
    };
    this.screens.update((all) => [...all, pc]);
    pc.ondatachannel = ({ channel }) => {
      let sent = '';
      const timer = setInterval(() => {
        if (!this.film || channel.readyState !== 'open') return;
        const now = JSON.stringify(this.film.overlay());
        if (now !== sent) channel.send((sent = now));
      }, OVERLAY_MS);
      channel.onclose = () => {
        clearInterval(timer);
        close();
      };
    };
    pc.onconnectionstatechange = () => {
      if (pc.connectionState === 'failed' || pc.connectionState === 'closed') close();
    };
    try {
      await pc.setRemoteDescription({ type: 'offer', sdp: call.sdp });
      const live = (this.film ??= film());
      if (!live) return close();
      live.track.contentHint = 'motion';
      const sender = pc.addTrack(live.track);
      await pc.setLocalDescription();
      await gathered(pc);
      const parameters = sender.getParameters();
      for (const e of parameters.encodings) {
        e.maxBitrate = MAX_BITRATE;
        e.scaleResolutionDownBy = live.scale;
      }
      await sender.setParameters(parameters).catch(() => undefined);
      // Mientras tanto se ha apagado la cámara o se ha dicho que no
      if (!on() || this.refused) return close();
      const sent = await this.post(HOST + '/answer', {
        id: call.id,
        sdp: pc.localDescription!.sdp,
      });
      if (!sent.ok) return close();
    } catch (e) {
      close();
      throw e;
    }
    setTimeout(() => {
      if (pc.connectionState !== 'connected') close();
    }, CONNECT_MS);
  }

  /**
   * Mira la cámara del otro dispositivo, o null si no hay. Con {@code where}, el móvil enlazado abre la suya
   * en ese hobby y ese juego (ADR-364). @returns para dejar de mirar
   */
  watch(
    shown: (picture: CameraPicture | null) => void,
    where?: Omit<CameraVisit, 'id'>,
  ): () => void {
    const visit = new URLSearchParams();
    if (where) {
      visit.set('visit', uuid());
      visit.set('hobby', where.hobby);
      if (where.section) visit.set('section', where.section);
    }
    const stop = new AbortController();
    let gone: ReturnType<typeof setTimeout> | undefined;
    let before: string | null = null;
    const show = (picture: Blob | LiveCamera | null) => {
      const old = before;
      before = picture instanceof Blob ? URL.createObjectURL(picture) : null;
      shown(before ?? (picture as LiveCamera | null));
      // La anterior, cuando ya no está en pantalla
      if (old) setTimeout(() => URL.revokeObjectURL(old), 1000);
    };
    /** Acaba cuando deja de verse el vídeo. */
    let video: Promise<void> | null = null;
    const run = async () => {
      let seen = '0';
      let called = false;
      let failed = 0;
      while (!stop.signal.aborted) {
        if (video) {
          await video;
          video = null;
          called = false;
          if (stop.signal.aborted) return;
          show(null);
        }
        if (document.hidden) {
          await wait(500);
          continue;
        }
        try {
          const response = await this.fetch(`${STREAM}?seen=${seen}&${BYPASS}&${visit}`, {
            signal: stop.signal,
          });
          if (response.status === 200) {
            seen = response.headers.get('X-Frame') ?? '0';
            const image = await response.blob();
            if (stop.signal.aborted) return;
            if (video) continue;
            clearTimeout(gone);
            gone = setTimeout(() => {
              called = false;
              if (!video) show(null);
            }, GONE_MS);
            show(image);
            if (!called) {
              called = true;
              void this.call(stop.signal, (live, ended) => {
                clearTimeout(gone);
                failed = 0;
                this.slow.set(false);
                video = ended;
                show(live);
              }).then((worked) => {
                if (worked || stop.signal.aborted) return;
                if (++failed < CALLS) setTimeout(() => (called = false), CALL_AGAIN_MS);
                else this.slow.set(true);
              });
            }
          } else if (response.status !== 204) {
            await wait(RETRY_MS);
          }
        } catch {
          if (!stop.signal.aborted) await wait(RETRY_MS);
        }
      }
    };
    void run();
    return () => {
      stop.abort();
      this.slow.set(false);
      clearTimeout(gone);
      show(null);
    };
  }

  /**
   * Pide el vídeo directamente al móvil. {@code live}, cuando ya se ve. Resuelve al acabar: si ha llegado a
   * verse.
   */
  private call(
    stop: AbortSignal,
    live: (camera: LiveCamera, ended: Promise<void>) => void,
  ): Promise<boolean> {
    if (typeof RTCPeerConnection === 'undefined') return Promise.resolve(false);
    const pc = new RTCPeerConnection();
    const overlay = signal<CameraOverlay | null>(null);
    let seen = false;
    let over = false;
    let end: () => void = () => undefined;
    const ended = new Promise<void>((r) => (end = r));
    const hidden = () => {
      if (document.hidden) close();
    };
    const close = () => {
      if (over) return;
      over = true;
      document.removeEventListener('visibilitychange', hidden);
      stop.removeEventListener('abort', close);
      pc.close();
      end();
    };
    stop.addEventListener('abort', close);
    document.addEventListener('visibilitychange', hidden);
    pc.onconnectionstatechange = () => {
      if (['failed', 'closed', 'disconnected'].includes(pc.connectionState)) close();
    };
    pc.ontrack = ({ track, receiver }) => {
      // Lo que se ve es lo que hay: sin guardar fotogramas por si la red falla
      if ('jitterBufferTarget' in receiver) receiver.jitterBufferTarget = 0;
      track.onunmute = () => {
        if (over || seen) return;
        seen = true;
        live({ stream: new MediaStream([track]), overlay }, ended);
      };
    };
    const connect = async () => {
      pc.addTransceiver('video', { direction: 'recvonly' });
      // Se cierra al momento cuando el móvil cuelga: por la conexión sola se tarda segundos en saber
      const channel = pc.createDataChannel('on');
      channel.onclose = close;
      channel.onmessage = (e) => overlay.set(JSON.parse(e.data as string) as CameraOverlay);
      await pc.setLocalDescription();
      await gathered(pc);
      const response = await this.post(
        STREAM + '/call',
        { id: uuid(), sdp: pc.localDescription!.sdp },
        stop,
      );
      if (response.status !== 200) return close();
      const answer = (await response.json()) as Call;
      await pc.setRemoteDescription({ type: 'answer', sdp: answer.sdp });
      setTimeout(() => {
        if (pc.connectionState !== 'connected') close();
      }, CONNECT_MS);
    };
    void connect().catch(close);
    return ended.then(() => seen);
  }

  /** ¿Mira alguien? null si no se ha podido preguntar. */
  private async ask(url: string, init: RequestInit = {}): Promise<Watch | null> {
    try {
      const response = await this.fetch(url, init);
      return response.ok ? ((await response.json()) as Watch) : null;
    } catch {
      return null;
    }
  }

  private post(url: string, call: Call, signal?: AbortSignal): Promise<Response> {
    return this.fetch(url + '?' + BYPASS, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(call),
      signal,
    });
  }

  private async fetch(url: string, init: RequestInit): Promise<Response> {
    const go = () =>
      fetch(url, {
        ...init,
        headers: { ...init.headers, Authorization: `Bearer ${this.auth.accessToken() ?? ''}` },
      });
    const response = await go();
    return response.status === 401 && (await this.auth.refresh()) ? go() : response;
  }
}

/** Ya se sabe por dónde se puede llegar a este dispositivo (sin preguntar a ningún servidor de fuera). */
function gathered(pc: RTCPeerConnection): Promise<unknown> {
  if (pc.iceGatheringState === 'complete') return Promise.resolve();
  return Promise.race([
    wait(GATHER_MS),
    new Promise((r) =>
      pc.addEventListener('icegatheringstatechange', () => {
        if (pc.iceGatheringState === 'complete') r(null);
      }),
    ),
  ]);
}
