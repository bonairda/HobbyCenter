import { isNativeApp } from '../core/native/platform';

const WORDS: Record<string, RegExp> = {
  en: /\b(the|and|of|is|with|his|her|their|from|that|this|for)\b/gi,
  es: /\b(el|los|las|una|del|que|con|para|por|su|sus|es)\b/gi,
};

/** En qué idioma parece escrito un texto: «en», «es» o null si no está claro. */
export function textLanguage(text: string): string | null {
  const count = (lang: string) => text.match(WORDS[lang])?.length ?? 0;
  const en = count('en');
  const es = count('es');
  if (en === es) return null;
  return en > es ? 'en' : 'es';
}

interface TranslatorApi {
  availability?(options: { sourceLanguage: string; targetLanguage: string }): Promise<string>;
  create(options: { sourceLanguage: string; targetLanguage: string }): Promise<{
    translate(text: string): Promise<string>;
    destroy?(): void;
  }>;
}

/** Traduce con lo que trae el navegador (Chrome y Edge de escritorio); null si no lo tiene ya listo. */
export async function translateHere(
  text: string,
  from: string,
  to: string,
): Promise<string | null> {
  const api = (globalThis as { Translator?: TranslatorApi }).Translator;
  if (!api) return null;
  try {
    const languages = { sourceLanguage: from, targetLanguage: to };
    if (api.availability && (await api.availability(languages)) !== 'available') return null;
    const translator = await api.create(languages);
    const result = await translator.translate(text);
    translator.destroy?.();
    return result || null;
  } catch {
    return null;
  }
}

/** En la app, en una pestaña suya: si lo abre la app de Google Translate, se pierde el texto. */
export async function openTranslator(url: string): Promise<void> {
  if (isNativeApp()) {
    const { Browser } = await import('@capacitor/browser');
    await Browser.open({ url });
  } else window.open(url, '_blank', 'noopener');
}

/** El traductor de Google con el texto ya puesto. */
export function translatorUrl(text: string, from: string, to: string): string {
  const params = new URLSearchParams({
    sl: from,
    tl: to,
    text: text.slice(0, 4500),
    op: 'translate',
  });
  return `https://translate.google.com/?${params}`;
}
