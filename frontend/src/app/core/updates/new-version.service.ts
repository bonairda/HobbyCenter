import { inject, Injectable, Injector } from '@angular/core';
import { MatSnackBar } from '@angular/material/snack-bar';
import { NavigationEnd, Router } from '@angular/router';
import { SwUpdate } from '@angular/service-worker';
import { TranslocoService } from '@jsverse/transloco';
import { Activity } from '../network/activity';

/** Cada cuánto se mira al volver a la app, como mucho. */
const CHECK_MS = 5 * 60_000;

/**
 * Hay una versión nueva (ADR-226). El móvil abre la que tiene guardada y descarga la nueva por
 * detrás: sin esto no entraba hasta cerrar la app del todo. Se avisa y, si no se pulsa, se pasa a ella
 * al ir a otra pantalla, donde no hay nada a medias.
 */
@Injectable({ providedIn: 'root' })
export class NewVersion {
  private readonly updates = inject(SwUpdate, { optional: true });
  private readonly injector = inject(Injector);
  private readonly busy: (() => boolean)[] = [];
  private ready = false;
  private checked = Date.now();

  /** Trabajo en segundo plano que se perdería al recargar. */
  waitFor(working: () => boolean): void {
    this.busy.push(working);
  }

  watch(reload: () => void = () => location.reload()): void {
    const updates = this.updates;
    if (!updates?.isEnabled) return;
    const router = this.injector.get(Router);
    const snack = this.injector.get(MatSnackBar);
    const i18n = this.injector.get(TranslocoService);
    const activity = this.injector.get(Activity);
    updates.versionUpdates.subscribe((e) => {
      if (e.type !== 'VERSION_READY') return;
      this.ready = true;
      snack
        .open(i18n.translate('updates.ready'), i18n.translate('updates.open'), {
          duration: 10_000,
        })
        .onAction()
        .subscribe(reload);
    });
    let path = pathOf(router.url);
    router.events.subscribe((e) => {
      if (!(e instanceof NavigationEnd)) return;
      const next = pathOf(e.urlAfterRedirects);
      const moved = next !== path;
      path = next;
      if (this.ready && moved && !activity.busy() && !this.busy.some((b) => b())) reload();
    });
    document.addEventListener('visibilitychange', () => {
      if (document.visibilityState !== 'visible' || Date.now() - this.checked < CHECK_MS) return;
      this.checked = Date.now();
      void updates.checkForUpdate().catch(() => undefined);
    });
  }
}

function pathOf(url: string): string {
  return url.split(/[?#]/)[0];
}
