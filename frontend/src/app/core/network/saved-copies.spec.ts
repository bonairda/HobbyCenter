import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { commonProviders, FakeApi } from '../../../testing/fakes';
import { NetworkQuality } from './network-quality';
import { SavedCopies, savedFor, writeSaved } from './saved-copies';

const list = Object.assign(() => undefined, { PATH: '/api/v1/things' });
const KEY = 'ana es /api/v1/things {}';

describe('SavedCopies', () => {
  let stored: Map<string, string>;
  let answer: () => Promise<unknown>;
  let copies: SavedCopies;

  beforeEach(() => {
    stored = new Map();
    savedFor('ana');
    vi.stubGlobal('caches', {
      open: async () => ({
        match: async (k: string) => (stored.has(k) ? new Response(stored.get(k)) : undefined),
        put: async (k: string, r: Response) => void stored.set(k, await r.text()),
        delete: async (k: string) => stored.delete(k),
        keys: async () => [],
      }),
    });
    TestBed.configureTestingModule({
      providers: [
        ...commonProviders(new FakeApi().on(list, () => answer())),
        { provide: NetworkQuality, useValue: { patience: () => 0 } },
      ],
    });
    copies = TestBed.inject(SavedCopies);
  });
  afterEach(() => {
    savedFor(null);
    vi.unstubAllGlobals();
  });

  const load = (seen: unknown[]) => copies.load(list as never, {}, (v) => seen.push(v));

  it('shows what was saved and then what has changed', async () => {
    await writeSaved(KEY, '[1]');
    let reply!: (v: unknown) => void;
    answer = () => new Promise((r) => (reply = r));
    const seen: unknown[] = [];
    await load(seen);
    expect(seen).toEqual([[1]]);
    reply([1, 2]);
    await vi.waitFor(() => expect(seen).toEqual([[1], [1, 2]]));
    await vi.waitFor(() => expect([...stored.values()]).toEqual(['[1,2]']));
  });

  it('does not show the same thing twice', async () => {
    await writeSaved(KEY, '[1]');
    answer = () => new Promise((r) => setTimeout(() => r([1]), 30));
    const seen: unknown[] = [];
    await load(seen);
    await new Promise((r) => setTimeout(r, 60));
    expect(seen).toEqual([[1]]);
  });

  it('keeps nothing once the session is closed', async () => {
    let reply!: (v: unknown) => void;
    answer = () => new Promise((r) => (reply = r));
    const seen: unknown[] = [];
    const done = load(seen);
    savedFor(null);
    reply([1]);
    await done;
    answer = async () => [2];
    await load(seen);
    expect(seen).toEqual([[1], [2]]);
    expect(stored.size).toBe(0);
  });

  it('keeps the saved copy without a connection, but not what the server refuses', async () => {
    await writeSaved(KEY, '[1]');
    answer = () => Promise.reject(new HttpErrorResponse({ status: 0 }));
    const seen: unknown[] = [];
    await load(seen);
    expect(seen).toEqual([[1]]);

    TestBed.inject(NetworkQuality).patience = () => 1000;
    answer = () => Promise.reject(new HttpErrorResponse({ status: 403 }));
    await expect(load(seen)).rejects.toBeTruthy();
    expect(seen).toEqual([[1]]);
    await vi.waitFor(() => expect(stored.size).toBe(0));
  });
});
