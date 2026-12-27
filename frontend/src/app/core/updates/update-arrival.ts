import { ApplicationRef, Component, createComponent } from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';
import { UpdateScene } from './update-scene';

/** Lo que dura: el salto del logo y abrirse. Con movimiento reducido no hay nada que ver, solo leer. */
const ARRIVAL_MS = 1300;

/** Al volver con la versión nueva: el logo salta y la app se abre en círculo desde él (ADR-311). */
@Component({
  selector: 'hc-update-arrival',
  host: { class: 'hc-iris' },
  imports: [TranslocoDirective, UpdateScene],
  template: `
    <ng-container *transloco="let t">
      <hc-update-scene [back]="true" />
      <p role="status">{{ t('updates.done') }}</p>
    </ng-container>
  `,
  styles: `
    :host {
      position: fixed;
      inset: 0;
      z-index: 2000;
      display: grid;
      place-content: center;
      justify-items: center;
      gap: 12px;
      background: var(--mat-sys-surface);
      color: var(--mat-sys-on-surface);
      pointer-events: none;
    }
    p {
      margin: 0;
      font: var(--mat-sys-headline-small);
    }
  `,
})
export class UpdateArrival {}

/** Lo pone encima de la app y lo quita al acabar. */
export function showArrival(app: ApplicationRef): void {
  const view = createComponent(UpdateArrival, { environmentInjector: app.injector });
  app.attachView(view.hostView);
  // Esta animación ocupa el sitio de la de entrar
  document.querySelector('.hc-splash')?.remove();
  document.body.append(view.location.nativeElement);
  setTimeout(() => view.destroy(), ARRIVAL_MS);
}
