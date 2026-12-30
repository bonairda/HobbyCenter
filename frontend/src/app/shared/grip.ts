import { CdkDragHandle } from '@angular/cdk/drag-drop';
import { afterNextRender, Component, ElementRef, inject, Injector, output } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';

/**
 * El asa de una fila que se coloca arrastrando (ADR-381). Con el teclado, las flechas la suben y la
 * bajan: quien la usa cambia la lista al recibir `step`.
 */
@Component({
  selector: 'button[hcGrip]',
  imports: [MatIconModule],
  hostDirectives: [CdkDragHandle],
  template: `<mat-icon aria-hidden="true">drag_indicator</mat-icon>`,
  host: {
    type: 'button',
    '(keydown.arrowUp)': 'move($event, -1)',
    '(keydown.arrowDown)': 'move($event, 1)',
  },
  styles: `
    :host {
      flex: none;
      display: grid;
      place-items: center;
      width: 40px;
      height: 40px;
      margin-inline: -8px;
      padding: 0;
      border: 0;
      border-radius: var(--hc-control-radius);
      background: none;
      color: var(--mat-sys-on-surface-variant);
      cursor: grab;
      touch-action: none;
      &:hover {
        color: var(--mat-sys-on-surface);
        background: color-mix(in srgb, currentColor 8%, transparent);
      }
      &:active {
        cursor: grabbing;
      }
    }
  `,
})
export class Grip {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);
  readonly step = output<-1 | 1>();

  protected move(event: Event, by: -1 | 1): void {
    event.preventDefault();
    this.step.emit(by);
    // Al cambiar de sitio en la página, el botón pierde el foco
    afterNextRender(() => this.host.nativeElement.focus(), { injector: this.injector });
  }
}
