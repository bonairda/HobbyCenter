import { saveFile, shareLink } from './files';

type AppGlobal = { Capacitor?: unknown; androidBridge?: unknown };

describe('files', () => {
  // Otro fichero del mismo proceso puede haber cargado Capacitor con su propia app de mentira
  beforeEach(() => vi.resetModules());
  afterEach(() => {
    delete (globalThis as AppGlobal).Capacitor;
    delete (globalThis as AppGlobal).androidBridge;
    vi.restoreAllMocks();
  });

  it('downloads in the browser', async () => {
    const click = vi
      .spyOn(HTMLAnchorElement.prototype, 'click')
      .mockImplementation(() => undefined);
    URL.createObjectURL = () => 'blob:x';
    URL.revokeObjectURL = () => undefined;
    await saveFile(new Blob(['a']), 'a.csv');
    expect(click).toHaveBeenCalledOnce();
  });

  it('asks the Android app to save and share', async () => {
    // Lo que inyecta el puente nativo de Capacitor
    const calls: unknown[][] = [];
    (globalThis as AppGlobal).androidBridge = {};
    (globalThis as AppGlobal).Capacitor = {
      isNativePlatform: () => true,
      PluginHeaders: [
        {
          name: 'AppTools',
          methods: ['saveFile', 'share'].map((name) => ({ name, rtype: 'promise' })),
        },
      ],
      nativePromise: async (...args: unknown[]) => {
        calls.push(args);
        return { saved: true };
      },
    };
    await saveFile(new Blob(['ñ'], { type: 'text/csv;charset=utf-8' }), 'a.csv');
    expect(await shareLink('Mi año', 'https://x.test/u/a')).toBe(true);
    expect(calls).toEqual([
      ['AppTools', 'saveFile', { name: 'a.csv', type: 'text/csv', data: 'w7E=' }],
      ['AppTools', 'share', { title: 'Mi año', url: 'https://x.test/u/a' }],
    ]);
  });
});
