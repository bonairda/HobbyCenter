const ICON_FONT = "24px 'HobbyCenter Icons'";

/**
 * Muestra los iconos cuando su fuente está cargada (clase {@code icons-ready} en {@code <html>}).
 * Antes se vería el nombre del icono («notifications») cortado en su caja. La hoja de estilos puede
 * llegar después que el código: hasta entonces la fuente no existe y se vuelve a mirar. Si la
 * descarga falla, se reintenta.
 */
export function showIconsWhenReady(doc: Document = document, retryMs = 200): void {
  loadIcons(doc, ICON_FONT, 'icons-ready', retryMs);
}

export function loadIcons(doc: Document, font: string, ready: string, retryMs: number): void {
  const done = () => doc.documentElement.classList.add(ready);
  if (!doc.fonts) {
    done();
    return;
  }
  const check = (wait: number) => {
    const retry = () => setTimeout(() => check(Math.min(wait * 2, 10_000)), wait);
    doc.fonts.load(font).then((faces) => (faces.length ? done() : retry()), retry);
  };
  check(retryMs);
}
