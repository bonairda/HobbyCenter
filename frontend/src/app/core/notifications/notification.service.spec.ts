import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { countMyUnreadNotifications } from '../../api/fn/notification-controller/count-my-unread-notifications';
import { commonProviders, FakeApi } from '../../../testing/fakes';
import { AuthService } from '../auth/auth.service';
import { NotificationService } from './notification.service';

describe('NotificationService', () => {
  let streams: ReadableStreamDefaultController<Uint8Array>[];

  beforeEach(() => {
    vi.useFakeTimers();
    streams = [];
    vi.stubGlobal('fetch', async (_url: string, init: RequestInit) => {
      const body = new ReadableStream<Uint8Array>({
        start: (c) => {
          streams.push(c);
          init.signal?.addEventListener('abort', () => c.error(new Error('aborted')));
        },
      });
      return { ok: true, status: 200, body } as Response;
    });
  });

  afterEach(() => {
    TestBed.resetTestingModule();
    vi.unstubAllGlobals();
    vi.useRealTimers();
  });

  function setup() {
    const api = new FakeApi().on(countMyUnreadNotifications, () => ({ count: 0 }));
    TestBed.configureTestingModule({
      providers: [
        ...commonProviders(api),
        {
          provide: AuthService,
          useValue: {
            isAuthenticated: signal(true),
            accessToken: () => 't',
            refresh: async () => true,
          },
        },
      ],
    });
    const service = TestBed.inject(NotificationService);
    TestBed.tick();
    return service;
  }

  const send = async (i: number, text: string) => {
    streams[i].enqueue(new TextEncoder().encode(text));
    await vi.advanceTimersByTimeAsync(10);
  };

  it('counts what arrives and announces only what is new', async () => {
    const service = setup();
    await vi.advanceTimersByTimeAsync(10);
    await send(0, 'event:unread\ndata:{"count":2}\n\n');
    expect(service.unread()).toBe(2);
    expect(service.pushes()).toBe(1);
    // Partido en dos trozos, y a la baja: baja sin anunciarse
    await send(0, 'event:unread\nda');
    await send(0, 'ta:{"count":1}\n\n');
    expect(service.unread()).toBe(1);
    expect(service.pushes()).toBe(1);
  });

  it('opens another connection when the current one goes silent, and keeps a live one', async () => {
    const service = setup();
    await vi.advanceTimersByTimeAsync(10);
    for (let i = 0; i < 6; i++) {
      await vi.advanceTimersByTimeAsync(25_000);
      await send(0, ':ping\n\n');
    }
    expect(streams).toHaveLength(1);
    await vi.advanceTimersByTimeAsync(85_000);
    expect(streams).toHaveLength(2);
    await send(1, 'event:unread\ndata:{"count":4}\n\n');
    expect(service.unread()).toBe(4);
    // La cortada no se reintenta por su cuenta
    await vi.advanceTimersByTimeAsync(20_000);
    expect(streams).toHaveLength(2);
  });
});
