import { Component, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';

/** Una pieza de cada hobby. */
const BITS = ['style', 'sports_esports', 'menu_book', 'movie', 'casino', 'toys'];

/**
 * El dibujo de cambiar de versión (ADR-311), en dos actos. Al irse, las piezas de cada hobby giran
 * alrededor del logo y van entrando en él; al volver, el logo da un salto y suelta estrellas.
 * Sin movimiento se queda en el logo quieto.
 */
@Component({
  selector: 'hc-update-scene',
  imports: [MatIconModule],
  host: { 'aria-hidden': 'true', '[class.back]': 'back()' },
  template: `
    <span class="glow"></span>
    @for (b of bits; track b) {
      <span class="arm" [style.--i]="$index">
        @if (back()) {
          <span class="star"></span>
        } @else {
          <span class="bit"
            ><mat-icon>{{ b }}</mat-icon></span
          >
        }
      </span>
    }
    <span class="core"><mat-icon>hub</mat-icon></span>
  `,
  styles: `
    :host {
      position: relative;
      display: grid;
      place-items: center;
      width: 260px;
      height: 260px;
    }
    :host > * {
      grid-area: 1 / 1;
    }
    .core {
      z-index: 1;
      display: grid;
      place-items: center;
      width: 88px;
      height: 88px;
      border-radius: var(--hc-radius);
      background: var(--hc-spark);
      color: var(--mat-sys-on-primary);
      box-shadow: var(--hc-spark-shadow);
      animation: hc-core-gulp 600ms ease-in-out infinite;
      mat-icon {
        width: 52px;
        height: 52px;
        font-size: 52px;
      }
    }
    .glow {
      width: 220px;
      height: 220px;
      border-radius: 50%;
      background: radial-gradient(
        closest-side,
        color-mix(in srgb, var(--mat-sys-primary) 34%, transparent),
        transparent 68%
      );
    }
    /* Cada brazo apunta a un lado; la pieza va por él hacia el centro */
    .arm {
      --turn: calc(var(--i) * 60deg);
      display: grid;
      place-items: center;
      width: 0;
      height: 0;
      transform: rotate(var(--turn));
    }
    .bit {
      position: absolute;
      display: grid;
      place-items: center;
      width: 44px;
      height: 44px;
      border-radius: var(--hc-radius-sm);
      background: var(--hc-piece);
      box-shadow: var(--hc-piece-edge);
      color: var(--mat-sys-primary);
      opacity: 0;
      animation: hc-bit-in 1800ms cubic-bezier(0.6, 0, 0.7, 0.4) calc(var(--i) * 300ms - 1500ms)
        infinite;
    }
    .star {
      position: absolute;
      width: 26px;
      height: 26px;
      clip-path: var(--hc-star-shape);
      background: var(--hc-spark);
      opacity: 0;
      animation: hc-star-out 620ms cubic-bezier(0.1, 0.7, 0.3, 1) 120ms both;
    }
    :host(.back) .core {
      animation: hc-core-land 520ms cubic-bezier(0.3, 1.5, 0.5, 1) both;
    }
    @keyframes hc-bit-in {
      0% {
        opacity: 0;
        transform: rotate(-80deg) translateY(-122px) rotate(calc(80deg - var(--turn))) scale(0.6);
      }
      25% {
        opacity: 1;
      }
      85% {
        opacity: 1;
      }
      100% {
        opacity: 0;
        transform: rotate(40deg) translateY(-14px) rotate(calc(-40deg - var(--turn))) scale(0.3);
      }
    }
    /* Un latido cada vez que entra una pieza */
    @keyframes hc-core-gulp {
      50% {
        transform: scale(1.06);
      }
    }
    @keyframes hc-core-land {
      0% {
        transform: scale(1);
      }
      35% {
        transform: scale(0.82) rotate(-8deg);
      }
      100% {
        transform: scale(1.12);
      }
    }
    @keyframes hc-star-out {
      0% {
        opacity: 0;
        transform: translateY(-20px) scale(0.2);
      }
      30% {
        opacity: 1;
      }
      100% {
        opacity: 0;
        transform: translateY(-125px) scale(1) rotate(120deg);
      }
    }
  `,
})
export class UpdateScene {
  /** Ya con la versión nueva. */
  readonly back = input(false);
  protected readonly bits = BITS;
}
