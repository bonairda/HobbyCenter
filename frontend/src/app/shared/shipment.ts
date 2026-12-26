import { Component, inject, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { ShipmentView } from '../api/models/shipment-view';
import { ImageViewerService } from './image-viewer';

/** Con qué ha mandado alguien lo suyo (ADR-331): empresa, número de seguimiento y fotos del paquete. */
@Component({
  selector: 'hc-shipment',
  imports: [MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @let s = shipment();
      @if (s.carrier || s.tracking) {
        <p>
          <mat-icon aria-hidden="true">local_shipping</mat-icon>
          {{ s.carrier }}
          @if (s.tracking) {
            <span class="tracking">{{ s.tracking }}</span>
          }
        </p>
      }
      @if (s.photos.length) {
        <div class="photos">
          @for (p of s.photos; track p.id) {
            <button type="button" (click)="open(p.url)" [attr.aria-label]="t('market.photo')">
              <img [src]="p.thumbUrl" alt="" />
            </button>
          }
        </div>
      }
    </ng-container>
  `,
  styles: `
    p {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 4px 8px;
      margin: 0;
    }
    /* Para copiarlo entero de un toque */
    .tracking {
      user-select: all;
      overflow-wrap: anywhere;
      font-weight: 600;
    }
    .photos {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin-top: 8px;
    }
    button {
      padding: 0;
      border: 0;
      background: none;
      cursor: zoom-in;
    }
    img {
      display: block;
      width: 72px;
      height: 72px;
      object-fit: contain;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface-container-high);
    }
  `,
})
export class Shipment {
  private readonly viewer = inject(ImageViewerService);
  readonly shipment = input.required<ShipmentView>();

  protected open(url: string): void {
    this.viewer.open(
      this.shipment().photos.map((p) => p.url),
      url,
      this.shipment().tracking ?? '',
    );
  }
}
