/** Lo que tapan arriba la barra y las pestañas del hobby cuando se quedan pegadas. */
const COVERED_PX = 120;

/**
 * Sube al principio de la página (ADR-344). Lo que se desplaza es el panel del menú lateral, no la
 * ventana: `window.scrollTo` no hace nada dentro de la aplicación.
 *
 * @param section si la lista está muy abajo (las reseñas de una ficha), sube solo hasta ella
 */
export function pageTop(section?: HTMLElement): void {
  const scroller = document.querySelector<HTMLElement>('.shell__content');
  if (!scroller) {
    window.scrollTo({ top: 0 });
    return;
  }
  const start = section
    ? section.getBoundingClientRect().top -
      scroller.getBoundingClientRect().top +
      scroller.scrollTop -
      COVERED_PX
    : 0;
  // Si empieza en la primera pantalla, mejor arriba del todo
  scroller.scrollTo({ top: start > scroller.clientHeight ? start : 0, behavior: 'instant' });
}
