import { Component, computed, DestroyRef, inject, input, signal, viewChild } from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';
import { ScanTextView } from '../../api/models/scan-text-view';
import { findCardIn } from './card-finder';
import { boxQuad, findQuads, FoundQuad, Pixels, Quad, quadBox, quadPixels } from './card-quad';
import { CameraMirror } from './camera-mirror';
import { CardReader } from './card-reader';
import { CardScans } from './card-scans.service';
import { discard, frameShot, glance, GUIDE, Shot } from './card-shot';
import { framing, LiveCard } from './live-card';
import { ScanCamera } from './scan-camera';

/**
 * Qué se hace con una foto, y lo que ya se sabe de ella; {@code another}, la de antes ya se ha retirado.
 * @returns false si no se puede coger ahora
 */
export type TakeCard = (
  shot: Shot,
  auto: boolean,
  known: ScanTextView | null,
  another?: boolean,
) => boolean;

/**
 * La cámara para cartas (ADR-213 a 218): dibuja su contorno, verde cuando se ve bien, y va diciendo
 * cuál es mientras está delante. La usan el escáner y el modo feria. Lo que va encima, dentro.
 */
@Component({
  selector: 'hc-card-camera',
  imports: [ScanCamera, TranslocoDirective],
  template: `
    <hc-scan-camera
      #camera
      *transloco="let t"
      [portrait]="true"
      [autoOpen]="autoOpen()"
      [mark]="mark()"
      [confirm]="confirm()"
      (opened)="watch()"
    >
      @if (outline(); as points) {
        <svg class="outline" viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
          <polygon [attr.points]="points" [class.good]="good()" />
        </svg>
      } @else {
        <div class="frame"></div>
      }
      @if (flash()) {
        <div class="flash" (animationend)="flash.set(false)"></div>
      }
      <p class="status">
        @if (scans.full()) {
          {{ t('scan.cards.wait') }}
        } @else if (seen(); as title) {
          {{ title }}
        } @else {
          {{ t('scan.cards.' + (far() ? 'far' : good() ? 'ready' : 'looking')) }}
        }
      </p>
      <ng-content />
    </hc-scan-camera>
  `,
  styles: `
    :host {
      display: block;
    }
    .frame,
    .outline {
      position: absolute;
    }
    .frame {
      /* La carta entera: 63 × 88 mm */
      left: 50%;
      top: 8%;
      height: 84%;
      aspect-ratio: 63 / 88;
      translate: -50%;
      border: 3px dashed rgb(255 255 255 / 85%);
      border-radius: var(--hc-radius-sm);
      box-shadow: 0 0 0 100vmax rgb(0 0 0 / 30%);
    }
    .outline {
      inset: 0;
      width: 100%;
      height: 100%;
      polygon {
        fill: none;
        stroke: #fff;
        stroke-width: 3px;
        stroke-linejoin: round;
        vector-effect: non-scaling-stroke;
        filter: drop-shadow(0 0 2px rgb(0 0 0 / 80%));
        &.good {
          stroke: #45e07f;
          stroke-width: 5px;
          fill: rgb(69 224 127 / 12%);
        }
      }
    }
    .flash {
      position: absolute;
      inset: 0;
      background: #fff;
      animation: flash 180ms ease-out forwards;
    }
    @keyframes flash {
      from {
        opacity: 0.7;
      }
      to {
        opacity: 0;
      }
    }
    .status {
      position: absolute;
      left: 56px;
      right: 56px;
      top: 8px;
      margin: 0 auto;
      width: fit-content;
      padding: 4px 12px;
      border-radius: var(--hc-control-radius);
      background: rgb(0 0 0 / 70%);
      color: #fff;
      font: var(--mat-sys-label-large);
      text-align: center;
    }
  `,
})
export class CardCamera {
  protected readonly scans = inject(CardScans);
  private readonly reader = inject(CardReader);
  private readonly mirror = inject(CameraMirror);
  private readonly camera = viewChild(ScanCamera);

  readonly hobby = input.required<string>();
  readonly section = input<string>();
  /** Hace la foto sola en cuanto sabe cuál es. */
  readonly auto = input(false);
  /** En un móvil, encenderla al entrar. */
  readonly autoOpen = input(true);
  /** Se pide confirmar cada carta. */
  readonly confirm = input(false);
  /** Hay una ventana delante: no mira. */
  readonly paused = input(false);
  readonly take = input.required<TakeCard>();

  readonly on = computed(() => !!this.camera()?.on());
  readonly full = computed(() => !!this.camera()?.full());

  private readonly found = signal<FoundQuad | null>(null);
  protected readonly outline = computed(() =>
    this.found()
      ?.corners.map((p) => `${(p.x * 100).toFixed(2)},${(p.y * 100).toFixed(2)}`)
      .join(' '),
  );
  protected readonly mark = computed(() => {
    const found = this.found();
    return found && { corners: found.corners, good: this.good() };
  });
  protected readonly good = computed(() => framing(this.found()) === 'good');
  protected readonly far = computed(() => framing(this.found()) === 'far');
  protected readonly flash = signal(false);
  /** La carta reconocida que hay delante, aún sin coger. */
  protected readonly seen = signal<string | null>(null);

  private readonly live = new LiveCard();
  private pixels: Pixels | null = null;
  /** Se ha pedido la foto antes de la primera imagen: sale con ella. */
  private asked = false;
  private timer: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.timer));
  }

  start(): void {
    void this.camera()?.start();
  }

  stop(): void {
    this.camera()?.stop();
  }

  protected watch(): void {
    // El lector de texto se prepara ya: la primera carta dudosa no espera a que se descargue
    void this.reader.warmUp().catch(() => undefined);
    clearTimeout(this.timer);
    this.asked = false;
    this.found.set(null);
    const step = () => {
      if (!this.on()) return this.found.set(null);
      const started = performance.now();
      this.look(started);
      // En un móvil lento se mira menos veces: la cámara tiene que ir fluida
      const cost = performance.now() - started;
      // Y si además se ve en el ordenador, aún menos: codificar el vídeo también cuesta (ADR-365)
      const idle = this.mirror.sending() ? Math.max(120, cost * 4) : Math.max(70, cost * 2);
      this.timer = setTimeout(step, idle);
    };
    step();
  }

  /** Dónde está la carta ahora y, varias veces por segundo, cuál es. */
  private look(now: number): void {
    const camera = this.camera();
    const video = camera?.video;
    if (!camera || !video || document.hidden || this.paused()) return;
    this.pixels = quadPixels(video, camera.crop());
    if (!this.pixels) return;
    const before = this.found();
    let found = before ? this.quadNear(quadBox(before.corners)) : null;
    found ??= this.quadNear(GUIDE);
    if (!found) {
      const box = findCardIn(asCanvas(this.pixels));
      if (box) found = this.quadNear(box);
    }
    this.found.set(found);
    const pixels = this.pixels;
    const quad = found?.corners ?? boxQuad(GUIDE);
    const looks = glance(pixels, quad);
    const step = this.live.look(found, looks, now);
    this.seen.set(this.live.known?.items[0]?.title ?? null);
    if (this.asked) this.shoot();
    else if (step === 'ask') void this.recognise(pixels, quad, looks);
    else if (step !== 'idle' && this.auto() && !this.scans.full()) this.shoot(true);
  }

  /** Pregunta por el dibujo de esta imagen; solo sale del móvil su huella (ADR-159). */
  private async recognise(pixels: Pixels, quad: Quad, seen: Float32Array): Promise<void> {
    const photo = asCanvas(pixels);
    const picture = this.reader.picture({ photo, quads: [quad] }, 0);
    discard(photo);
    const place = { hobby: this.hobby(), section: this.section() };
    const view = picture ? await this.scans.see(place, picture).catch(() => null) : null;
    this.live.answer(view, seen, performance.now());
  }

  private quadNear(place: { x: number; y: number; w: number; h: number }): FoundQuad | null {
    const [best] = findQuads(this.pixels!, place, 1);
    return best && framing(best) !== 'none' ? best : null;
  }

  shoot(auto = false): void {
    const camera = this.camera();
    const video = camera?.video;
    this.asked = !video && this.on();
    if (!camera || !video) return;
    const seen = this.found();
    const shot = frameShot(video, camera.crop(), seen && quadBox(seen.corners));
    if (!this.take()(shot, auto, this.live.known, this.live.gone)) return;
    if (this.pixels) this.live.take(glance(this.pixels, seen?.corners ?? boxQuad(GUIDE)));
    this.seen.set(null);
    this.flash.set(true);
    navigator.vibrate?.(40);
  }
}

function asCanvas(pixels: Pixels): HTMLCanvasElement {
  const canvas = document.createElement('canvas');
  canvas.width = pixels.width;
  canvas.height = pixels.height;
  canvas
    .getContext('2d')
    ?.putImageData(
      new ImageData(new Uint8ClampedArray(pixels.data), pixels.width, pixels.height),
      0,
      0,
    );
  return canvas;
}
