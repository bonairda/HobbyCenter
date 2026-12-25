import { DestroyRef, inject } from '@angular/core';

/**
 * Guarda solo lo que se va cambiando en una pantalla de ajustes (ADR-307): espera a que se deje de
 * tocar, guarda de uno en uno y, si se sale antes, guarda lo pendiente. `save` lee lo que haya en
 * ese momento y se ocupa de sus errores.
 */
export function autoSave(save: () => Promise<unknown>, wait = 500): () => void {
  let timer: ReturnType<typeof setTimeout> | undefined;
  let last: Promise<unknown> = Promise.resolve();
  const flush = () => {
    clearTimeout(timer);
    timer = undefined;
    last = last.then(save).catch(() => undefined);
  };
  inject(DestroyRef).onDestroy(() => timer !== undefined && flush());
  return () => {
    clearTimeout(timer);
    timer = setTimeout(flush, wait);
  };
}
