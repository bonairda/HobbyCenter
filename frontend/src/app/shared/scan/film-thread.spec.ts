import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Film } from './camera-mirror';
import { FilmPost, FromThread, shareFilm, ToThread } from './film-thread';

describe('El vídeo por el servidor, en su propio hilo (ADR-372)', () => {
  let thread: FakeThread;
  class FakeThread {
    heard: ToThread[] = [];
    closed = false;
    onmessage: ((e: { data: FromThread }) => void) | null = null;
    onerror: (() => void) | null = null;
    constructor() {
      // eslint-disable-next-line @typescript-eslint/no-this-alias
      thread = this;
    }
    postMessage = (message: ToThread) => this.heard.push(message);
    terminate = () => (this.closed = true);
    say = (data: FromThread) => this.onmessage?.({ data });
  }
  const overlay = { crop: { x: 0, y: 0, w: 1, h: 1 }, ratio: 0.75, mark: null };
  let film: Film;
  let post: FilmPost;
  let token: string;

  beforeEach(() => {
    vi.useFakeTimers();
    vi.stubGlobal('Worker', FakeThread);
    vi.stubGlobal(
      'OffscreenCanvas',
      class {
        getContext = () => null;
      },
    );
    vi.stubGlobal(
      'MediaStreamTrackProcessor',
      class {
        readable = 'frames';
      },
    );
    token = 'one';
    film = {
      track: {} as MediaStreamTrack,
      picture: () => null,
      short: 1440,
      lines: 720,
      overlay: () => overlay,
    };
    post = {
      url: '/film?x',
      token: () => token,
      renew: async () => (token = 'two'),
      heard: vi.fn(),
      here: async () => null,
    };
  });
  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
  });

  it('le da la cámara, y solo lo que cambia de lo que va encima', async () => {
    const sent = shareFilm(film, () => true, post, 0);
    expect(thread.heard.map((m) => Object.keys(m)[0])).toEqual(['overlay', 'token', 'start']);
    expect(thread.heard[2].start).toMatchObject({ frames: 'frames', short: 1440, lines: 720 });
    await vi.advanceTimersByTimeAsync(500);
    expect(thread.heard).toHaveLength(3);
    film.overlay = () => ({ ...overlay, ratio: 1 });
    await vi.advanceTimersByTimeAsync(100);
    expect(thread.heard.slice(3)).toEqual([{ overlay: { ...overlay, ratio: 1 } }]);
    thread.say({ how: 'bien', broken: ['vp8 any'] });
    await expect(sent).resolves.toBe('bien');
    expect(thread.closed).toBe(true);

    // Un códec que ha fallado no se vuelve a usar en el siguiente
    void shareFilm(film, () => true, post, 0);
    expect(thread.heard[2].start?.broken).toEqual(['vp8 any']);
    thread.say({ how: '' });
  });

  it('renueva la sesión caducada y pasa las pantallas que piden conectarse', async () => {
    const sent = shareFilm(film, () => true, post, 0);
    thread.say({ expired: true });
    await vi.advanceTimersByTimeAsync(1);
    expect(thread.heard.at(-1)).toEqual({ token: 'two' });
    thread.say({ calls: [{ id: 'a', sdp: 'v=0' }] });
    expect(post.heard).toHaveBeenCalledWith([{ id: 'a', sdp: 'v=0' }]);
    thread.say({ how: 'bien' });
    await sent;
  });

  it('al apagar la cámara se cierra, aunque el hilo no conteste', async () => {
    let on = true;
    const sent = shareFilm(film, () => on, post, 0);
    on = false;
    await vi.advanceTimersByTimeAsync(100);
    expect(thread.heard.at(-1)).toEqual({ stop: true });
    await vi.advanceTimersByTimeAsync(1_000);
    await expect(sent).resolves.toBe('stopped');
    expect(thread.closed).toBe(true);
  });

  it('si el hilo no arranca, lo envía la página', async () => {
    let on = true;
    const sent = shareFilm(film, () => on, post, 0);
    thread.onerror?.();
    on = false;
    await vi.advanceTimersByTimeAsync(5_000);
    await expect(sent).resolves.toMatch(/^page, /);
    expect(thread.closed).toBe(true);
  });
});
