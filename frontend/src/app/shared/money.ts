/** Un importe en céntimos, con su moneda y como se escribe en ese idioma. */
export function money(cents: number, currency: string, lang: string): string {
  return new Intl.NumberFormat(lang, { style: 'currency', currency }).format(cents / 100);
}
