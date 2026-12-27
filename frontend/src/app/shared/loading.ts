import { booleanAttribute, Component, input } from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';

/**
 * Datos en camino (ADR-346): tres cartas que saltan por turnos. Es la única señal de espera de la
 * app; para un avance que se conoce se sigue usando {@code mat-progress-bar} con su valor.
 * {@code small}, dentro de un botón o una fila; {@code floating}, encima de algo que ya se ve, sin
 * mover lo de debajo.
 */
@Component({
  selector: 'hc-loading',
  imports: [TranslocoDirective],
  host: { '[class.small]': 'small()', '[class.floating]': 'floating()' },
  template: `
    <span
      *transloco="let t"
      class="deck"
      role="progressbar"
      [attr.aria-label]="label() || t('common.loading')"
    >
      <i></i><i></i><i></i>
    </span>
  `,
  styles: `
    :host {
      display: grid;
      place-items: center;
      padding: 28px 0;
      /* Lo que llega enseguida no parpadea */
      animation: hc-loading-in 200ms ease 150ms both;
    }
    .deck {
      --w: 22px;
      display: flex;
      gap: calc(var(--w) * 0.3);
    }
    i {
      width: var(--w);
      aspect-ratio: 5 / 7;
      /* Esquinas en proporción al tamaño: con las de la app parecería una gota */
      clip-path: inset(0 round 16%);
      background: var(--hc-spark);
      animation: hc-loading-hop 1.2s cubic-bezier(0.45, 0, 0.3, 1) infinite;
    }
    i:nth-child(1) {
      rotate: -8deg;
    }
    i:nth-child(2) {
      animation-delay: 150ms;
    }
    i:nth-child(3) {
      rotate: 8deg;
      animation-delay: 300ms;
    }
    :host(.small) {
      display: inline-grid;
      padding: 0;
      .deck {
        --w: 6px;
      }
      /* En un botón, del color de su texto */
      i {
        background: currentColor;
      }
    }
    :host(.floating) {
      position: relative;
      z-index: 5;
      height: 0;
      padding: 0;
      overflow: visible;
      pointer-events: none;
      .deck {
        --w: 11px;
        padding: 9px 14px;
        border-radius: var(--hc-control-radius);
        background: var(--mat-sys-surface-container-high);
        box-shadow: var(--mat-sys-level2);
      }
    }
    /* Salta, se da la vuelta en el aire y espera a las otras dos */
    @keyframes hc-loading-hop {
      0%,
      60%,
      100% {
        transform: none;
        opacity: 0.45;
      }
      15% {
        opacity: 1;
      }
      30% {
        transform: translateY(-45%) rotateY(180deg);
        opacity: 1;
      }
    }
    @keyframes hc-loading-in {
      from {
        opacity: 0;
      }
    }
  `,
})
export class Loading {
  readonly small = input(false, { transform: booleanAttribute });
  readonly floating = input(false, { transform: booleanAttribute });
  /** Qué se espera, si no es simplemente «Cargando». */
  readonly label = input<string>();
}
