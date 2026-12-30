import { Dialog } from '@angular/cdk/dialog';
import { FullscreenOverlayContainer, OverlayContainer } from '@angular/cdk/overlay';
import { DecimalPipe, NgTemplateOutlet } from '@angular/common';
import {
  booleanAttribute,
  Component,
  ElementRef,
  computed,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { SafeHtml } from '@angular/platform-browser';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { ScanSessionDetail } from '../../api/models/scan-session-detail';
import { LanguageService } from '../../core/i18n/language.service';
import { ImageViewerService } from '../image-viewer';
import { Loading } from '../loading';
import { SmallImage } from '../small-image';
import { CameraLook, LINES, ZOOMS } from './camera-look';
import { asksAll, CameraMirror, CameraPicture } from './camera-mirror';
import { CardChoice } from './card-choice';
import { LENS } from './lens';
import { LastCard, LiveCards, lastCard } from './live-cards';
import { ScanBoard } from './scan-board';
import { widen } from './widen';

const WHOLE = { x: 0, y: 0, w: 1, h: 1 };
/** Una cámara con luz da 30. */
const DARK_FPS = 20;

/**
 * La cámara de otro dispositivo: en vídeo o, si no se pueden conectar, imagen a imagen (ADR-362, ADR-364).
 * La rodea la luz de la última carta, con ella a un lado y, al otro, lo que se lleva o lo que hay que elegir
 * (ADR-374, ADR-378). Debajo y siempre en el centro, cómo se quiere ver aquí: tamaño, girada, invertida, de
 * cerca, con cuánta resolución o a pantalla completa, donde además salen todas las cartas (ADR-371). A lo
 * ancho y a pantalla completa, la imagen llega a los bordes y lo demás va encima (ADR-383).
 */
@Component({
  selector: 'hc-camera-view',
  // A pantalla completa, sus menús y ventanas salen dentro; si no, quedarían detrás
  providers: [
    { provide: OverlayContainer, useClass: FullscreenOverlayContainer },
    Dialog,
    MatDialog,
    ImageViewerService,
  ],
  host: {
    '[style.--size]': 'look.size()',
    '[style.--ratio]': 'shape()',
    '[class.full]': 'full()',
    '[class.plain]': 'plain() && !full()',
    '(fullscreenchange)': 'full.set(isFull())',
    '(window:resize)': 'screen.set(across())',
  },
  imports: [
    CardChoice,
    DecimalPipe,
    LastCard,
    LiveCards,
    Loading,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    NgTemplateOutlet,
    RouterLink,
    ScanBoard,
    SmallImage,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @let l = live();
      @let o = l?.overlay();
      @let c = crop();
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
              [style.width.%]="100 / c.w"
              [style.height.%]="100 / c.h"
              [style.left.%]="(-100 * c.x) / c.w"
              [style.top.%]="(-100 * c.y) / c.h"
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
        <!-- Cada carta nueva enciende el marco -->
        @for (id of [last()?.id]; track id) {
          <i class="hit"></i>
        }
      </ng-template>

      <div class="deck" [class.wide]="view() && shape() > 1" [class.asking]="asking()">
        <!-- En vez de barras negras, los colores de la última carta -->
        <div class="aura" aria-hidden="true">
          @for (url of auras(); track url) {
            <img [src]="url | smallImage" alt="" />
          }
        </div>
        <div class="stage">
          @if (extras()) {
            <div class="side"><hc-last-card hero [card]="last()" /></div>
          }
          @if (!view()) {
            <div class="lost lens" role="status">
              @if (qr(); as svg) {
                <div
                  class="qr"
                  role="img"
                  [attr.aria-label]="t('scan.live.qr')"
                  [innerHTML]="svg"
                ></div>
              } @else {
                <mat-icon aria-hidden="true">{{ waiting() ? 'smartphone' : 'link_off' }}</mat-icon>
              }
              @if (waiting()) {
                <span>{{ t(qr() ? 'scan.live.waitQr' : 'scan.live.wait') }}</span>
                <hc-loading small />
              } @else {
                <strong>{{ t('scan.live.lost') }}</strong>
                <span>{{ t('scan.live.lostHint') }}</span>
              }
            </div>
          } @else if (link(); as to) {
            <a
              class="film lens"
              [routerLink]="full() ? null : to"
              [attr.aria-label]="t('scan.live.withPhone')"
              [title]="l?.health() ?? ''"
              [style.aspect-ratio]="shape()"
            >
              <ng-container [ngTemplateOutlet]="picture" />
            </a>
          } @else {
            <div class="film lens" [title]="l?.health() ?? ''" [style.aspect-ratio]="shape()">
              <ng-container [ngTemplateOutlet]="picture" />
            </div>
          }
          @if (extras()) {
            <div class="board">
              <hc-card-choice [hobby]="hobby()" [scan]="scan()" [all]="all()" />
              @if (!asking()) {
                @if (last()) {
                  <hc-scan-board [scan]="scan()" />
                } @else if (view() && !full()) {
                  <p class="soon"><mat-icon>style</mat-icon>{{ t('scan.live.empty') }}</p>
                }
              }
            </div>
          }
        </div>
        @if (view() || full()) {
          <div class="tools">
            <div class="controls" role="toolbar" [attr.aria-label]="t('scan.look.title')">
              @if (view()) {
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
            } @else if (view() && mirror.slow()) {
              <p>{{ t('scan.live.slow') }}</p>
            }
          </div>
        }
        @if (full()) {
          <hc-live-cards bare [hobby]="hobby()" [detail]="scan()" />
        }
      </div>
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
  styles: [
    LENS,
    `
      :host {
        display: block;
        min-width: 0;
        max-width: 100%;
        container: deck / inline-size;
        --tall: calc(var(--size) * clamp(300px, 100dvh - 356px, 860px));
      }
      /* Sola, tan ancha como la imagen */
      :host(.plain) {
        width: calc(var(--tall) * var(--ratio) + 24px);
      }
      .deck {
        position: relative;
        display: grid;
        grid-template-rows: minmax(0, 1fr) auto auto;
        overflow: hidden;
        border-radius: var(--hc-radius);
        /* Con cualquier tema: encima van colores vivos */
        color-scheme: dark;
        background: #0b0d16;
        color: #fff;
        --light: var(--hc-hobby, var(--mat-sys-primary));
      }
      .aura {
        position: absolute;
        inset: 0;
        overflow: hidden;
        background:
          radial-gradient(
            70% 90% at 0 0,
            color-mix(in srgb, var(--light) 75%, transparent),
            transparent
          ),
          radial-gradient(
            70% 90% at 100% 100%,
            color-mix(in srgb, var(--hc-spark-to) 65%, transparent),
            transparent
          ),
          color-mix(in srgb, var(--light) 30%, #0b0d16);
        img {
          position: absolute;
          inset: -12%;
          width: 124%;
          height: 124%;
          object-fit: cover;
          filter: blur(60px) saturate(1.7) brightness(0.72);
          animation: aura 0.9s ease-out;
        }
      }
      @keyframes aura {
        from {
          opacity: 0;
        }
      }
      .stage {
        position: relative;
        box-sizing: border-box;
        height: calc(var(--tall) + 24px);
        container-type: size;
        display: grid;
        grid-template-columns: minmax(0, 1fr) auto minmax(0, 1fr);
        align-items: center;
        gap: 24px;
        padding: 12px 24px;
      }

      :host(.plain) .stage {
        padding-inline: 12px;
        grid-template-columns: 1fr;
        justify-items: center;
      }
      /* Sin controles que poner, su hueco: al volver la cámara la página no salta */
      .deck:not(:has(> .tools)) .stage {
        height: calc(var(--tall) + 80px);
      }
      .side,
      .board {
        container-type: inline-size;
      }
      .board {
        --most: 100%;
        align-self: stretch;
        display: grid;
        align-content: center;
        justify-items: center;
        min-height: 0;
      }
      hc-card-choice {
        width: 100%;
        max-width: 640px;
        max-height: 100%;
        min-height: 0;
      }
      .soon {
        display: grid;
        justify-items: center;
        gap: 8px;
        margin: 0;
        color: rgb(255 255 255 / 78%);
        text-align: center;
      }
      .film,
      .lost {
        box-sizing: border-box;
        width: min(100cqw - 128px, 100cqh * var(--ratio));
      }
      .film {
        position: relative;
        display: block;
        overflow: hidden;
        background: #000;
      }
      :host(.plain) .film {
        width: min(100cqw, 100cqh * var(--ratio));
      }
      .lost {
        display: grid;
        place-items: center;
        align-content: center;
        gap: 12px;
        width: min(100cqw, 440px);
        height: 100%;
        padding: 20px;
        background: rgb(8 10 18 / 50%);
        text-align: center;
        > mat-icon {
          width: 56px;
          height: 56px;
          font-size: 56px;
          color: var(--lens);
        }
        strong {
          font: var(--mat-sys-title-large);
        }
      }
      .qr {
        padding: 8px;
        border-radius: var(--hc-radius);
        background: #fff;
        line-height: 0;
      }
      /* Aunque la cámara vaya a lo ancho, siempre se ve qué hay que elegir */
      .asking {
        .stage {
          grid-template-columns: minmax(0, 1fr) auto minmax(300px, 1fr);
        }
        .film {
          width: min(100cqw - 360px, 100cqh * var(--ratio));
        }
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
      .camera:is(img) {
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
      /* En el centro y siempre en el mismo sitio: el aviso va por encima, sin empujarlos */
      .tools {
        position: relative;
        grid-row: 2;
        display: grid;
        justify-items: center;
        padding: 0 12px 12px;
        p {
          position: absolute;
          bottom: 100%;
          width: max-content;
          max-width: min(90%, 480px);
          box-sizing: border-box;
          margin: 0 0 12px;
          padding: 6px 14px;
          border-radius: var(--hc-control-radius);
          background: rgb(8 10 18 / 75%);
          font: var(--mat-sys-body-small);
          text-align: center;
        }
      }
      .now {
        margin: 0;
        padding: 4px 16px 8px;
        color: var(--mat-sys-on-surface-variant);
        font: var(--mat-sys-body-small);
      }
      .controls {
        display: flex;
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
        width: 100vw;
        height: 100vh;
        /* La misma siempre, de pie o a lo ancho y con las cartas que haya: los controles no se mueven */
        --strip: clamp(124px, 12vh + 48px, 178px);
        .deck {
          height: 100%;
          border-radius: 0;
        }
        .stage {
          height: auto;
          padding-block: 18px;
        }
        hc-live-cards {
          --cover: calc(var(--strip) - 48px);
          --names: none;
          position: relative;
          grid-row: 3;
          box-sizing: border-box;
          height: var(--strip);
          padding: 12px 24px;
          overflow: hidden auto;
          border-top: 2px solid;
          border-image: var(--hc-spark) 1;
          background: rgb(8 10 18 / 45%);
        }
        /* A lo ancho, la imagen es la pantalla y lo demás va encima */
        .wide {
          .stage {
            position: absolute;
            inset: 0;
            padding: 0;
          }
          .film {
            position: absolute;
            inset: 0;
            margin: auto;
            width: min(100cqw, 100cqh * var(--ratio));
          }
          .side,
          .board {
            position: absolute;
            z-index: 1;
            top: 20px;
            left: 20px;
            width: min(200px, 18cqw);
          }
          .board {
            left: auto;
            right: 20px;
            bottom: calc(var(--strip) + 72px);
            width: min(300px, 26cqw);
            align-content: start;
          }
          .side:has(img) {
            box-sizing: border-box;
            padding: 14px;
            border-radius: var(--hc-radius);
            background: rgb(8 10 18 / 55%);
          }
          hc-live-cards {
            background: rgb(8 10 18 / 60%);
          }
        }
        .wide.asking {
          .side {
            display: none;
          }
          .board {
            width: min(420px, 40cqw);
          }
        }
      }
      /* Donde no caben los lados: la cámara y, debajo, lo que hay que elegir o lo que se lleva */
      @container deck (max-width: 799.98px) {
        :host(.full) .side,
        .asking .side,
        .side:not(:has(strong)) {
          display: none;
        }
        :host(:not(.full)) {
          .deck {
            grid-template-rows: auto;
            gap: 12px;
            justify-items: center;
            padding: 12px;
          }
          .stage {
            display: contents;
          }
          .film {
            width: min(100cqw - 24px, var(--tall) * var(--ratio));
          }
          .lost {
            position: relative;
            width: 100%;
            height: auto;
            min-height: 300px;
          }
          .tools {
            grid-row: auto;
            padding: 0;
          }
          .side,
          .board {
            position: relative;
            order: 1;
            justify-self: stretch;
          }
        }
      }
      @container (max-width: 159.98px) {
        hc-last-card,
        hc-scan-board {
          display: none;
        }
      }
      .hit {
        position: absolute;
        inset: 0;
        border-radius: inherit;
        box-shadow:
          inset 0 0 0 6px var(--lens),
          inset 0 0 90px var(--lens);
        opacity: 0;
        pointer-events: none;
        animation: hit 0.9s ease-out;
      }
      @keyframes hit {
        from {
          opacity: 1;
        }
      }
      @media (prefers-reduced-motion: reduce) {
        .hit,
        .aura img {
          animation: none;
        }
      }
    `,
  ],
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
  readonly hobby = input.required<string>();
  /** Lo que se está escaneando con ella. */
  readonly scan = input<ScanSessionDetail | null>(null);
  /** Solo la cámara: la pantalla ya enseña las cartas y qué hay que elegir. */
  readonly plain = input(false, { transform: booleanAttribute });
  /** Aún no se ha visto ninguna cámara, y el código para abrirla en el móvil. */
  readonly waiting = input(false);
  readonly qr = input<SafeHtml | null>(null);
  protected readonly extras = computed(() => !this.plain() || this.full());
  protected readonly last = computed(() => lastCard(this.scan()?.cards));
  protected readonly all = computed(() => asksAll(this.view()));
  private readonly choice = viewChild(CardChoice);
  protected readonly asking = computed(() => !!this.choice()?.asking());
  /** La anterior sigue debajo mientras aparece la nueva: sin ella, cada carta daría un parpadeo. */
  protected readonly auras = computed(() => {
    const covers = (this.scan()?.cards ?? []).flatMap((c) => c.item?.coverUrl ?? []);
    return [...new Set(covers.reverse())].slice(0, 2).reverse();
  });
  protected readonly zooms = ZOOMS;
  protected readonly lines = LINES;

  protected readonly live = computed(() => {
    const view = this.view();
    return view && typeof view === 'object' ? view : null;
  });
  /** Qué parte del vídeo se ve: la del móvil y, a lo ancho y a pantalla completa, toda la que quepa. */
  private readonly frame = computed(() => {
    const o = this.live()?.overlay();
    const crop = o?.crop ?? WHOLE;
    const ratio = o?.ratio ?? 3 / 4;
    const across = this.sideways() ? 1 / ratio : ratio;
    if (!this.full() || across <= 1) return { crop, ratio };
    return widen(crop, ratio, this.sideways() ? 1 / this.screen() : this.screen());
  });
  protected readonly crop = computed(() => this.frame().crop);
  protected readonly points = computed(() => {
    const o = this.live()?.overlay();
    const from = o?.crop ?? WHOLE;
    const to = this.crop();
    return o?.mark?.corners
      .map(
        (p) => `${(from.x + p.x * from.w - to.x) / to.w},${(from.y + p.y * from.h - to.y) / to.h}`,
      )
      .join(' ');
  });

  /** La forma de una imagen suelta, que no dice la suya. */
  private readonly loose = signal(3 / 4);
  /** La cámara da pocas imágenes: con poca luz, cada una tarda más en hacerse (ADR-372). */
  protected readonly dark = computed(() => (this.live()?.overlay()?.camera ?? DARK_FPS) < DARK_FPS);
  private readonly ratio = computed(() => (this.live() ? this.frame().ratio : this.loose()));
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

  readonly full = signal(false);
  /** La forma de la pantalla. */
  protected readonly screen = signal(this.across());
  protected across(): number {
    return innerWidth / innerHeight;
  }
  protected isFull(): boolean {
    return document.fullscreenElement === this.host;
  }
  protected toggleFull(): void {
    void (this.isFull() ? document.exitFullscreen() : this.host.requestFullscreen()).catch(
      () => undefined,
    );
  }
}
