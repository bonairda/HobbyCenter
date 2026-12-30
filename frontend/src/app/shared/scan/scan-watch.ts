import { inject, Injectable } from '@angular/core';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Router } from '@angular/router';
import { TranslocoService } from '@jsverse/transloco';
import { ScanNews } from '../../core/notifications/notification.service';
import { ScanSessions } from './scan-sessions';

/**
 * Se está escaneando con otro dispositivo de la misma cuenta (ADR-358): se ofrece verlo aquí, una vez por
 * tanda. No hay que enlazar nada: basta con haber entrado en los dos. Se carga con el primer escaneo.
 */
@Injectable({ providedIn: 'root' })
export class ScanWatch {
  private readonly sessions = inject(ScanSessions);
  private readonly snack = inject(MatSnackBar);
  private readonly router = inject(Router);
  private readonly i18n = inject(TranslocoService);
  private readonly told = new Set<string>();

  tell(scan: ScanNews): void {
    if (this.sessions.isHere(scan.session) || this.told.has(scan.session)) return;
    this.told.add(scan.session);
    // En esas pantallas ya se está viendo; en Escanear, solo desde un ordenador (ADR-374)
    const { url } = this.router;
    const atDesk = !matchMedia('(pointer: coarse)').matches;
    if (url.includes('/scan/history/') || (atDesk && url.startsWith(`/h/${scan.hobby}/scan`)))
      return;
    this.snack
      .open(this.i18n.translate('scan.live.elsewhere'), this.i18n.translate('scan.live.see'), {
        duration: 12_000,
      })
      .onAction()
      .subscribe(
        () =>
          void this.router.navigate(['/h', scan.hobby, 'scan', 'history', scan.session], {
            queryParams: scan.section ? { section: scan.section } : {},
          }),
      );
  }
}
