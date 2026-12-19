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
  create(options: { sourceLanguage: string; targetLanguage: string }): Promise<{
    translate(text: string): Promise<string>;
    destroy?(): void;
  }>;
}

/** Traduce en el propio navegador (Chrome y Edge lo traen); null si no puede. */
export async function translateHere(
  text: string,
  from: string,
  to: string,
): Promise<string | null> {
  const api = (globalThis as { Translator?: TranslatorApi }).Translator;
  if (!api) return null;
  try {
    const translator = await api.create({ sourceLanguage: from, targetLanguage: to });
    const result = await translator.translate(text);
    translator.destroy?.();
    return result || null;
  } catch {
    return null;
  }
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
