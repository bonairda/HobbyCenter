import { FullscreenOverlayContainer, OverlayContainer } from '@angular/cdk/overlay';
import { DecimalPipe, NgTemplateOutlet } from '@angular/common';
import { Component, ElementRef, computed, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { LanguageService } from '../../core/i18n/language.service';
import { CameraLook, LINES, ZOOMS } from './camera-look';
import { CameraMirror, CameraPicture } from './camera-mirror';

/** Una cámara con luz da 30. */
const DARK_FPS = 20;

/**
 * La cámara de otro dispositivo: en vídeo o, si no se pueden conectar, imagen a imagen (ADR-362, ADR-364).
 * Debajo, cómo se quiere ver aquí: tamaño, girada, invertida, de cerca, con cuánta resolución o a pantalla
 * completa (ADR-371).
 */
@Component({
  selector: 'hc-camera-view',
  // A pantalla completa, sus menús salen dentro; si no, quedarían detrás
  providers: [{ provide: OverlayContainer, useClass: FullscreenOverlayContainer }],
  host: {
    '[style.width.px]': 'look.width()',
    '[class.full]': 'full()',
    '(fullscreenchange)': 'full.set(isFull())',
  },
  imports: [
    DecimalPipe,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    NgTemplateOutlet,
    RouterLink,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @let l = live();
      @let o = l?.overlay();
      <ng-template #picture>
        <!-- Todo gira junto: el contorno de la carta sigue en su sitio -->
        <div
          class="layer"
          [style.width.%]="layer().w"
          [style.height.%]="layer().h"
          [style.transform]="layer().turn"
        >
          @if (l) {
            <!-- El vídeo llega entero: aquí se recorta a lo que se ve en el móvil -->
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
          } @else {
            <img class="camera" [src]="view()" [alt]="t('scan.camera')" (load)="measure($event)" />
          }
        </div>
        <ng-content />
      </ng-template>

      @if (!view()) {
        <div class="lost" role="status">
          <mat-icon aria-hidden="true">link_off</mat-icon>
          <strong>{{ t('scan.live.lost') }}</strong>
          <span>{{ t('scan.live.lostHint') }}</span>
        </div>
      } @else {
        @if (link(); as to) {
          <a
            class="film"
            [routerLink]="to"
            [attr.aria-label]="t('scan.live.withPhone')"
            [title]="l?.health() ?? ''"
            [style.aspect-ratio]="shape()"
            [style.--ratio]="shape()"
          >
            <ng-container [ngTemplateOutlet]="picture" />
          </a>
        } @else {
          <div
            class="film"
            [title]="l?.health() ?? ''"
            [style.aspect-ratio]="shape()"
            [style.--ratio]="shape()"
          >
            <ng-container [ngTemplateOutlet]="picture" />
          </div>
        }
        <div class="controls" role="toolbar" [attr.aria-label]="t('scan.look.title')">
          @if (!full()) {
            <button
              mat-icon-button
              [disabled]="look.smallest()"
              (click)="look.resize(-1)"
              [attr.aria-label]="t('scan.look.smaller')"
              [title]="t('scan.look.smaller')"
            >
              <mat-icon>remove</mat-icon>
            </button>
            <button
              mat-icon-button
              [disabled]="look.biggest()"
              (click)="look.resize(1)"
              [attr.aria-label]="t('scan.look.bigger')"
              [title]="t('scan.look.bigger')"
            >
              <mat-icon>add</mat-icon>
            </button>
          }
          <button
            mat-icon-button
            (click)="look.turn()"
            [attr.aria-label]="t('scan.look.turn')"
            [title]="t('scan.look.turn')"
          >
            <mat-icon>rotate_90_degrees_cw</mat-icon>
          </button>
          <button
            mat-icon-button
            [class.on]="look.mirror()"
            [attr.aria-pressed]="look.mirror()"
            (click)="look.flip()"
            [attr.aria-label]="t('scan.look.mirror')"
            [title]="t('scan.look.mirror')"
          >
            <mat-icon>flip</mat-icon>
          </button>
          <button
            mat-icon-button
            [class.on]="look.zoom() > 1"
            [matMenuTriggerFor]="zoom"
            [attr.aria-label]="t('scan.look.zoom')"
            [title]="t('scan.look.zoom')"
          >
            <mat-icon>zoom_in</mat-icon>
          </button>
          @if (l) {
            <button
              mat-icon-button
              [class.on]="look.lines() > 0"
              [matMenuTriggerFor]="quality"
              [attr.aria-label]="t('scan.look.quality')"
              [title]="t('scan.look.quality')"
            >
              <mat-icon>high_quality</mat-icon>
            </button>
          }
          <button
            mat-icon-button
            (click)="toggleFull()"
            [attr.aria-label]="t(full() ? 'scan.look.exitFull' : 'scan.look.full')"
            [title]="t(full() ? 'scan.look.exitFull' : 'scan.look.full')"
          >
            <mat-icon>{{ full() ? 'fullscreen_exit' : 'fullscreen' }}</mat-icon>
          </button>
        </div>
        @if (l) {
          @if (o?.phone === 'old' || o?.phone === 'denied') {
            <p>{{ t(o?.phone === 'old' ? 'scan.live.phoneOld' : 'scan.live.phoneDenied') }}</p>
          } @else if (dark()) {
            <p>{{ t('scan.live.dark') }}</p>
          }
        } @else if (mirror.slow()) {
          <p>{{ t('scan.live.slow') }}</p>
        }
      }
      <mat-menu #zoom="matMenu">
        @for (z of zooms; track z) {
          <button
            mat-menu-item
            role="menuitemradio"
            [attr.aria-checked]="z === look.zoom()"
            (click)="look.zoomTo(z)"
          >
            <mat-icon>{{ z === look.zoom() ? 'check' : '' }}</mat-icon>{{
              z | number: '1.0-1' : lang.current()
            }}×
          </button>
        }
      </mat-menu>
      <mat-menu #quality="matMenu">
        @for (n of lines; track n) {
          <button
            mat-menu-item
            role="menuitemradio"
            [attr.aria-checked]="n === look.lines()"
            (click)="look.ask(n)"
          >
            <mat-icon>{{ n === look.lines() ? 'check' : '' }}</mat-icon>{{
              t('scan.look.lines.' + n)
            }}
          </button>
        }
        @if (l?.health()) {
          <p class="now">{{ l?.health() }}</p>
        }
      </mat-menu>
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
      max-width: 100%;
    }
    p {
      margin: 6px 0 0;
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .now {
      margin: 0;
      padding: 4px 16px 8px;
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
      display: block;
      width: 100%;
      max-width: calc(80dvh * var(--ratio));
      overflow: hidden;
      border-radius: var(--hc-radius);
      background: #000;
    }
    .layer {
      position: absolute;
      top: 50%;
      left: 50%;
    }
    video {
      position: absolute;
      max-width: none;
      object-fit: fill;
    }
    img {
      display: block;
      width: 100%;
      height: 100%;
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
    .controls {
      display: flex;
      flex-wrap: wrap;
      width: fit-content;
      /* A la vista aunque la cámara sea más alta que la pantalla */
      position: sticky;
      bottom: calc(8px + var(--hc-bottom-dock, 0px));
      z-index: 1;
      margin-top: 8px;
      padding: 2px;
      border-radius: var(--hc-control-radius);
      background: var(--hc-piece);
      box-shadow: var(--hc-piece-edge);
      button {
        --mat-icon-button-icon-color: var(--mat-sys-on-surface);
        --mat-icon-button-state-layer-size: 40px;
        width: 40px;
        height: 40px;
        padding: 8px;
      }
      .on {
        --mat-icon-button-icon-color: var(--mat-sys-on-primary);
        background: var(--hc-spark);
      }
    }
    :host(.full) {
      display: grid;
      place-content: center;
      justify-items: center;
      width: 100vw !important;
      background: #000;
      .film {
        width: calc(100vw);
        max-width: calc((100vh - 60px) * var(--ratio));
        border-radius: 0;
      }
    }
  `,
})
export class CameraView {
  protected readonly mirror = inject(CameraMirror);
  protected readonly look = inject(CameraLook);
  protected readonly lang = inject(LanguageService);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
  /** null, ha dejado de verse. */
  readonly view = input.required<CameraPicture | null>();
  /** A dónde lleva pulsar la imagen. */
  readonly link = input<string[]>();
  protected readonly zooms = ZOOMS;
  protected readonly lines = LINES;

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

  /** La forma de una imagen suelta, que no dice la suya. */
  private readonly loose = signal(3 / 4);
  /** La cámara da pocas imágenes: con poca luz, cada una tarda más en hacerse (ADR-372). */
  protected readonly dark = computed(() => (this.live()?.overlay()?.camera ?? DARK_FPS) < DARK_FPS);
  private readonly ratio = computed(() => {
    const live = this.live();
    return live ? (live.overlay()?.ratio ?? 3 / 4) : this.loose();
  });
  private readonly sideways = computed(() => this.look.turns() % 2 === 1);
  /** Ancho entre alto, ya girada. */
  protected readonly shape = computed(() => (this.sideways() ? 1 / this.ratio() : this.ratio()));
  /** La imagen sin girar, medida en su marco ya girado. */
  protected readonly layer = computed(() => {
    const side = this.sideways() ? 100 * this.ratio() : 100;
    const flip = this.look.mirror() ? 'scaleX(-1) ' : '';
    return {
      w: side,
      h: 10_000 / side,
      turn: `translate(-50%, -50%) ${flip}rotate(${this.look.turns() * 90}deg) scale(${this.look.zoom()})`,
    };
  });

  protected measure(e: Event): void {
    const img = e.target as HTMLImageElement;
    if (img.naturalHeight) this.loose.set(img.naturalWidth / img.naturalHeight);
  }

  protected readonly full = signal(false);
  protected isFull(): boolean {
    return document.fullscreenElement === this.host;
  }
  protected toggleFull(): void {
    void (this.isFull() ? document.exitFullscreen() : this.host.requestFullscreen()).catch(
      () => undefined,
    );
  }
}
