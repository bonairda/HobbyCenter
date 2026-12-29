import { Component, computed, inject, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { CameraMirror, CameraPicture } from './camera-mirror';

/** La cámara de otro dispositivo: en vídeo o, si no se pueden conectar, imagen a imagen (ADR-362, ADR-364). */
@Component({
  selector: 'hc-camera-view',
  imports: [MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @if (!view()) {
        <div class="lost" role="status">
          <mat-icon aria-hidden="true">link_off</mat-icon>
          <strong>{{ t('scan.live.lost') }}</strong>
          <span>{{ t('scan.live.lostHint') }}</span>
        </div>
      } @else if (live(); as l) {
        @let o = l.overlay();
        <!-- El vídeo llega entero: aquí se recorta a lo que se ve en el móvil -->
        <div
          class="film"
          [title]="l.health()"
          [style.aspect-ratio]="o?.ratio ?? 3 / 4"
          [style.max-width]="'calc(70dvh * ' + (o?.ratio ?? 3 / 4) + ')'"
        >
          <video
            class="camera"
            autoplay
            playsinline
            [muted]="true"
            [srcObject]="l.stream"
            [style.width.%]="100 / (o?.crop?.w || 1)"
            [style.height.%]="100 / (o?.crop?.h || 1)"
            [style.left.%]="(-100 * (o?.crop?.x ?? 0)) / (o?.crop?.w || 1)"
            [style.top.%]="(-100 * (o?.crop?.y ?? 0)) / (o?.crop?.h || 1)"
            [attr.aria-label]="t('scan.camera')"
          ></video>
          @if (points(); as p) {
            <svg viewBox="0 0 1 1" preserveAspectRatio="none" aria-hidden="true">
              <polygon [attr.points]="p" [class.good]="o?.mark?.good" />
            </svg>
          }
        </div>
        @if (o?.phone === 'old' || o?.phone === 'denied') {
          <p>{{ t(o?.phone === 'old' ? 'scan.live.phoneOld' : 'scan.live.phoneDenied') }}</p>
        }
      } @else {
        <img class="camera" [src]="view()" [alt]="t('scan.camera')" />
        @if (mirror.slow()) {
          <p>{{ t('scan.live.slow') }}</p>
        }
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
      line-height: 0;
    }
    img {
      width: 100%;
      max-height: 70dvh;
      object-fit: contain;
      border-radius: var(--hc-radius);
      background: #000;
    }
    p {
      margin: 6px 0 0;
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .lost {
      display: grid;
      place-items: center;
      align-content: center;
      gap: 8px;
      aspect-ratio: 3 / 4;
      max-height: 70dvh;
      box-sizing: border-box;
      padding: 16px;
      border: 1px dashed var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container);
      color: var(--mat-sys-on-surface-variant);
      text-align: center;
      font: var(--mat-sys-body-medium);
      strong {
        font: var(--mat-sys-title-medium);
        color: var(--mat-sys-on-surface);
      }
    }
    .film {
      position: relative;
      width: 100%;
      overflow: hidden;
      border-radius: var(--hc-radius);
      background: #000;
    }
    video {
      position: absolute;
      max-width: none;
      object-fit: fill;
    }
    svg {
      position: absolute;
      inset: 0;
      width: 100%;
      height: 100%;
    }
    polygon {
      fill: none;
      stroke: #fff;
      stroke-width: 2px;
      vector-effect: non-scaling-stroke;
      &.good {
        stroke: #45e07f;
        stroke-width: 4px;
      }
    }
  `,
})
export class CameraView {
  protected readonly mirror = inject(CameraMirror);
  /** null, ha dejado de verse. */
  readonly view = input.required<CameraPicture | null>();
  protected readonly live = computed(() => {
    const view = this.view();
    return view && typeof view === 'object' ? view : null;
  });
  protected readonly points = computed(() =>
    this.live()
      ?.overlay()
      ?.mark?.corners.map((c) => `${c.x},${c.y}`)
      .join(' '),
  );
}
