import {
  afterNextRender,
  Component,
  computed,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  Injector,
  input,
  output,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { NetworkQuality } from '../../core/network/network-quality';
import { NotificationService } from '../../core/notifications/notification.service';
import { Dialogs } from '../dialogs';
import { Box, visibleCrop } from './barcode';
import {
  CameraPermission,
  cameraPermission,
  isDenied,
  openCamera,
  openCameraSettings,
  requestCamera,
} from './camera-permission';
import { CameraMirror, Film } from './camera-mirror';
import { LENS } from './lens';

/** Una marca sobre la imagen: sus esquinas, de 0 a 1 en lo que se ve. */
export interface CameraMark {
  corners: readonly { x: number; y: number }[];
  good: boolean;
}

/** De ancho, lo que se envía a la otra pantalla: en imágenes sueltas y en vídeo. */
const MIRROR_WIDTH = 480;
const VIDEO_WIDTH = 720;
const TOUCH = matchMedia('(pointer: coarse)');
const PHONE = matchMedia('(pointer: coarse), (max-width: 767.98px)');

/**
 * La cámara de las pantallas de escaneo: pedir el permiso (ADR-151), encenderla, volver a ella
 * después de otra app, la linterna y qué parte del fotograma se ve. Lo que va encima del vídeo se
 * pone dentro.
 */
@Component({
  selector: 'hc-scan-camera',
  imports: [MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @if (full() && !on()) {
        <button type="button" class="close" [attr.aria-label]="t('common.close')" (click)="stop()">
          <mat-icon>close</mat-icon>
        </button>
      }
      <section
        #box
        class="camera"
        [class.on]="on()"
        [class.off]="!on() && !full()"
        [class.card]="portrait()"
        [class.lens]="on() && !full()"
      >
        <video #video playsinline muted autoplay [attr.aria-label]="t('scan.camera')"></video>
        @if (on()) {
          <ng-content />
          @if (mirror.sending()) {
            <button
              type="button"
              class="torch seen"
              [attr.aria-label]="t('scan.live.stopCamera')"
              [title]="t('scan.live.stopCamera')"
              (click)="mirror.refuse()"
            >
              <mat-icon>visibility</mat-icon>
            </button>
          }
          @if (torch() !== null) {
            <button
              type="button"
              class="torch"
              [attr.aria-pressed]="torch()"
              [attr.aria-label]="t('scan.torch')"
              (click)="toggleTorch()"
            >
              <mat-icon>{{ torch() ? 'flash_on' : 'flash_off' }}</mat-icon>
            </button>
          }
        } @else {
          <div class="placeholder"><mat-icon>photo_camera</mat-icon></div>
        }
      </section>
      @if (blocked(); as b) {
        <div class="notice warning">
          <span>{{ t('scan.blocked.' + b) }}</span>
          <button mat-flat-button (click)="allow()">{{ t('scan.allow.' + b) }}</button>
        </div>
      }
      @if (error()) {
        <p class="notice error">{{ t('scan.cameraError') }}</p>
      }
    </ng-container>
  `,
  styles: [
    LENS,
    `
      :host {
        display: block;
        scroll-margin-top: 72px;
      }
      .camera {
        position: relative;
        max-width: 560px;
        aspect-ratio: 4 / 3;
        border-radius: var(--hc-radius);
        overflow: hidden;
        background: var(--mat-sys-surface-container-high);
        video {
          width: 100%;
          height: 100%;
          object-fit: cover;
          display: block;
          /* Nunca con «display: none»: hay móviles que no arrancan un vídeo que no está en la página */
          opacity: 0;
        }
        &.on video {
          opacity: 1;
        }
        &.card.on {
          /* Que debajo quepan los botones y la última carta */
          max-width: min(440px, max(240px, (100dvh - 300px) * 0.75));
          margin-inline: auto;
          aspect-ratio: 3 / 4;
        }
      }
      /* Cerrada no deja un hueco vacío; sin «display: none», para que el vídeo arranque */
      .camera.off {
        height: 0;
        aspect-ratio: auto;
      }
      .placeholder {
        position: absolute;
        inset: 0;
        display: grid;
        place-items: center;
        color: var(--mat-sys-on-surface-variant);
        mat-icon {
          font-size: 48px;
          width: 48px;
          height: 48px;
        }
      }
      .close {
        position: fixed;
        z-index: 1;
        top: calc(8px + env(safe-area-inset-top, 0px));
        left: 8px;
        width: 48px;
        height: 48px;
        display: grid;
        place-items: center;
        border: 0;
        border-radius: 50%;
        background: rgb(255 255 255 / 16%);
        color: inherit;
        cursor: pointer;
      }
      .torch {
        position: absolute;
        top: 8px;
        right: 8px;
        width: 44px;
        height: 44px;
        display: grid;
        place-items: center;
        border: 0;
        border-radius: 50%;
        background: rgb(0 0 0 / 60%);
        color: #fff;
        cursor: pointer;
      }
      .seen {
        left: 8px;
        right: auto;
        color: var(--hc-spark-from);
      }
      .notice.error {
        color: var(--mat-sys-error);
      }
    `,
  ],
})
export class ScanCamera {
  private readonly dialogs = inject(Dialogs);
  private readonly dialog = inject(MatDialog);
  private readonly i18n = inject(TranslocoService);
  private readonly injector = inject(Injector);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  protected readonly mirror = inject(CameraMirror);
  private readonly notifications = inject(NotificationService);
  private readonly quality = inject(NetworkQuality);
  private readonly videoRef = viewChild<ElementRef<HTMLVideoElement>>('video');

  /** De pie, para una carta; si no, tumbada, para un código de barras. */
  readonly portrait = input(false);
  /** En un móvil se entra a escanear: la cámara se abre sola (ADR-151). */
  readonly autoOpen = input(true);
  /** Lo que se dibuja encima también se ve en la otra pantalla. */
  readonly mark = input<CameraMark | null>(null);
  /** Se pide confirmar cada carta: la otra pantalla pregunta por todas. */
  readonly confirm = input(false);
  readonly opened = output<void>();

  readonly on = signal(false);
  /** Se ha pedido abrirla o cerrarla; null, aún nada. */
  private readonly wanted = signal<boolean | null>(null);
  /**
   * En un móvil, la cámara ocupa toda la pantalla desde que se entra hasta que se cierra: también
   * mientras arranca o si le falta el permiso (ADR-226).
   */
  readonly full = computed(
    () => PHONE.matches && (this.on() || (this.wanted() ?? (TOUCH.matches && this.autoOpen()))),
  );
  /** Encendida o apagada; null si el móvil no la deja usar. */
  protected readonly torch = signal<boolean | null>(null);
  protected readonly error = signal(false);
  /** Sin permiso, y dónde se da. */
  protected readonly blocked = signal<CameraPermission | null>(null);

  private stream: MediaStream | null = null;
  private small: HTMLCanvasElement | null = null;
  private wake: WakeLockSentinel | null = null;
  private starting = false;
  private destroyed = false;

  constructor() {
    let opened = false;
    effect(() => {
      // Los textos se cargan antes que lo de dentro: hasta entonces no hay vídeo
      if (!this.videoRef() || opened || !this.autoOpen() || !TOUCH.matches) return;
      opened = true;
      untracked(() => void this.start());
    });
    // Se mira desde otra pantalla (ADR-359): al encenderla, al avisar el servidor o al volver la conexión
    effect(() => {
      this.notifications.cameraWatched();
      this.notifications.reconnected();
      if (this.on()) {
        untracked(() => this.show());
      } else {
        untracked(() => this.mirror.hangUp());
      }
    });
    // Con una clase y no con `:has()`, que los móviles de hace unos años no conocen
    const root = document.documentElement.classList;
    effect(() => void root.toggle('hc-scanning', this.full()));
    const resume = () => void this.resume();
    document.addEventListener('visibilitychange', resume);
    inject(DestroyRef).onDestroy(() => {
      document.removeEventListener('visibilitychange', resume);
      this.destroyed = true;
      this.stop();
      this.mirror.hangUp();
      root.remove('hc-scanning');
    });
  }

  /** La envía a la otra pantalla, si alguien la mira. */
  private show(): void {
    void this.mirror.send(
      () => this.on() && !this.destroyed,
      () => this.frame(),
      () => this.film(),
    );
  }

  /** El vídeo, si ya se ve algo. */
  get video(): HTMLVideoElement | null {
    const video = this.videoRef()?.nativeElement;
    return video && this.on() && video.readyState >= 2 && video.videoWidth ? video : null;
  }

  /** Parte del fotograma que se ve en pantalla o dentro de un recuadro de ella. */
  crop(zone?: HTMLElement): Box {
    const video = this.videoRef()?.nativeElement;
    if (!video) return { x: 0, y: 0, w: 1, h: 1 };
    const box = (e: HTMLElement): Box => {
      const r = e.getBoundingClientRect();
      return { x: r.left, y: r.top, w: r.width, h: r.height };
    };
    return visibleCrop(
      { w: video.videoWidth, h: video.videoHeight },
      box(video),
      box(zone ?? video),
    );
  }

  /**
   * La señal de la cámara, tal cual: redibujarla competía con la lectura de cartas y salía a tirones
   * (ADR-364). Qué parte se ve y el contorno van aparte, y los pone la otra pantalla.
   */
  private film(): Film | null {
    const video = this.video;
    const track = this.stream?.getVideoTracks()[0]?.clone();
    if (!video || !track) return null;
    return {
      track,
      picture: () => this.video,
      short: Math.min(video.videoWidth, video.videoHeight),
      lines: this.quality.saver() ? VIDEO_WIDTH / 2 : VIDEO_WIDTH,
      overlay: () => {
        const crop = this.crop();
        const v = this.video ?? video;
        const ratio = (crop.w * v.videoWidth) / (crop.h * v.videoHeight);
        return { crop, ratio, mark: this.mark(), confirm: this.confirm() };
      },
    };
  }

  /** Una imagen suelta, pequeña y con la marca, para cuando no se pueden conectar. */
  private frame(): Promise<Blob | null> {
    const video = this.video;
    if (!video || document.hidden) return Promise.resolve(null);
    const { x, y, w, h } = this.crop();
    const [vw, vh] = [video.videoWidth, video.videoHeight];
    const canvas = (this.small ??= document.createElement('canvas'));
    canvas.width = this.quality.saver() ? MIRROR_WIDTH / 2 : MIRROR_WIDTH;
    canvas.height = Math.round((canvas.width * h * vh) / (w * vw)) || 1;
    const c = canvas.getContext('2d');
    if (!c) return Promise.resolve(null);
    c.drawImage(video, x * vw, y * vh, w * vw, h * vh, 0, 0, canvas.width, canvas.height);
    const mark = this.mark();
    if (mark) {
      c.beginPath();
      for (const p of mark.corners) c.lineTo(p.x * canvas.width, p.y * canvas.height);
      c.closePath();
      c.lineWidth = mark.good ? 5 : 3;
      c.strokeStyle = mark.good ? '#45e07f' : '#fff';
      c.stroke();
    }
    return new Promise((done) => canvas.toBlob(done, 'image/jpeg', 0.6));
  }

  async start(): Promise<void> {
    if (this.starting || this.on()) return;
    this.starting = true;
    this.wanted.set(true);
    this.error.set(false);
    this.blocked.set(null);
    try {
      const permission = await requestCamera();
      if (permission === 'settings') return this.ask(permission);
      const stream = await openCamera();
      const video = this.videoRef()?.nativeElement;
      if (this.destroyed || !video) {
        stream.getTracks().forEach((t) => t.stop());
        return;
      }
      this.stream = stream;
      // El atributo no basta: sin esto, al recargar la página el navegador no deja que arranque solo
      video.muted = true;
      video.srcObject = stream;
      this.on.set(true);
      // Sin esperar: hay móviles en los que no termina hasta que el vídeo se ve
      void video.play().catch(() => undefined);
      const can = stream.getVideoTracks()[0]?.getCapabilities?.() as
        { torch?: boolean } | undefined;
      this.torch.set(can?.torch ? false : null);
      void this.stayAwake();
      this.opened.emit();
      afterNextRender(
        () => this.host.nativeElement.scrollIntoView({ block: 'start', behavior: 'smooth' }),
        { injector: this.injector },
      );
    } catch (e) {
      this.release();
      if (this.destroyed) return;
      if (isDenied(e)) {
        const state = await cameraPermission();
        this.ask(state === 'granted' ? 'prompt' : state);
      } else {
        this.error.set(true);
      }
    } finally {
      this.starting = false;
    }
  }

  stop(): void {
    this.wanted.set(false);
    this.release();
  }

  private release(): void {
    this.stream?.getTracks().forEach((t) => t.stop());
    this.stream = null;
    const video = this.videoRef()?.nativeElement;
    if (video) video.srcObject = null;
    this.on.set(false);
    this.torch.set(null);
    void this.wake?.release().catch(() => undefined);
    this.wake = null;
  }

  protected async toggleTorch(): Promise<void> {
    const on = !this.torch();
    try {
      await this.stream
        ?.getVideoTracks()[0]
        ?.applyConstraints({ advanced: [{ torch: on } as MediaTrackConstraintSet] });
      this.torch.set(on);
    } catch {
      this.torch.set(null);
    }
  }

  /** Escaneando muchas cartas no se toca la pantalla: que no se apague. */
  private async stayAwake(): Promise<void> {
    try {
      this.wake = (await navigator.wakeLock?.request('screen')) ?? null;
      if (!this.on()) await this.wake?.release();
    } catch {
      // Sin batería o sin permiso: se apagará como siempre
    }
  }

  /** Sin permiso: se avisa y se ofrece volver a darlo, donde toque según quién lo negó (ADR-151). */
  private ask(state: CameraPermission): void {
    this.blocked.set(state);
    void this.dialogs
      .confirm(this.i18n.translate('scan.blocked.' + state), {
        confirmKey: 'scan.allow.' + state,
      })
      .then((ok) => (ok ? this.allow() : undefined));
  }

  protected async allow(): Promise<void> {
    if (this.blocked() === 'settings') {
      // Al volver de los ajustes se enciende sola (resume)
      await openCameraSettings().catch(() => this.error.set(true));
    } else {
      await this.start();
    }
  }

  /**
   * Al volver a la pantalla: el aviso de permiso de Android, los ajustes u otra app dejan el vídeo en
   * pausa o sin cámara, y se quedaba en negro.
   */
  private async resume(): Promise<void> {
    if (document.visibilityState !== 'visible') return;
    if (this.blocked()) {
      if ((await cameraPermission()) === 'granted') {
        this.dialog.closeAll();
        await this.start();
      }
    } else if (this.on()) {
      if (this.stream?.getVideoTracks().some((t) => t.readyState === 'live')) {
        void this.videoRef()
          ?.nativeElement.play()
          .catch(() => undefined);
        void this.stayAwake();
        this.show();
      } else {
        this.release();
        await this.start();
      }
    }
  }
}
