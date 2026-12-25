import { inject, Injectable, signal } from '@angular/core';
import { SwUpdate } from '@angular/service-worker';
import { Activity } from '../network/activity';

/** Cada cuánto se mira si hay versión nueva, con la app a la vista. */
const CHECK_MS = 5 * 60_000;

/**
 * Hay una versión nueva (ADR-226, ADR-265). El móvil abre la que tiene guardada y descarga la nueva
 * por detrás: cuando está lista se pasa a ella sola en cuanto no se está a mitad de algo (ADR-317), o al pulsar el icono.
 */
@Injectable({ providedIn: 'root' })
export class NewVersion {
  private readonly updates = inject(SwUpdate, { optional: true });
  private readonly activity = inject(Activity);
  private readonly tasks: (() => boolean)[] = [];
  private checked = Date.now();
  /** Descargada y lista para usar. */
  readonly ready = signal(false);

  /** Trabajo en segundo plano que se perdería al recargar. */
  waitFor(working: () => boolean): void {
    this.tasks.push(working);
  }

  /** Se está guardando o leyendo algo que se perdería al recargar. */
  busy(): boolean {
    return this.activity.busy() || this.tasks.some((working) => working());
  }

  watch(): void {
    const updates = this.updates;
    if (!updates?.isEnabled) return;
    updates.versionUpdates.subscribe((e) => {
      if (e.type === 'VERSION_READY') this.ready.set(true);
    });
    const check = () => {
      if (document.visibilityState !== 'visible' || Date.now() - this.checked < CHECK_MS) return;
      this.checked = Date.now();
      void updates.checkForUpdate().catch(() => undefined);
    };
    document.addEventListener('visibilitychange', check);
    setInterval(check, 60_000);
  }
}
