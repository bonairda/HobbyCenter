import { inject, Injectable, signal } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Router } from '@angular/router';
import { TranslocoService } from '@jsverse/transloco';
import { Dialogs } from '../dialogs';
import { CameraMirror, CameraVisit } from './camera-mirror';

const KEY = 'hc.scan.link';
const SEEN = 'hc.scan.visit';

/**
 * Este móvil, de cámara del ordenador (ADR-364): al entrar allí en Escanear, aquí se abre la cámara sola. No
 * hay código que leer, es la misma cuenta; se pregunta la primera vez y se cambia en los ajustes.
 */
@Injectable({ providedIn: 'root' })
export class ScanLink {
  private readonly mirror = inject(CameraMirror);
  private readonly router = inject(Router);
  private readonly dialogs = inject(Dialogs);
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  /** null, aún no se ha preguntado. */
  readonly on = signal(read());
  private busy = false;

  constructor() {
    document.addEventListener('visibilitychange', () => void this.check());
  }

  set(on: boolean): void {
    this.on.set(on);
    localStorage.setItem(KEY, on ? 'on' : 'off');
  }

  /** ¿Espera el ordenador la cámara? Se mira al avisar el servidor y al volver a la app. */
  async check(): Promise<void> {
    if (this.busy || document.hidden || this.on() === false) return;
    this.busy = true;
    try {
      const visit = await this.mirror.waiting();
      // Una vez por visita: si aquí se cierra la cámara, no vuelve a abrirse sola
      if (!visit || localStorage.getItem(SEEN) === visit.id) return;
      localStorage.setItem(SEEN, visit.id);
      if (/\/scan(\/|\?|$)/.test(this.router.url)) return;
      if (this.on() === null) {
        const ok = await this.dialogs.confirm(this.i18n.translate('scan.link.ask'), {
          confirmKey: 'scan.link.use',
          cancelKey: 'scan.link.no',
        });
        this.set(ok);
        if (ok) this.open(visit);
      } else if (this.dialog.openDialogs.length || writing()) {
        // A medias de algo no se le cambia la pantalla
        this.snack
          .open(this.i18n.translate('scan.link.waiting'), this.i18n.translate('scan.link.open'), {
            duration: 12_000,
          })
          .onAction()
          .subscribe(() => this.open(visit));
      } else {
        this.open(visit);
      }
    } finally {
      this.busy = false;
    }
  }

  private open({ hobby, section }: CameraVisit): void {
    void this.router.navigate(['/h', hobby, 'scan'], { queryParams: section ? { section } : {} });
  }
}

function read(): boolean | null {
  const saved = localStorage.getItem(KEY);
  return saved === null ? null : saved === 'on';
}

function writing(): boolean {
  return !!document.activeElement?.matches('input, textarea, [contenteditable]');
}
