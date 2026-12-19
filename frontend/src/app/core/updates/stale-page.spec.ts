import { openWithNewVersion } from './stale-page';

describe('openWithNewVersion', () => {
  const gone = new TypeError('Failed to fetch dynamically imported module: /chunk-A.js');
  const memory = () => {
    const data = new Map<string, string>();
    return {
      getItem: (k: string) => data.get(k) ?? null,
      setItem: (k: string, v: string) => void data.set(k, v),
    };
  };

  it('abre la pantalla entera una vez y no entra en bucle', () => {
    const opened: string[] = [];
    const storage = memory();
    const at = (now: number) =>
      openWithNewVersion({ url: '/lists', error: gone }, (u) => opened.push(u), storage, now);
    at(100_000);
    at(105_000);
    expect(opened).toEqual(['/lists']);
    at(200_000);
    expect(opened.length).toBe(2);
  });

  it('otro error no recarga nada', () => {
    const opened: string[] = [];
    openWithNewVersion(
      { url: '/lists', error: new Error('boom') },
      (u) => opened.push(u),
      memory(),
      100_000,
    );
    expect(opened).toEqual([]);
  });
});
