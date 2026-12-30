import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { getScanSession } from '../../api/fn/scan-sessions-controller/get-scan-session';
import { listScanSessions } from '../../api/fn/scan-sessions-controller/list-scan-sessions';
import { NotificationService, ScanNews } from '../../core/notifications/notification.service';
import { commonProviders, FakeApi } from '../../../testing/fakes';
import { lastCard } from './live-cards';
import { LiveScan } from './live-scan';

/** ADR-374: las cartas que va leyendo el móvil salen junto a su cámara. */
describe('LiveScan', () => {
  let api: FakeApi;
  let scans: ReturnType<typeof signal<ScanNews | null>>;
  let live: LiveScan;
  let last: { id: string; lastAt: string } | undefined;

  const settle = async (ms = 0) => {
    TestBed.tick();
    await new Promise((r) => setTimeout(r, ms));
    TestBed.tick();
  };
  const scan = (session: string, more: Partial<ScanNews> = {}) =>
    scans.set({ session, hobby: 'tcg', section: 'MAGIC', added: true, ...more });

  beforeEach(() => {
    last = undefined;
    scans = signal<ScanNews | null>(null);
    api = new FakeApi();
    api.on(listScanSessions, () => ({ content: last ? [last] : [] }));
    api.on(getScanSession, ({ id }) => ({ session: { id }, cards: [] }));
    TestBed.configureTestingModule({
      providers: [
        ...commonProviders(api),
        LiveScan,
        { provide: NotificationService, useValue: { scans, reconnected: signal(0) } },
      ],
    });
    live = TestBed.inject(LiveScan);
  });

  it('sigue la que se está haciendo, y las de otra parte no', async () => {
    last = { id: 'a', lastAt: new Date().toISOString() };
    live.place.set({ hobby: 'tcg', section: 'MAGIC' });
    await settle(5);
    expect(live.detail()?.session.id).toBe('a');
    scan('otra', { section: 'POKEMON' });
    await settle(300);
    expect(live.detail()?.session.id).toBe('a');
    scan('b');
    await settle(300);
    expect(live.detail()?.session.id).toBe('b');
  });

  it('una de hace rato no es la de ahora, y sin cámara no se pregunta', async () => {
    last = { id: 'a', lastAt: new Date(Date.now() - 10 * 60_000).toISOString() };
    scan('b');
    await settle(300);
    expect(live.detail()).toBeNull();
    live.place.set({ hobby: 'tcg', section: 'MAGIC' });
    await settle(5);
    expect(live.detail()).toBeNull();
  });

  it('la última es la que se leyó más tarde, aunque sea de otro sobre', () => {
    const card = (id: string, createdAt: string) => ({
      id,
      createdAt,
      pack: 1,
      pending: false,
      sure: true,
    });
    expect(lastCard([card('x', '2026-01-02'), card('y', '2026-01-03')])?.id).toBe('y');
    expect(lastCard([])).toBeNull();
  });
});
