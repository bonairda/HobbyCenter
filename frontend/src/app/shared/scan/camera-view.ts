import { Component, computed, input } from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';
import { CameraPicture } from './camera-mirror';

/** La cámara de otro dispositivo: en vídeo o, si no se pueden conectar, imagen a imagen (ADR-362). */
@Component({
  selector: 'hc-camera-view',
  imports: [TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @if (stream(); as s) {
        <video
          class="camera"
          autoplay
          playsinline
          [muted]="true"
          [srcObject]="s"
          [attr.aria-label]="t('scan.camera')"
        ></video>
      } @else {
        <img class="camera" [src]="src()" [alt]="t('scan.camera')" />
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
      line-height: 0;
    }
    .camera {
      width: 100%;
      max-height: 70dvh;
      object-fit: contain;
      border-radius: var(--hc-radius);
      background: #000;
    }
  `,
})
export class CameraView {
  readonly view = input.required<CameraPicture>();
  protected readonly stream = computed(() => {
    const view = this.view();
    return typeof view === 'string' ? null : view;
  });
  protected readonly src = computed(() => {
    const view = this.view();
    return typeof view === 'string' ? view : '';
  });
}
