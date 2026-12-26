import { cardLanguageName } from './card-language';
import { textLanguage, translateHere, translatorUrl } from './translate';

describe('descriptions in another language', () => {
  afterEach(() => {
    delete (globalThis as { Translator?: unknown }).Translator;
  });

  it('tells English from Spanish and does not guess when it is not clear', () => {
    expect(textLanguage('The story of a boy and his dragon')).toBe('en');
    expect(textLanguage('La historia de un chico que vive con su dragón')).toBe('es');
    expect(textLanguage('Umbreon 161')).toBeNull();
  });

  it('uses the browser translator, or the Google one when there is none', async () => {
    expect(await translateHere('Hello', 'en', 'es')).toBeNull();
    (globalThis as { Translator?: unknown }).Translator = {
      create: async () => ({ translate: async (t: string) => `es:${t}` }),
    };
    expect(await translateHere('Hello', 'en', 'es')).toBe('es:Hello');
    // Si tiene que bajarse algo primero, no se espera: traduce el nuestro
    Object.assign((globalThis as { Translator?: object }).Translator!, {
      availability: async () => 'downloadable',
    });
    expect(await translateHere('Hello', 'en', 'es')).toBeNull();

    const url = new URL(translatorUrl('a & b', 'en', 'es'));
    expect(url.searchParams.get('text')).toBe('a & b');
    expect(url.searchParams.get('tl')).toBe('es');
  });

  it('does not wait for a browser translator that never answers', async () => {
    vi.useFakeTimers();
    try {
      (globalThis as { Translator?: unknown }).Translator = {
        availability: () => new Promise(() => undefined),
        create: () => new Promise(() => undefined),
      };
      const result = translateHere('Hello', 'en', 'es');
      await vi.advanceTimersByTimeAsync(1_500);
      expect(await result).toBeNull();
    } finally {
      vi.useRealTimers();
    }
  });

  it('names the language of a card in the language of the web', () => {
    expect(cardLanguageName('JA', 'es')).toBe('Japonés');
    expect(cardLanguageName('ES', 'en')).toBe('Spanish');
  });
});
