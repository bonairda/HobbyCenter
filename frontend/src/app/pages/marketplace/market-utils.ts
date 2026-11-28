/** Utilidades comunes de las pantallas del mercado (Fase 15). */

/** Importe en céntimos con su moneda, en el idioma de la web. */
export function money(
  cents: number | null | undefined,
  currency: string | null | undefined,
  lang: string,
): string {
  if (cents === null || cents === undefined) return '';
  return (cents / 100).toLocaleString(lang, { style: 'currency', currency: currency || 'EUR' });
}

/** «4,8 ★ (12)» o vacío si no tiene valoraciones. */
export function rating(value: number | null | undefined, count: number, lang: string): string {
  if (value === null || value === undefined || !count) return '';
  return `${value.toLocaleString(lang, { minimumFractionDigits: 1, maximumFractionDigits: 1 })} ★ (${count})`;
}
