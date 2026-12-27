import { Pending } from './outbox.service';
import { savedFor } from './saved-copies';
import { adoptUnsent, itemPatch, keepUnsent } from './unsent';

const KEY = 'hc.unsent';

describe('unsent changes', () => {
  beforeEach(() => {
    localStorage.clear();
    savedFor('ana');
  });
  afterEach(() => {
    localStorage.clear();
    savedFor(null);
  });

  it('keeps a change until its result is known, and nothing without a session', () => {
    const forget = keepUnsent(itemPatch('1', { quantity: 2 }));
    expect(localStorage.getItem(KEY)).toContain('"quantity":2');
    forget();
    expect(localStorage.getItem(KEY)).toBeNull();
    savedFor(null);
    keepUnsent(itemPatch('1', { quantity: 3 }));
    expect(localStorage.getItem(KEY)).toBeNull();
  });

  it('hands over what a closed tab left, but not what this one is sending', async () => {
    keepUnsent(itemPatch('1', { quantity: 2 }));
    const mine = JSON.parse(localStorage.getItem(KEY)!)[0];
    const closed = { ...mine, id: 'x', tab: 'gone', body: { quantity: 7 } };
    localStorage.setItem(KEY, JSON.stringify([closed, mine]));

    await adoptUnsent(() => false);
    expect(JSON.parse(localStorage.getItem(KEY)!)).toHaveLength(2);

    const taken: Pending[] = [];
    await adoptUnsent((left) => !!taken.push(...left));
    expect(taken).toEqual([
      { user: 'ana', method: 'PATCH', url: '/api/v1/me/items/1', body: { quantity: 7 } },
    ]);
    expect(JSON.parse(localStorage.getItem(KEY)!)).toEqual([mine]);
  });

  it('waits for a tab that is still closing', async () => {
    keepUnsent(itemPatch('1', { quantity: 2 }));
    const mine = JSON.parse(localStorage.getItem(KEY)!)[0];
    localStorage.setItem(KEY, JSON.stringify([{ ...mine, tab: 'closing' }]));
    let release: () => unknown = () => undefined;
    vi.stubGlobal(
      'navigator',
      Object.assign(Object.create(navigator), {
        locks: {
          query: async () => ({ held: [{ name: 'closing' }] }),
          request: async (_: string, run: () => unknown) => (release = run),
        },
      }),
    );
    const taken: Pending[] = [];
    await adoptUnsent((left) => !!taken.push(...left));
    expect(taken).toHaveLength(0);
    release();
    expect(taken).toHaveLength(1);
    expect(localStorage.getItem(KEY)).toBeNull();
    vi.unstubAllGlobals();
  });
});
