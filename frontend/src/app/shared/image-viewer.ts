import {
  Component,
  computed,
  ElementRef,
  inject,
  Injectable,
  signal,
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';

export interface ImageViewerData {
  images: string[];
  /** Cuál se abre primero. */
  index: number;
  title: string;
}

/** Cuánto hay que arrastrar el dedo para pasar de imagen. */
const SWIPE_PX = 50;

/**
 * Imágenes a pantalla completa (ADR-137): enteras, con ampliación al tocarlas y paso de una a otra
 * con las flechas, el teclado o deslizando el dedo.
 */
@Component({
  selector: 'hc-image-viewer',
  imports: [MatButtonModule, MatDialogModule, MatIconModule, TranslocoDirective],
  host: {
    '(document:keydown.arrowleft)': 'go(-1)',
    '(document:keydown.arrowright)': 'go(1)',
  },
  template: `
    <ng-container *transloco="let t">
      <div class="bar">
        <span class="title">{{ data.title }}</span>
        @if (many) {
          <span class="count" aria-live="polite">{{ index() + 1 }} / {{ data.images.length }}</span>
        }
        <button
          mat-icon-button
          type="button"
          (click)="zoom()"
          [attr.aria-label]="t(zoomed() ? 'viewer.zoomOut' : 'viewer.zoomIn')"
        >
          <mat-icon>{{ zoomed() ? 'zoom_out' : 'zoom_in' }}</mat-icon>
        </button>
        <button
          mat-icon-button
          type="button"
          mat-dialog-close
          cdkFocusInitial
          [aria-label]="t('common.close')"
        >
          <mat-icon>close</mat-icon>
        </button>
      </div>
      <div
        #frame
        class="frame"
        [class.zoomed]="zoomed()"
        (touchstart)="start($event)"
        (touchend)="end($event)"
      >
        <img [src]="image()" [alt]="data.title" (click)="zoom($event)" />
      </div>
      @if (many && !zoomed()) {
        <button
          mat-icon-button
          type="button"
          class="step previous"
          (click)="go(-1)"
          [attr.aria-label]="t('viewer.previous')"
        >
          <mat-icon>chevron_left</mat-icon>
        </button>
        <button
          mat-icon-button
          type="button"
          class="step next"
          (click)="go(1)"
          [attr.aria-label]="t('viewer.next')"
        >
          <mat-icon>chevron_right</mat-icon>
        </button>
      }
    </ng-container>
  `,
  styles: `
    :host {
      position: relative;
      display: flex;
      flex-direction: column;
      height: 100%;
      color: #fff;
      background: #101014;
      --mat-icon-button-icon-color: #fff;
    }
    .bar {
      display: flex;
      align-items: center;
      gap: 8px;
      padding: calc(4px + env(safe-area-inset-top)) 8px 4px 16px;
    }
    .title {
      flex: 1;
      min-width: 0;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
      font: var(--mat-sys-title-medium);
    }
    .frame {
      flex: 1;
      min-height: 0;
      overflow: hidden;
      padding-bottom: env(safe-area-inset-bottom);
      img {
        display: block;
        width: 100%;
        height: 100%;
        object-fit: contain;
        cursor: zoom-in;
      }
      &.zoomed {
        overflow: auto;
        img {
          width: 250%;
          height: 250%;
          cursor: zoom-out;
        }
      }
    }
    .step {
      position: absolute;
      top: 50%;
      background: rgb(0 0 0 / 55%);
    }
    .previous {
      left: 8px;
    }
    .next {
      right: 8px;
    }
  `,
})
export class ImageViewer {
  protected readonly data = inject<ImageViewerData>(MAT_DIALOG_DATA);
  protected readonly many = this.data.images.length > 1;
  protected readonly index = signal(this.data.index);
  protected readonly image = computed(() => this.data.images[this.index()]);
  protected readonly zoomed = signal(false);
  private readonly frame = viewChild<ElementRef<HTMLElement>>('frame');
  private startX: number | null = null;

  protected go(step: number): void {
    if (!this.many) return;
    const n = this.data.images.length;
    this.zoomed.set(false);
    this.index.set((this.index() + step + n) % n);
  }

  /** Amplía donde se ha tocado (o por el centro) y, si ya lo estaba, la vuelve a encajar. */
  protected zoom(at?: MouseEvent): void {
    const frame = this.frame()?.nativeElement;
    this.zoomed.update((z) => !z);
    if (!frame || !this.zoomed()) return;
    const box = frame.getBoundingClientRect();
    const x = at ? (at.clientX - box.left) / box.width : 0.5;
    const y = at ? (at.clientY - box.top) / box.height : 0.5;
    requestAnimationFrame(() =>
      frame.scrollTo({
        left: x * (frame.scrollWidth - frame.clientWidth),
        top: y * (frame.scrollHeight - frame.clientHeight),
      }),
    );
  }

  protected start(e: TouchEvent): void {
    this.startX = e.touches.length === 1 && !this.zoomed() ? e.touches[0].clientX : null;
  }

  protected end(e: TouchEvent): void {
    if (this.startX === null) return;
    const moved = e.changedTouches[0].clientX - this.startX;
    this.startX = null;
    if (Math.abs(moved) >= SWIPE_PX) this.go(moved < 0 ? 1 : -1);
  }
}

/** Abre imágenes a pantalla completa. */
@Injectable({ providedIn: 'root' })
export class ImageViewerService {
  private readonly dialog = inject(MatDialog);

  open(images: (string | null | undefined)[], current: string, title: string): void {
    const list = [...new Set(images.filter((i): i is string => !!i))];
    this.dialog.open<ImageViewer, ImageViewerData>(ImageViewer, {
      data: { images: list, index: Math.max(0, list.indexOf(current)), title },
      width: '100vw',
      height: '100dvh',
      maxWidth: '100vw',
      maxHeight: '100dvh',
      panelClass: 'hc-viewer',
      ariaLabel: title,
    });
  }
}
