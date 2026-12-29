import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

type AppGlobal = { Capacitor?: unknown; androidBridge?: unknown };

/** Lo que contesta la app instalada; {@code asked}, lo que decide la persona. */
function app(network: string | undefined, asked = 'denied'): string[] {
  const calls: string[] = [];
  const states = { camera: 'granted', location: 'prompt', notifications: 'granted', network };
  (globalThis as AppGlobal).androidBridge = {};
  (globalThis as AppGlobal).Capacitor = {
    isNativePlatform: () => true,
    PluginHeaders: [
      {
        name: 'AppTools',
        methods: ['permissions', 'requestPermissions'].map((name) => ({ name, rtype: 'promise' })),
      },
    ],
    nativePromise: async (_: string, method: string) => {
      calls.push(method);
      if (method === 'requestPermissions') states.network = asked;
      return { ...states };
    },
  };
  return calls;
}

describe('allowLocalNetwork (ADR-368)', () => {
  const allow = async () => (await import('./local-network')).allowLocalNetwork();

  beforeEach(() => vi.resetModules());
  afterEach(() => {
    delete (globalThis as AppGlobal).Capacitor;
    delete (globalThis as AppGlobal).androidBridge;
  });

  it('en un navegador no hay nada que pedir', async () => {
    expect(await allow()).toBe('granted');
  });

  it('lo pide una vez, y no insiste si se dice que no', async () => {
    const calls = app('prompt', 'prompt');
    expect(await allow()).toBe('denied');
    expect(await allow()).toBe('denied');
    expect(calls.filter((c) => c === 'requestPermissions')).toHaveLength(1);
  });

  it('permitido, se puede conectar', async () => {
    app('prompt', 'granted');
    expect(await allow()).toBe('granted');
  });

  it('una app anterior no lo sabe pedir', async () => {
    const calls = app(undefined);
    expect(await allow()).toBe('old');
    expect(calls).toEqual(['permissions']);
  });
});
