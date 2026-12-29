import { booleanAttribute, Component, effect, inject, input, signal } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { CameraMirror, CameraPicture } from './camera-mirror';
import { CameraView } from './camera-view';

/** Lo que enfoca el móvil, en las pantallas de escanear del ordenador (ADR-361). Sin cámara no ocupa. */
@Component({
  selector: 'hc-phone-camera',
  imports: [CameraView, MatIconModule, RouterLink, TranslocoDirective],
  template: `
    @if (image() || had()) {
      <a
        *transloco="let t"
        [routerLink]="['/h', hobby(), 'scan', 'history', 'live']"
        [attr.aria-label]="t('scan.live.withPhone')"
      >
        <hc-camera-view [view]="image()" />
        @if (image()) {
          <span><mat-icon inline>smartphone</mat-icon>{{ t('scan.live.now') }}</span>
        }
      </a>
    }
  `,
  styles: `
    a {
      position: relative;
      display: block;
      width: fit-content;
      color: inherit;
      text-decoration: none;
      line-height: 0;
    }
    hc-camera-view {
      width: 300px;
      max-width: 100%;
    }
    a > span {
      position: absolute;
      top: 8px;
      left: 8px;
      display: flex;
      align-items: center;
      gap: 4px;
      padding: 4px 10px;
      border-radius: var(--hc-control-radius);
      background: rgb(0 0 0 / 70%);
      color: #fff;
      font: var(--mat-sys-label-medium);
    }
  `,
})
export class PhoneCamera {
  readonly hobby = input.required<string>();
  /** Con la cámara de aquí encendida no se mira la otra. */
  readonly on = input(true);
  /** El móvil enlazado abre su cámara aquí (ADR-364). */
  readonly invite = input(false, { transform: booleanAttribute });
  readonly section = input<string | null>(null);
  protected readonly image = signal<CameraPicture | null>(null);
  /** Ya se ha visto: si se para, se dice en vez de desaparecer (ADR-365). */
  protected readonly had = signal(false);

  constructor() {
    const mirror = inject(CameraMirror);
    // El propio móvil no se mira a sí mismo
    const phone = matchMedia('(pointer: coarse)').matches;
    effect((stop) => {
      this.had.set(false);
      if (phone || !this.on()) return;
      const where = this.invite() ? { hobby: this.hobby(), section: this.section() } : undefined;
      stop(
        mirror.watch((view) => {
          if (view) this.had.set(true);
          this.image.set(view);
        }, where),
      );
    });
  }
}
