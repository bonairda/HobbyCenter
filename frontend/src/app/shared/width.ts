import { ElementRef, Signal, effect, signal } from '@angular/core';

/** El ancho de un elemento, en píxeles enteros; 0 mientras no está. Se pide al crear el componente. */
export function widthOf(element: Signal<ElementRef<HTMLElement> | undefined>): Signal<number> {
  const width = signal(0);
  effect((onCleanup) => {
    const el = element()?.nativeElement;
    if (!el || typeof ResizeObserver === 'undefined') return;
    const watch = new ResizeObserver(() => width.set(el.clientWidth));
    watch.observe(el);
    onCleanup(() => watch.disconnect());
  });
  return width.asReadonly();
}
