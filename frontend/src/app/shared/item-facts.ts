/** Atributos con cuánto dura o cuántos tiene algo; el primero que haya es el que sale en la tarjeta. */
const FACTS = ['episodes', 'volumes', 'chapters', 'seasons', 'runtime', 'pages', 'pieces'] as const;
/** Nota de 0 a 100 de la fuente de datos (AniList, TMDB, IGDB). */
const SCORES = ['score', 'rating'] as const;
type Attributes = { [key: string]: unknown } | null | undefined;

const positive = (value: unknown): number | null =>
  typeof value === 'number' && value > 0 ? value : null;

/** «25 episodios», «24 tomos»… como clave de texto y cifra (ADR-209); null si no se sabe. */
export function itemFact(attributes: Attributes): { key: string; count: number } | null {
  for (const key of FACTS) {
    const count = positive(attributes?.[key]);
    if (count) return { key: 'items.facts.' + key, count };
  }
  return null;
}

/** Atributo con la nota de la fuente y su valor, de 0 a 100; null si no la hay. */
export function sourceScore(attributes: Attributes): { key: string; value: number } | null {
  for (const key of SCORES) {
    const value = positive(attributes?.[key]);
    if (value && value <= 100) return { key, value: Math.round(value) };
  }
  return null;
}
