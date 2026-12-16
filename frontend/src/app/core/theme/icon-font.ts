const ICON_FONT = "24px 'Material Symbols Outlined Variable'";

/**
 * Muestra los iconos cuando su fuente está cargada (clase {@code icons-ready} en {@code <html>}).
 * Antes se vería el nombre del icono («notifications») cortado en su caja. La hoja de estilos puede
 * llegar después que el código: hasta entonces la fuente no existe y se vuelve a mirar. Si la
 * descarga falla, se reintenta.
 */
export function showIconsWhenReady(doc: Document = document, retryMs = 200): void {
  const ready = () => doc.documentElement.classList.add('icons-ready');
  if (!doc.fonts) {
    ready();
    return;
  }
  const check = (wait: number) => {
    const retry = () => setTimeout(() => check(Math.min(wait * 2, 10_000)), wait);
    doc.fonts.load(ICON_FONT).then((faces) => (faces.length ? ready() : retry()), retry);
  };
  check(retryMs);
}
