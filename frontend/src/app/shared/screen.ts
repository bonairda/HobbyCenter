import { BreakpointObserver } from '@angular/cdk/layout';
import { inject, Signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { map } from 'rxjs';

/** Pantalla de móvil, donde lo tuyo sale arriba y lo que se usa poco va recogido (ADR-222). */
export function onPhone(): Signal<boolean> {
  return media('(max-width: 599.98px)');
}

/** Ordenador, con sitio para un menú al lado del contenido. */
export function onDesktop(): Signal<boolean> {
  return media('(min-width: 1100px)');
}

function media(query: string): Signal<boolean> {
  return toSignal(
    inject(BreakpointObserver)
      .observe(query)
      .pipe(map((state) => state.matches)),
    { initialValue: false },
  );
}
