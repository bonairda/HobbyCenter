import { Component, ElementRef, inject, InjectionToken, viewChild } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { NewVersion } from '../../core/updates/new-version.service';

/** Lo que se ve «Actualizando» como poco: menos sería un parpadeo. */
const SHOW_MS = 900;
/** Lo que se espera a que acabe lo que está a medias. */
const PATIENCE_MS = 20_000;

export const RELOAD = new InjectionToken<() => void>('reload', {
  factory: () => () => location.reload(),
});

/**
 * Icono de «hay versión nueva» en la barra (ADR-265): late hasta que se pulsa y entonces se ve
 * «Actualizando» a pantalla completa mientras se recarga.
 */
@Component({
  selector: 'hc-update-button',
  imports: [
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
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
        <mat-icon aria-hidden="true">system_update_alt</mat-icon>
        <h2 id="hc-updating">{{ t('updates.updating') }}</h2>
        <p>{{ t('updates.wait') }}</p>
        <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('updates.updating')" />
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
    }
    dialog mat-icon {
      width: 56px;
      height: 56px;
      font-size: 56px;
      color: var(--mat-sys-primary);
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
    dialog mat-progress-bar {
      width: min(280px, 80vw);
    }
  `,
})
export class UpdateButton {
  private readonly version = inject(NewVersion);
  private readonly reload = inject(RELOAD);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly screen = viewChild<ElementRef<HTMLDialogElement>>('screen');

  protected async update(): Promise<void> {
    const screen = this.screen()?.nativeElement;
    screen?.showModal();
    const start = Date.now();
    while (this.version.busy() || Date.now() - start < SHOW_MS) {
      if (Date.now() - start > PATIENCE_MS) {
        // Lo que falta se perdería al recargar: mejor probar luego
        screen?.close();
        this.snack.open(this.i18n.translate('updates.later'), undefined, { duration: 6000 });
        return;
      }
      await new Promise((done) => setTimeout(done, 100));
    }
    this.reload();
  }
}
