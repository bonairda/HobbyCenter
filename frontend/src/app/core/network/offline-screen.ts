import { Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { ConnectionService } from './connection.service';

/** Sin llegar al servidor no se usa nada (ADR-335): esta pantalla lo tapa todo y se quita sola al volver. */
@Component({
  selector: 'hc-offline-screen',
  imports: [MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    <section role="alert" *transloco="let t">
      <mat-icon aria-hidden="true">{{
        connection.reason() === 'SERVER' ? 'cloud_off' : 'wifi_off'
      }}</mat-icon>
      <h1>{{ t('offline.' + connection.reason() + '.title') }}</h1>
      <p>{{ t('offline.' + connection.reason() + '.text') }}</p>
      <button mat-flat-button type="button" [disabled]="trying()" (click)="retry()">
        {{ t(trying() ? 'offline.trying' : 'offline.retry') }}
      </button>
    </section>
  `,
  styles: `
    :host {
      position: fixed;
      inset: 0;
      z-index: 2000;
      display: grid;
      place-items: center;
      padding: 24px;
      overflow-y: auto;
      background: var(--mat-sys-surface);
      color: var(--mat-sys-on-surface);
      text-align: center;
    }
    mat-icon {
      width: 56px;
      height: 56px;
      color: var(--mat-sys-primary);
      font-size: 56px;
    }
    h1 {
      margin: 16px 0 8px;
      font: var(--mat-sys-headline-small);
    }
    p {
      margin: 0 0 24px;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-large);
    }
  `,
})
export class OfflineScreen {
  protected readonly connection = inject(ConnectionService);
  protected readonly trying = signal(false);

  protected async retry(): Promise<void> {
    this.trying.set(true);
    // Que dé tiempo a ver que se ha intentado, aunque falle al instante
    await Promise.all([this.connection.check(), new Promise((r) => setTimeout(r, 700))]);
    this.trying.set(false);
  }
}
