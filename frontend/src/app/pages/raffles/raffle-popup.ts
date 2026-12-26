import { Component, DestroyRef, Injector, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule } from '@angular/material/dialog';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { markRaffleSeen } from '../../api/fn/raffle-controller/mark-raffle-seen';
import { RaffleView } from '../../api/models/raffle-view';
import { RafflePoster } from './raffle-poster';

/** Se carga con la ventana: la portada no lleva los diálogos (ADR-323). */
export function openRaffle(injector: Injector, raffle: RaffleView): void {
  injector.get(MatDialog).open(RafflePopup, { data: raffle, width: '440px', maxWidth: '96vw' });
}

/** La ventana de un sorteo, una sola vez por persona (ADR-323): imagen, texto y a dónde ir. */
@Component({
  selector: 'hc-raffle-popup',
  imports: [MatButtonModule, MatDialogModule, RafflePoster, RouterLink, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <mat-dialog-content class="body" aria-labelledby="hc-raffle-title">
        <hc-raffle-poster
          titleId="hc-raffle-title"
          [title]="raffle.title"
          [text]="raffle.text"
          [image]="raffle.imageUrl"
        />
        @if (raffle.host; as host) {
          <p class="by">{{ t('raffles.by', { name: host.name }) }}</p>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button mat-dialog-close>{{ t('raffles.notNow') }}</button>
        @if (external) {
          <a
            mat-flat-button
            mat-dialog-close
            [href]="raffle.link"
            target="_blank"
            rel="noopener noreferrer"
            >{{ t('raffles.go') }}</a
          >
        } @else {
          <a mat-flat-button mat-dialog-close [routerLink]="raffle.link || '/raffles'">{{
            t('raffles.go')
          }}</a>
        }
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .by {
      margin: 8px 20px 0;
      color: var(--mat-sys-on-surface-variant);
    }
    .body {
      width: min(440px, 100%);
      padding: 0 0 8px !important;
      margin: auto;
    }
  `,
})
export class RafflePopup {
  protected readonly raffle = inject<RaffleView>(MAT_DIALOG_DATA);
  protected readonly external = this.raffle.link?.startsWith('https:') ?? false;

  constructor() {
    // Vista al cerrarla o tras un par de segundos: si la página cambia al instante, vuelve a salir
    const api = inject(Api);
    let done = false;
    const seen = () => {
      if (done) return;
      done = true;
      api.invoke(markRaffleSeen, { id: this.raffle.id }).catch(() => undefined);
    };
    const timer = setTimeout(seen, 2000);
    inject(DestroyRef).onDestroy(() => {
      clearTimeout(timer);
      seen();
    });
  }
}
