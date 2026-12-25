import { Component, computed, effect, input, signal } from '@angular/core';
import type { AvatarFrame } from './avatar-frames';
import { SmallImage } from './small-image';

/** Avatar redondo con la foto o la inicial, y el marco que lleve puesto (ADR-314). */
@Component({
  selector: 'hc-avatar',
  imports: [SmallImage],
  template: `
    @if (art(); as f) {
      <span class="ring" [style.background]="f.ring"></span>
      <svg viewBox="-70 -70 140 140">
        @for (s of f.shapes; track $index) {
          <path
            [attr.d]="s.d"
            [attr.fill]="s.fill"
            [attr.stroke]="s.stroke"
            [attr.transform]="s.transform"
          />
        }
      </svg>
    }
    <span class="face">
      @if (url()) {
        <img [src]="url() | smallImage" alt="" />
      } @else {
        {{ initial() }}
      }
    </span>
  `,
  host: { 'aria-hidden': 'true', '[style.--size.px]': 'size()' },
  styles: `
    :host {
      position: relative;
      isolation: isolate;
      width: var(--size, 36px);
      height: var(--size, 36px);
      flex: none;
      display: inline-grid;
      vertical-align: middle;
    }
    .face {
      display: grid;
      place-items: center;
      width: 100%;
      height: 100%;
      overflow: hidden;
      border-radius: 50%;
      font-weight: 600;
      font-size: calc(var(--size, 36px) * 0.42);
      line-height: 1;
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
    img {
      width: 100%;
      height: 100%;
      object-fit: cover;
    }
    /* El marco va detrás: solo se ve lo que sobresale de la foto */
    .ring,
    svg {
      position: absolute;
      z-index: -1;
      pointer-events: none;
    }
    .ring {
      inset: calc(var(--size, 36px) * -0.075);
      border-radius: 50%;
    }
    svg {
      inset: -20%;
      width: 140%;
      height: 140%;
      stroke-width: 1.4;
      stroke-linejoin: round;
    }
  `,
})
export class Avatar {
  readonly url = input<string | null | undefined>();
  readonly name = input<string | null | undefined>();
  readonly size = input(36);
  readonly frame = input<string | null | undefined>();
  protected readonly art = signal<AvatarFrame | null>(null);
  protected readonly initial = computed(() => (this.name() || '?').charAt(0).toUpperCase());

  constructor() {
    // Los dibujos solo se bajan cuando alguien lleva marco: no van en la carga inicial
    effect(() => {
      const code = this.frame();
      if (!code) return this.art.set(null);
      void import('./avatar-frames').then((m) => {
        if (this.frame() === code) this.art.set(m.avatarFrame(code));
      });
    });
  }
}
