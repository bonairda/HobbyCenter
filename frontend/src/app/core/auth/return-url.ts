/** A dónde volver tras entrar (ADR-315): solo rutas nuestras, nunca otra web; si no, al inicio. */
export function safeReturnUrl(url: string | null | undefined): string {
  return url?.startsWith('/') && !url.startsWith('//') && !url.includes('\\') ? url : '/';
}

/** Parámetros con los que pasar de una pantalla de cuenta a otra sin perder a dónde se iba. */
export function keepReturn(url: string | null | undefined): { returnUrl?: string } {
  const safe = safeReturnUrl(url);
  return safe === '/' ? {} : { returnUrl: safe };
}
