/** Lo que tarda en montarse el logo: antes no se corta, o solo se vería un parpadeo. */
const ASSEMBLED_MS = 750;
/** Lo que dura la salida (styles/loading.scss). */
const LEAVING_MS = 360;

/** Quita la animación de entrada de index.html cuando la primera pantalla ya está detrás (ADR-346). */
export function leaveSplash(doc: Document, sinceOpened = performance.now()): void {
  const splash = doc.querySelector('.hc-splash:not(.leaving)');
  if (!splash) return;
  setTimeout(
    () => {
      splash.classList.add('leaving');
      setTimeout(() => splash.remove(), LEAVING_MS);
    },
    Math.max(0, ASSEMBLED_MS - sinceOpened),
  );
}
