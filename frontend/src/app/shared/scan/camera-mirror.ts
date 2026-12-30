import { computed, effect, inject, Injectable, Signal, signal } from '@angular/core';
import { AuthService } from '../../core/auth/auth.service';
import { Box } from './barcode';
import { canPlayFilm, playFilm } from './camera-film';
import { CameraLook } from './camera-look';
import { steady } from './film-sender';
import { shareFilm } from './film-thread';
import { allowLocalNetwork, LocalNetwork } from './local-network';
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
const CALL_LATER_MS = 20_000;
const OVERLAY_MS = 50;
/** Con la cámara encendida se pregunta cada tanto si alguien mira: el aviso del servidor puede perderse. */
const ASK_MS = 4_000;
/** Bits por segundo, como mucho, según el lado corto (ADR-371). */
const bitrate = (lines: number) => (lines > 720 ? 8_000_000 : lines > 360 ? 3_000_000 : 1_000_000);
/** Lo justo para que los altibajos de la red no se noten: sin margen, cada imagen sale cuando llega. */
const SMOOTH_MS = 80;
const CHECK_MS = 1_000;
const NOTE_MS = 8_000;
/** Sin una imagen nueva en estas comprobaciones, el móvil ya no envía aunque no lo haya dicho. */
const FROZEN = 3;

/** Qué parte de la imagen se ve en el móvil, con qué forma, y el contorno de la carta en ella. */
export interface CameraOverlay {
  crop: Box;
  ratio: number;
  mark: { corners: readonly { x: number; y: number }[]; good: boolean } | null;
  /** Lo que frena al móvil, según él: «cpu», «bandwidth»… */
  limit?: string;
  /** Imágenes por segundo que da la cámara: con poca luz, muchas menos (ADR-372). */
  camera?: number;
  /** Allí está puesto confirmar cada carta (ADR-377). */
  confirm?: boolean;
  /** Por el servidor: por qué el móvil no se puede conectar directamente, si lo sabe (ADR-368). */
  phone?: LocalNetwork;
}

export interface LiveCamera {
  stream: MediaStream;
  overlay: Signal<CameraOverlay | null>;
  /** Cómo va, para saber qué falla: «28 fps · H264». */
  health: Signal<string>;
}

/** Lo que ve la otra cámara: vídeo o la dirección de una imagen suelta. */
export type CameraPicture = LiveCamera | string;

/** ¿Hay que preguntar por todas las cartas, y no solo por las dudosas? */
export function asksAll(picture: CameraPicture | null): boolean {
  return !!picture && typeof picture === 'object' && !!picture.overlay()?.confirm;
}

/** La cámara de aquí, en vídeo. */
export interface Film {
  track: MediaStreamTrack;
  /** Donde se está viendo, si se ve. */
  picture: () => HTMLVideoElement | null;
  /** Lado corto de la cámara, y el que se envía si nadie pide otro. */
  short: number;
  lines: number;
  overlay: () => CameraOverlay;
}

/** Una pantalla de escanear que espera la cámara (ADR-364). */
export interface CameraVisit {
  id: string;
  hobby: string;
  section: string | null;
}

/** Una pantalla que pide el vídeo, o la respuesta del móvil. */
export interface Call {
  id: string;
  sdp: string;
}

interface Watch {
  watching: boolean;
  visit?: CameraVisit | null;
  calls?: Call[];
  film?: boolean;
  key?: boolean;
  lines?: number;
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
  /** Lo mismo, sin los cortes de un momento. */
  readonly watched = signal(false);
  /** No se conectan directamente: se ven imágenes sueltas. */
  readonly slow = signal(false);
  /** Se ha dicho que no, hasta volver a abrir la app. */
  private refused = false;
  private busy = false;
  /** Alguien acaba de empezar a mirar: no se espera a la siguiente pregunta. */
  private hurry: () => void = () => undefined;
  private film: Film | null = null;
  private network: LocalNetwork = 'granted';
  /** Lo último que se apuntó de por qué no se conectan. */
  private why = '';
  private readonly look = inject(CameraLook);
  /** Las conexiones que se miran ahora: a cada una se le dice la resolución que se quiere. */
  private readonly asking = new Set<(lines: number) => void>();
  /** Este móvil no sabe comprimir vídeo: se queda en las imágenes. */
  private noFilm = false;
  /** Las veces que se mira desde aquí mismo, y cuándo se dejó: esas no son otra pantalla (ADR-377). */
  private here = 0;
  private leftAt = -ASK_MS;

  constructor() {
    effect((stop) => {
      if (this.sending()) return this.watched.set(true);
      const timer = setTimeout(() => this.watched.set(false), GONE_MS);
      stop(() => clearTimeout(timer));
    });
    effect(() => {
      const lines = this.look.lines();
      this.asking.forEach((ask) => ask(lines));
    });
    // En segundo plano el móvil corta la cámara: en la otra pantalla se quedaría la última imagen
    document.addEventListener('visibilitychange', () => {
      if (document.hidden) this.hangUp();
    });
  }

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
    if (this.busy) return this.hurry();
    this.busy = true;
    try {
      while (on() && !this.refused) {
        // El servidor aún cuenta unos segundos la pantalla que se acaba de dejar de mirar
        const own = this.here ? ASK_MS : this.leftAt + ASK_MS - performance.now();
        if (own > 0) {
          await wait(own);
          continue;
        }
        if (!document.hidden) await this.show(on, frame, film);
        if (!on() || this.refused) return;
        await Promise.race([wait(ASK_MS), new Promise<void>((r) => (this.hurry = r))]);
      }
    } finally {
      this.busy = false;
      this.posting.set(false);
    }
  }

  /** Mientras alguien mira: imágenes sueltas y, si lo piden, vídeo por el servidor (ADR-366). */
  private async show(
    on: () => boolean,
    frame: () => Promise<Blob | null>,
    film?: () => Film | null,
  ): Promise<void> {
    try {
      let watching = (await this.ask(HOST + '?' + BYPASS))?.watching;
      let failed = 0;
      const answerCalls = (calls: Call[] = []) => {
        for (const call of calls) if (film) void this.pickUp(call, on, film).catch(() => undefined);
      };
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
          answerCalls(answer?.calls);
          const live = answer?.film && !this.noFilm && film?.();
          if (live) {
            this.posting.set(true);
            const url = `${STREAM}/film?${BYPASS}`;
            const how = await shareFilm(
              { ...live, overlay: () => ({ ...live.overlay(), phone: this.network }) },
              () => on() && !this.refused && !document.hidden,
              {
                url,
                token: () => this.auth.accessToken() ?? '',
                renew: () => this.auth.refresh(),
                heard: answerCalls,
                here: async (query, bytes) => {
                  const said = await this.ask(`${url}&${query}`, {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/octet-stream' },
                    body: bytes,
                  });
                  answerCalls(said?.calls);
                  return said && { wanted: !!said.film, key: !!said.key, lines: said.lines ?? 0 };
                },
              },
              answer?.lines ?? 0,
            ).finally(() => live.track.stop());
            this.noFilm = how.endsWith('none');
            this.tell('phone', `server ${how}`);
          }
        }
        this.posting.set(!!watching && !this.refused && failed === 0);
        await wait(Math.max(body ? 20 : 500, EVERY_MS - (performance.now() - started)));
      }
    } finally {
      this.posting.set(false);
    }
  }

  /** Contesta a una pantalla y le envía el vídeo hasta que deje de mirar. */
  private async pickUp(call: Call, on: () => boolean, film: () => Film | null): Promise<void> {
    if (typeof RTCPeerConnection === 'undefined') return;
    // Sin este permiso, Android 17 no deja salir nada hacia el ordenador
    this.network = await allowLocalNetwork();
    if (!on() || this.refused) return;
    const pc = new RTCPeerConnection();
    const started = performance.now();
    const close = () => {
      pc.close();
      this.screens.update((all) => all.filter((p) => p !== pc));
      if (this.screens().length) return;
      this.film?.track.stop();
      this.film = null;
    };
    this.screens.update((all) => [...all, pc]);
    let limit = '';
    let camera: number | undefined;
    /** Lo que pide quien mira; 0, lo de siempre. */
    let wanted = 0;
    let sender: RTCRtpSender | null = null;
    const adjust = async () => {
      if (!sender || !this.film) return;
      const lines = wanted || this.film.lines;
      const parameters = sender.getParameters();
      // Si algo no da para más, menos nitidez antes que ir a saltos
      parameters.degradationPreference = 'maintain-framerate';
      for (const e of parameters.encodings) {
        e.maxBitrate = bitrate(lines);
        e.scaleResolutionDownBy = Math.max(1, this.film.short / lines);
      }
      await sender.setParameters(parameters).catch(() => undefined);
    };
    pc.ondatachannel = ({ channel }) => {
      let sent = '';
      channel.onmessage = (e) => {
        wanted = Number((JSON.parse(e.data as string) as { lines?: number }).lines) || 0;
        void adjust();
      };
      const timer = setInterval(() => {
        if (!this.film || channel.readyState !== 'open') return;
        const now = JSON.stringify({ ...this.film.overlay(), limit, camera });
        if (now !== sent) channel.send((sent = now));
      }, OVERLAY_MS);
      channel.onclose = () => {
        clearInterval(timer);
        clearInterval(check);
        close();
      };
      const check = setInterval(
        () =>
          void pc.getStats().then((all) =>
            all.forEach(
              (s: { type: string; qualityLimitationReason?: string; framesPerSecond?: number }) => {
                if (s.type === 'outbound-rtp') limit = s.qualityLimitationReason ?? '';
                if (s.type === 'media-source' && s.framesPerSecond)
                  camera = steady(camera, s.framesPerSecond);
              },
            ),
          ),
        CHECK_MS,
      );
    };
    const notDirect = () => {
      const why = `not direct, ${pc.iceConnectionState}, network ${this.network}`;
      // Se prueba cada poco: basta con apuntarlo una vez
      if (why !== this.why) this.tell('phone', (this.why = why));
      close();
    };
    pc.onconnectionstatechange = () => {
      if (pc.connectionState === 'connected') {
        this.why = '';
        this.tell('phone', `direct in ${Math.round(performance.now() - started)} ms`);
      }
      if (pc.connectionState === 'failed') notDirect();
    };
    try {
      await pc.setRemoteDescription({ type: 'offer', sdp: sharpFromStart(call.sdp) });
      const live = (this.film ??= film());
      if (!live) return close();
      live.track.contentHint = 'motion';
      sender = pc.addTrack(live.track);
      await pc.setLocalDescription();
      await gathered(pc);
      await adjust();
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
      if (pc.connectionState === 'new' || pc.connectionState === 'connecting') notDirect();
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
    /** Cómo se ha visto: a los pocos segundos, que ya va estable, y al acabar. */
    const note = (by: string, live: LiveCamera, ended: Promise<void>) => {
      const started = performance.now();
      const timer = setTimeout(() => this.tell('computer', `${by} ${live.health()}`), NOTE_MS);
      void ended.then(() => {
        clearTimeout(timer);
        const seconds = Math.round((performance.now() - started) / 1000);
        this.tell('computer', `${by} ended after ${seconds} s`);
      });
    };
    let gone: ReturnType<typeof setTimeout> | undefined;
    let before: string | null = null;
    let shows = false;
    const show = (picture: Blob | LiveCamera | null) => {
      const old = before;
      before = picture instanceof Blob ? URL.createObjectURL(picture) : null;
      shows = !!picture;
      shown(before ?? (picture as LiveCamera | null));
      // La anterior, cuando ya no está en pantalla
      if (old) setTimeout(() => URL.revokeObjectURL(old), 1000);
    };
    /** Acaba cuando deja de verse el vídeo. */
    let video: Promise<void> | null = null;
    /** El que pasa por el servidor: sobra en cuanto se conectan directamente. */
    let film: AbortController | null = null;
    /** La espera de la siguiente imagen suelta: con vídeo sobra, y retrasaba saber que se ha cortado. */
    let poll = new AbortController();
    stop.signal.addEventListener('abort', () => {
      film?.abort();
      poll.abort();
    });
    let calling = false;
    let failed = 0;
    let again: ReturnType<typeof setTimeout> | undefined;
    /**
     * Mejor que imágenes sueltas: el vídeo por el servidor y, si se consigue, el directo. Este se sigue
     * probando: en el móvil se puede tardar en dar el permiso, o acabar de volver a la wifi (ADR-368).
     */
    const better = () => {
      clearTimeout(again);
      if (stop.signal.aborted || !shows) return;
      if (canPlayFilm() && !video && (!film || film.signal.aborted)) {
        const mine = (film = new AbortController());
        void this.fetch(`${STREAM}/film?${BYPASS}`, { signal: mine.signal })
          .then((r) =>
            playFilm(r, mine, (live, ended) => {
              if (mine.signal.aborted) return;
              clearTimeout(gone);
              this.slow.set(false);
              video = ended;
              poll.abort();
              show(live);
              note('server', live, ended);
              const ask = (lines: number) =>
                void this.fetch(`${STREAM}/film/quality?lines=${lines}&${BYPASS}`, {
                  method: 'POST',
                }).catch(() => undefined);
              ask(this.look.lines());
              this.asking.add(ask);
              void ended.then(() => this.asking.delete(ask));
            }),
          )
          .catch(() => undefined)
          .finally(() => mine.abort());
      }
      if (calling) return;
      calling = true;
      void this.call(stop.signal, (live, ended) => {
        clearTimeout(gone);
        failed = 0;
        this.slow.set(false);
        video = ended;
        poll.abort();
        show(live);
        film?.abort();
        note('direct', live, ended);
      }).then((worked) => {
        calling = false;
        if (worked || stop.signal.aborted) return;
        failed++;
        if (failed >= CALLS && !video) this.slow.set(true);
        again = setTimeout(better, failed < CALLS ? CALL_AGAIN_MS : CALL_LATER_MS);
      });
    };
    const run = async () => {
      let seen = '0';
      let called = false;
      while (!stop.signal.aborted) {
        if (video) {
          const now: Promise<void> = video;
          await now;
          // Entre tanto ha podido pasar del servidor a la conexión directa
          if (video !== now) continue;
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
          poll = new AbortController();
          const response = await this.fetch(`${STREAM}?seen=${seen}&${BYPASS}&${visit}`, {
            signal: poll.signal,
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
              better();
            }
          } else if (response.status !== 204) {
            await wait(RETRY_MS);
          }
        } catch {
          if (!stop.signal.aborted && !video) await wait(RETRY_MS);
        }
      }
    };
    void run();
    this.here++;
    return () => {
      if (stop.signal.aborted) return;
      this.here--;
      this.leftAt = performance.now();
      stop.abort();
      this.slow.set(false);
      clearTimeout(gone);
      clearTimeout(again);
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
    const health = signal('');
    let check: ReturnType<typeof setInterval> | undefined;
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
      clearInterval(check);
      pc.close();
      end();
    };
    stop.addEventListener('abort', close);
    document.addEventListener('visibilitychange', hidden);
    pc.onconnectionstatechange = () => {
      if (['failed', 'closed', 'disconnected'].includes(pc.connectionState)) close();
    };
    pc.ontrack = ({ track, receiver }) => {
      if ('jitterBufferTarget' in receiver) receiver.jitterBufferTarget = SMOOTH_MS;
      track.onunmute = () => {
        if (over || seen) return;
        seen = true;
        live({ stream: new MediaStream([track]), overlay, health }, ended);
        let frames = -1;
        let still = 0;
        check = setInterval(async () => {
          const now = await received(pc);
          still = now.frames === frames ? still + 1 : 0;
          frames = now.frames;
          if (still >= FROZEN) return close();
          const { limit, camera } = overlay() ?? {};
          health.set(
            [
              now.fps + ' fps',
              now.codec,
              now.size,
              limit !== 'none' && limit,
              camera && `camera ${camera} fps`,
            ]
              .filter(Boolean)
              .join(' · '),
          );
        }, CHECK_MS);
      };
    };
    const connect = async () => {
      preferHardware(pc.addTransceiver('video', { direction: 'recvonly' }));
      // Se cierra al momento cuando el móvil cuelga: por la conexión sola se tarda segundos en saber
      const channel = pc.createDataChannel('on');
      channel.onclose = close;
      const ask = (lines: number) => {
        if (channel.readyState === 'open') channel.send(JSON.stringify({ lines }));
      };
      channel.onopen = () => ask(this.look.lines());
      this.asking.add(ask);
      void ended.then(() => this.asking.delete(ask));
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

  /** Lo apunta el servidor: sin esto no hay manera de saber qué ha pasado en un móvil (ADR-368). */
  private tell(from: 'phone' | 'computer', text: string): void {
    const about =
      from === 'phone' ? ` (network ${this.network}, web ${build()})` : ` (web ${build()})`;
    void this.post(HOST + '/report', { from, text: plain(text + about) }).catch(() => undefined);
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

  private post(url: string, body: object, signal?: AbortSignal): Promise<Response> {
    return this.fetch(url + '?' + BYPASS, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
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

/** Qué versión de la web es: el móvil puede tener abierta la anterior. */
const build = () =>
  /main-(\w+)/.exec(
    document.querySelector<HTMLScriptElement>('script[src*="main-"]')?.src ?? '',
  )?.[1] ?? 'dev';

const plain = (text: string) => text.replace(/[^\w .,:/()-]/g, '-').slice(0, 200);

/**
 * Sin esto se empieza a 300 kbit/s: una imagen diminuta que crece a saltos durante más de diez segundos. Si la
 * red no da para tanto, baja sola.
 */
export function sharpFromStart(sdp: string): string {
  return sdp.replace(
    /^a=fmtp:\d+ .*packetization-mode.*$/gm,
    (line) => line.trimEnd() + ';x-google-start-bitrate=2000',
  );
}

/** H.264 lo codifica un chip en casi todos los móviles; los demás, a menudo, el procesador que lee la carta. */
function preferHardware(video: RTCRtpTransceiver): void {
  const codecs = RTCRtpReceiver.getCapabilities('video')?.codecs;
  if (!codecs || !video.setCodecPreferences) return;
  const first = (c: { mimeType: string }) => (c.mimeType === 'video/H264' ? 0 : 1);
  video.setCodecPreferences([...codecs].sort((a, b) => first(a) - first(b)));
}

async function received(
  pc: RTCPeerConnection,
): Promise<{ frames: number; fps: number; codec: string; size: string }> {
  const all = await pc.getStats();
  let out = { frames: 0, fps: 0, codec: '', size: '' };
  all.forEach(
    (s: {
      type: string;
      framesDecoded?: number;
      framesPerSecond?: number;
      frameWidth?: number;
      frameHeight?: number;
      codecId?: string;
    }) => {
      if (s.type !== 'inbound-rtp') return;
      const codec = (all.get(s.codecId ?? '') as { mimeType?: string } | undefined)?.mimeType;
      out = {
        frames: s.framesDecoded ?? 0,
        fps: Math.round(s.framesPerSecond ?? 0),
        codec: codec?.replace('video/', '') ?? '',
        size: s.frameWidth ? `${s.frameWidth}×${s.frameHeight}` : '',
      };
    },
  );
  return out;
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
