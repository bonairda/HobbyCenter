import {
  Component,
  DestroyRef,
  ElementRef,
  inject,
  InjectionToken,
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { AuthService } from '../../core/auth/auth.service';
import { nothingInHand } from '../../core/updates/calm';
import { leaveForNewVersion } from '../../core/updates/arrival-flag';
import { NewVersion } from '../../core/updates/new-version.service';
import { UpdateScene } from '../../core/updates/update-scene';

/** Lo que se ve «Actualizando» como poco: menos sería un parpadeo. */
const SHOW_MS = 1600;
/** Lo que se espera a que acabe lo que está a medias. */
const PATIENCE_MS = 20_000;

/** Sin tocar nada este tiempo, la app se actualiza sola (ADR-317). */
const IDLE_MS = 10_000;
/** En segundo plano más: se puede estar eligiendo una foto o copiando algo de otra app. */
const IDLE_HIDDEN_MS = 60_000;
/** Recién abierta aún no se ha empezado nada: se actualiza ya. */
const JUST_OPENED_MS = 15_000;
/** Si al recargar sigue habiendo versión nueva, no se entra en un bucle. */
const AGAIN_MS = 10 * 60_000;
const AUTO_KEY = 'hc.autoUpdated';
/** Más abajo se está leyendo: recargar perdería el sitio. */
const READING_PX = 300;

export const RELOAD = new InjectionToken<() => void>('reload', {
  factory: () => () => location.reload(),
});

/**
 * «Hay versión nueva»: la app se actualiza sola en cuanto no se está haciendo nada (ADR-317). Mientras,
 * un icono en la barra para no esperar (ADR-265). Las piezas de cada hobby entran en el logo a pantalla
 * completa mientras se recarga (ADR-311).
 */
@Component({
  selector: 'hc-update-button',
  imports: [MatButtonModule, MatIconModule, MatTooltipModule, TranslocoDirective, UpdateScene],
  template: `
    <ng-container *transloco="let t">
      <button
        mat-icon-button
        class="update"
        [matTooltip]="t('updates.ready')"
        [attr.aria-label]="t('updates.button')"
        (click)="update()"
      >
        <mat-icon>system_update_alt</mat-icon>
      </button>
      <span class="cdk-visually-hidden" role="status">{{ t('updates.ready') }}</span>
      <!-- <dialog>: por encima de todo, aunque la barra tenga efecto de cristal -->
      <dialog #screen aria-labelledby="hc-updating" (cancel)="$event.preventDefault()">
        <hc-update-scene />
        <h2 id="hc-updating">{{ t('updates.updating') }}</h2>
        <p>{{ t('updates.wait') }}</p>
      </dialog>
    </ng-container>
  `,
  styles: `
    .update {
      color: var(--mat-sys-primary);
      animation: hc-blink 1.4s ease-in-out infinite;
    }
    .update:hover,
    .update:focus-visible {
      animation: none;
    }
    @keyframes hc-blink {
      50% {
        opacity: 0.35;
        transform: scale(0.9);
      }
    }
    dialog {
      width: 100vw;
      height: 100dvh;
      max-width: none;
      max-height: none;
      box-sizing: border-box;
      border: 0;
      padding: 24px;
      background: var(--mat-sys-surface);
      color: var(--mat-sys-on-surface);
      text-align: center;
      place-content: center;
      justify-items: center;
      gap: 12px;
    }
    dialog[open] {
      display: grid;
      animation: hc-screen-in 220ms ease both;
    }
    @keyframes hc-screen-in {
      from {
        opacity: 0;
      }
    }
    dialog h2 {
      margin: 0;
      font: var(--mat-sys-headline-small);
    }
    dialog p {
      margin: 0;
      color: var(--mat-sys-on-surface-variant);
      white-space: normal;
      font: var(--mat-sys-body-medium);
    }
  `,
})
export class UpdateButton {
  private readonly version = inject(NewVersion);
  private readonly reload = inject(RELOAD);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly screen = viewChild<ElementRef<HTMLDialogElement>>('screen');

  private readonly auth = inject(AuthService);
  private touched = performance.now() < JUST_OPENED_MS ? -Infinity : Date.now();
  private updating = false;

  constructor() {
    const touch = () => (this.touched = Date.now());
    const events = ['pointerdown', 'keydown', 'wheel', 'touchmove'];
    events.forEach((e) => document.addEventListener(e, touch, { capture: true, passive: true }));
    const timer = setInterval(() => {
      if (this.goodMoment()) void this.update(true);
    }, 1000);
    inject(DestroyRef).onDestroy(() => {
      clearInterval(timer);
      events.forEach((e) => document.removeEventListener(e, touch, { capture: true }));
    });
  }

  private goodMoment(): boolean {
    const hidden = document.visibilityState !== 'visible';
    if (this.updating || Date.now() - this.touched < (hidden ? IDLE_HIDDEN_MS : IDLE_MS))
      return false;
    const reading =
      (document.querySelector('mat-sidenav-content')?.scrollTop ?? 0) > READING_PX && !hidden;
    return (
      !reading &&
      !this.version.busy() &&
      !this.auth.impersonating() &&
      Date.now() - lastAuto() > AGAIN_MS &&
      nothingInHand()
    );
  }

  protected async update(alone = false): Promise<void> {
    if (this.updating) return;
    this.updating = true;
    const screen = this.screen()?.nativeElement;
    screen?.showModal();
    const start = Date.now();
    while (this.version.busy() || Date.now() - start < SHOW_MS) {
      if (Date.now() - start > PATIENCE_MS) {
        // Lo que falta se perdería al recargar: mejor probar luego
        screen?.close();
        this.updating = false;
        this.touched = Date.now();
        if (!alone)
          this.snack.open(this.i18n.translate('updates.later'), undefined, { duration: 6000 });
        return;
      }
      await new Promise((done) => setTimeout(done, 100));
    }
    if (alone && !rememberAuto()) {
      // Sin poder recordarlo podría repetirse sin fin: se queda el icono
      screen?.close();
      return;
    }
    leaveForNewVersion();
    this.reload();
  }
}

function lastAuto(): number {
  try {
    return Number(sessionStorage.getItem(AUTO_KEY) ?? 0);
  } catch {
    return 0;
  }
}

function rememberAuto(): boolean {
  try {
    sessionStorage.setItem(AUTO_KEY, String(Date.now()));
    return true;
  } catch {
    return false;
  }
}
