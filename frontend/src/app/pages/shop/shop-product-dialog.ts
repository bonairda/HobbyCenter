import { Component, inject } from '@angular/core';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { ProductView } from '../../api/models/product-view';
import { LanguageService } from '../../core/i18n/language.service';
import { ImageViewerService } from '../../shared/image-viewer';
import { formatPrice } from './shop-products';

interface ProductDialogData {
  product: ProductView;
  /** Quien mira puede comprarlo (con sesión y existencias). */
  canBuy: boolean;
}

/**
 * Ficha de un producto propio de una tienda (ADR-140): sus fotos, descripción, precio y el botón
 * de comprar. Devuelve `true` si se pulsa «Comprar».
 */
@Component({
  selector: 'hc-shop-product-dialog',
  imports: [MatDialogModule, MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ p.item.title }}</h2>
      <mat-dialog-content>
        @if (p.photoUrls.length) {
          <div class="photos">
            @for (url of p.photoUrls; track url; let first = $first) {
              <button
                type="button"
                class="photo"
                [class.main]="first"
                (click)="zoom(url)"
                [attr.aria-label]="t('shop.products.zoomPhoto')"
              >
                <img [src]="url" alt="" />
              </button>
            }
          </div>
        }
        <p class="price">
          <strong>{{ price() }}</strong>
          @if (p.condition) {
            · {{ t('market.conditions.' + p.condition) }}
          }
          · {{ t('shop.products.stockN', { count: p.stock }) }}
        </p>
        @if (p.description) {
          <p class="description">{{ p.description }}</p>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>{{ t('common.close') }}</button>
        @if (data.canBuy) {
          <button mat-flat-button type="button" (click)="ref.close(true)">
            <mat-icon>shopping_cart</mat-icon>{{ t('shopBuy.buy') }}
          </button>
        }
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .photos {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(72px, 1fr));
      gap: 8px;
    }
    .photo {
      padding: 0;
      border: 0;
      cursor: zoom-in;
      aspect-ratio: 1;
      border-radius: var(--hc-radius-sm);
      overflow: hidden;
      background: var(--mat-sys-surface-container);
      img {
        width: 100%;
        height: 100%;
        object-fit: contain;
      }
      &.main {
        grid-column: 1 / -1;
        aspect-ratio: 4 / 3;
      }
    }
    .price {
      margin: 12px 0 4px;
    }
    .description {
      white-space: pre-line;
      margin: 8px 0 0;
    }
  `,
})
export class ShopProductDialog {
  protected readonly data = inject<ProductDialogData>(MAT_DIALOG_DATA);
  protected readonly ref = inject<MatDialogRef<ShopProductDialog, boolean>>(MatDialogRef);
  private readonly viewer = inject(ImageViewerService);
  private readonly lang = inject(LanguageService);
  protected readonly p = this.data.product;

  protected price(): string {
    return formatPrice(this.p.priceCents, this.p.currency, this.lang.current());
  }

  protected zoom(url: string): void {
    this.viewer.open(this.p.photoUrls, url, this.p.item.title);
  }
}

/** Abre la ficha de un producto propio; `true` si se quiere comprar. */
export function openProductDialog(
  dialog: MatDialog,
  product: ProductView,
  canBuy: boolean,
): Promise<boolean> {
  const ref = dialog.open<ShopProductDialog, ProductDialogData, boolean>(ShopProductDialog, {
    data: { product, canBuy },
    width: '520px',
    maxWidth: '95vw',
  });
  return new Promise((resolve) => ref.afterClosed().subscribe((buy) => resolve(!!buy)));
}
