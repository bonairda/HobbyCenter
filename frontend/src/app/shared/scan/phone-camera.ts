import {
  booleanAttribute,
  Component,
  computed,
  effect,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { asksAll, CameraMirror, CameraPicture } from './camera-mirror';
import { CameraView } from './camera-view';
import { LiveScan } from './live-scan';

/** Lo que enfoca el móvil, en las pantallas de escanear del ordenador (ADR-361). Sin cámara no ocupa. */
@Component({
  selector: 'hc-phone-camera',
  imports: [CameraView, MatIconModule, TranslocoDirective],
  providers: [LiveScan],
  template: `
    @if (seen()) {
      <hc-camera-view
        *transloco="let t"
        [view]="image()"
        [hobby]="hobby()"
        [scan]="detail()"
        [link]="['/h', hobby(), 'scan', 'history', 'live']"
      >
        <span class="now"><mat-icon inline>smartphone</mat-icon>{{ t('scan.live.now') }}</span>
      </hc-camera-view>
    }
  `,
  styles: `
    .now {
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
  private readonly had = signal(false);
  readonly seen = computed(() => !!this.image() || this.had());
  private readonly view = viewChild(CameraView);
  /** A pantalla completa, todo sale dentro de ella. */
  readonly full = computed(() => !!this.view()?.full());
  readonly all = computed(() => asksAll(this.image()));
  private readonly live = inject(LiveScan);
  /** Las cartas que va leyendo el móvil. */
  readonly detail = this.live.detail;

  constructor() {
    const mirror = inject(CameraMirror);
    const sections = inject(HobbySections);
    effect(() => {
      const hobby = this.hobby();
      const section = this.section() ?? sections.current(hobby)?.code;
      this.live.place.set(this.seen() ? { hobby, section } : null);
    });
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
