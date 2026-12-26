import { DOCUMENT, DestroyRef, Injectable, inject } from '@angular/core';

const DATES = 'input:is([type="date"], [type="datetime-local"], [type="time"], [type="month"])';

/**
 * Todo campo de fecha abre su calendario al pulsarlo en cualquier parte, no solo en el icono (ADR-324). Un
 * solo escuchador para toda la app: las pantallas nuevas no tienen que hacer nada.
 */
@Injectable({ providedIn: 'root' })
export class DateFields {
  private readonly document = inject(DOCUMENT);

  constructor() {
    const onClick = (event: Event) => this.open(event.target);
    this.document.addEventListener('click', onClick);
    inject(DestroyRef).onDestroy(() => this.document.removeEventListener('click', onClick));
  }

  open(target: EventTarget | null): void {
    if (!(target instanceof HTMLInputElement) || !target.matches(DATES)) return;
    if (target.disabled || target.readOnly) return;
    try {
      target.showPicker();
    } catch {
      // Un navegador antiguo o sin permiso: queda el icono
    }
  }
}
