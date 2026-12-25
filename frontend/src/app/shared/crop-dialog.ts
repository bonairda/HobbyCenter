import {
  Component,
  computed,
  ElementRef,
  inject,
  OnDestroy,
  signal,
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';

export interface CropData {
  file: File;
  /** Tamaño en píxeles de lo que sale; su proporción es la del recorte. */
  width: number;
  height: number;
  /** Se verá en redondo (la foto de perfil). */
  round?: boolean;
}

/**
 * Encuadrar una imagen antes de subirla (ADR-314): se arrastra y se acerca. Devuelve un JPEG ya
 * recortado y a su tamaño, así una foto del móvil no choca con el límite de subida.
 */
@Component({
  selector: 'hc-crop-dialog',
  imports: [MatButtonModule, MatDialogModule, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('profile.crop.title') }}</h2>
      <mat-dialog-content>
        <div
          #stage
          class="stage"
          tabindex="0"
          role="group"
          [attr.aria-label]="t('profile.crop.move')"
          [class.round]="data.round"
          [style.aspect-ratio]="data.width + ' / ' + data.height"
          (pointerdown)="grab($event)"
          (pointermove)="drag($event)"
          (pointerup)="drop($event)"
          (pointercancel)="drop($event)"
          (wheel)="wheel($event)"
          (keydown)="key($event)"
        >
          <img
            #image
            [src]="src"
            alt=""
            draggable="false"
            [style.width.%]="size().w * 100"
            [style.left.%]="pos().x * 100"
            [style.top.%]="pos().y * 100"
            (load)="loaded()"
            (error)="ref.close()"
          />
        </div>
        <label class="zoom">
          <mat-icon aria-hidden="true">zoom_in</mat-icon>
          <input
            type="range"
            min="1"
            max="4"
            step="0.01"
            [value]="zoom()"
            [attr.aria-label]="t('profile.crop.zoom')"
            (input)="setZoom(+$any($event.target).value)"
          />
        </label>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button mat-dialog-close>{{ t('common.cancel') }}</button>
        <button mat-flat-button [disabled]="!ratio()" (click)="done()">
          {{ t('profile.crop.use') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .stage {
      position: relative;
      width: min(480px, 76vw);
      overflow: hidden;
      cursor: grab;
      touch-action: none;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface-container-highest);
    }
    .stage:active {
      cursor: grabbing;
    }
    .stage.round {
      width: min(320px, 70vw);
      margin: 0 auto;
      border-radius: 50%;
    }
    img {
      position: absolute;
      max-width: none;
      user-select: none;
    }
    .zoom {
      display: flex;
      align-items: center;
      gap: 12px;
      margin-top: 16px;
      input {
        flex: 1;
        accent-color: var(--mat-sys-primary);
      }
    }
  `,
})
export class CropDialog implements OnDestroy {
  protected readonly data = inject<CropData>(MAT_DIALOG_DATA);
  protected readonly ref = inject<MatDialogRef<CropDialog, File>>(MatDialogRef);
  private readonly stage = viewChild.required<ElementRef<HTMLElement>>('stage');
  private readonly image = viewChild.required<ElementRef<HTMLImageElement>>('image');
  protected readonly src = URL.createObjectURL(this.data.file);
  protected readonly zoom = signal(1);
  /** Ancho / alto de la imagen; 0 hasta que carga. */
  protected readonly ratio = signal(0);
  /** Esquina de la imagen, en partes del recorte (0 a la izquierda o arriba; nunca positiva). */
  protected readonly pos = signal({ x: 0, y: 0 });
  /** Tamaño de la imagen, en partes del recorte: siempre lo tapa entero. */
  protected readonly size = computed(() => sizeFor(this.ratio(), this.frameRatio, this.zoom()));
  private readonly frameRatio = this.data.width / this.data.height;
  private last: { id: number; x: number; y: number } | null = null;

  protected loaded(): void {
    const img = this.image().nativeElement;
    this.ratio.set(img.naturalWidth / img.naturalHeight);
    const s = this.size();
    this.pos.set({ x: (1 - s.w) / 2, y: (1 - s.h) / 2 });
  }

  protected setZoom(zoom: number): void {
    const before = this.size();
    const at = this.pos();
    this.zoom.set(Math.min(4, Math.max(1, zoom)));
    const after = this.size();
    // Se acerca hacia lo que está en el centro
    this.move(0.5 - ((0.5 - at.x) / before.w) * after.w, 0.5 - ((0.5 - at.y) / before.h) * after.h);
  }

  private move(x: number, y: number): void {
    const s = this.size();
    this.pos.set({ x: Math.min(0, Math.max(1 - s.w, x)), y: Math.min(0, Math.max(1 - s.h, y)) });
  }

  protected grab(e: PointerEvent): void {
    this.last = { id: e.pointerId, x: e.clientX, y: e.clientY };
    this.stage().nativeElement.setPointerCapture(e.pointerId);
  }

  protected drag(e: PointerEvent): void {
    if (this.last?.id !== e.pointerId) return;
    const box = this.stage().nativeElement;
    const p = this.pos();
    this.move(
      p.x + (e.clientX - this.last.x) / box.clientWidth,
      p.y + (e.clientY - this.last.y) / box.clientHeight,
    );
    this.last = { id: e.pointerId, x: e.clientX, y: e.clientY };
  }

  protected drop(e: PointerEvent): void {
    if (this.last?.id === e.pointerId) this.last = null;
  }

  protected wheel(e: WheelEvent): void {
    e.preventDefault();
    this.setZoom(this.zoom() * (e.deltaY < 0 ? 1.1 : 1 / 1.1));
  }

  protected key(e: KeyboardEvent): void {
    const step: Record<string, [number, number]> = {
      ArrowLeft: [0.05, 0],
      ArrowRight: [-0.05, 0],
      ArrowUp: [0, 0.05],
      ArrowDown: [0, -0.05],
    };
    const by = step[e.key];
    if (!by) return;
    e.preventDefault();
    this.move(this.pos().x + by[0], this.pos().y + by[1]);
  }

  protected done(): void {
    const { width, height } = this.data;
    const canvas = document.createElement('canvas');
    canvas.width = width;
    canvas.height = height;
    const g = canvas.getContext('2d')!;
    g.fillStyle = '#fff';
    g.fillRect(0, 0, width, height);
    const s = this.size();
    const p = this.pos();
    g.imageSmoothingQuality = 'high';
    g.drawImage(this.image().nativeElement, p.x * width, p.y * height, s.w * width, s.h * height);
    canvas.toBlob(
      (blob) =>
        this.ref.close(blob ? new File([blob], 'foto.jpg', { type: 'image/jpeg' }) : undefined),
      'image/jpeg',
      0.9,
    );
  }

  ngOnDestroy(): void {
    URL.revokeObjectURL(this.src);
  }
}

/** Lo que ocupa una imagen que tapa un marco, en partes de él: 1 en el lado justo. */
export function sizeFor(image: number, frame: number, zoom: number): { w: number; h: number } {
  if (!image) return { w: 1, h: 1 };
  return image > frame
    ? { w: (image / frame) * zoom, h: zoom }
    : { w: zoom, h: (frame / image) * zoom };
}
