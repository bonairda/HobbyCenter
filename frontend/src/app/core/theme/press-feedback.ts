import { DOCUMENT, DestroyRef, Injectable, inject } from '@angular/core';

/**
 * Lo que rebota al pulsarlo: botones de Material, chips, conmutadores, botones que se encienden y
 * apagan (como las cartas de un set), la barra inferior y los accesos del inicio del hobby.
 */
export const PRESSABLE = [
  '.mat-mdc-button-base',
  '.mat-mdc-chip',
  '.mat-button-toggle-button',
  'button[aria-pressed]',
  '.shell__bottom-nav a',
  '.shell__bottom-nav button',
  'a.section',
  '[data-hc-press]',
].join(', ');

/** Clase que pone la animación de rebote (styles/motion.scss). */
export const BUMP = 'hc-bump';

/**
 * Rebote al pulsar (ADR-171): un solo escuchador para toda la app marca lo pulsado con
 * {@link BUMP} el tiempo que dura su animación. Así cualquier botón, también los de pantallas
 * nuevas, responde al toque sin tocar su plantilla. Solo responde a pulsaciones de la persona, no
 * al cargar la pantalla. Con «Movimiento reducido» la animación ya no existe y la clase no se nota.
 */
@Injectable({ providedIn: 'root' })
export class PressFeedback {
  private readonly document = inject(DOCUMENT);

  constructor() {
    const onClick = (event: Event) => this.bump(event.target);
    this.document.addEventListener('click', onClick, { capture: true, passive: true });
    inject(DestroyRef).onDestroy(() =>
      this.document.removeEventListener('click', onClick, { capture: true }),
    );
  }

  /** Marca el elemento pulsable que contiene a `target` (si hay) y le quita la marca al acabar. */
  bump(target: EventTarget | null): void {
    if (!(target instanceof Element)) return;
    const el = target.closest<HTMLElement>(PRESSABLE);
    if (!el || el.matches(':disabled, [aria-disabled="true"]')) return;
    // Reiniciar la animación si se pulsa otra vez antes de que acabe
    el.classList.remove(BUMP);
    void el.offsetWidth;
    el.classList.add(BUMP);
    const done = () => el.classList.remove(BUMP);
    el.addEventListener('animationend', done, { once: true });
    // Por si la animación no llega a correr (movimiento reducido, pestaña en segundo plano)
    setTimeout(done, 600);
  }
}
