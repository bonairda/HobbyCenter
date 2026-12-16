import { showIconsWhenReady } from './icon-font';

describe('showIconsWhenReady', () => {
  const fakeDoc = (load?: () => Promise<unknown[]>) => {
    const documentElement = document.createElement('html');
    return { documentElement, fonts: load && { load } } as unknown as Document;
  };
  const isReady = (doc: Document) => doc.documentElement.classList.contains('icons-ready');

  it('waits for the font, also when the styles are late or the download fails', async () => {
    let calls = 0;
    const doc = fakeDoc(() => {
      calls++;
      if (calls === 1) return Promise.resolve([]);
      return calls === 2 ? Promise.reject(new Error('offline')) : Promise.resolve([{}]);
    });
    showIconsWhenReady(doc, 1);
    expect(isReady(doc)).toBe(false);
    await vi.waitFor(() => expect(isReady(doc)).toBe(true));
    expect(calls).toBe(3);
  });

  it('shows the icons when the browser cannot tell', () => {
    const doc = fakeDoc();
    showIconsWhenReady(doc);
    expect(isReady(doc)).toBe(true);
  });
});
