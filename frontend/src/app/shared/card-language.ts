/** Sin idioma apuntado, en los filtros de la colección (ADR-189). */
export const NO_LANGUAGE = 'NONE';

/** Nombre de un idioma de carta («ES» → «Español») en el idioma de la web. */
export function cardLanguageName(code: string, lang: string): string {
  const name = new Intl.DisplayNames([lang], { type: 'language' }).of(code.toLowerCase()) ?? code;
  return name.charAt(0).toLocaleUpperCase(lang) + name.slice(1);
}
