import { Signal, effect, signal } from '@angular/core';

/**
 * El alto que hay para {@code parts} sin que la página se desplace (ADR-375): el de la ventana menos lo
 * que va encima y debajo. 0 mientras no se sabe. Se pide al crear el componente.
 */
export function roomFor(parts: Signal<readonly HTMLElement[]>): Signal<number> {
  const room = signal(0);
  effect((onCleanup) => {
    const all = parts();
    const main = all[0]?.closest('main');
    const window = main?.parentElement;
    const page = main?.lastElementChild;
    if (!main || !window || !page || typeof ResizeObserver === 'undefined') return;
    const measure = () => {
      const top = main.getBoundingClientRect().top;
      const above = top - window.getBoundingClientRect().top + window.scrollTop;
      const own = all.reduce((sum, p) => sum + p.getBoundingClientRect().height, 0);
      const rest =
        page.getBoundingClientRect().bottom -
        top -
        own +
        parseFloat(getComputedStyle(main).paddingBottom);
      room.set(Math.max(0, Math.floor(window.clientHeight - above - rest)));
    };
    // Lo de alrededor también cambia: un anuncio, los accesos rápidos…
    const watch = new ResizeObserver(measure);
    [window, page, ...all].forEach((el) => watch.observe(el));
    onCleanup(() => watch.disconnect());
  });
  return room.asReadonly();
}
