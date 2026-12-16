import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatRadioModule } from '@angular/material/radio';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';
import { Api } from '../api/api';
import { createShopOrder } from '../api/fn/reservations-controller/create-shop-order';
import { getShopSales } from '../api/fn/reservations-controller/get-shop-sales';
import { ReservationView } from '../api/models/reservation-view';
import { ShopSalesView } from '../api/models/shop-sales-view';
import { problemCode } from '../core/errors/problem';
import { LanguageService } from '../core/i18n/language.service';

export type Fulfilment = 'PICKUP' | 'SHIPPING';

/** Formas de pago válidas para cómo se entrega: en la tienda solo al recoger; contra reembolso solo con envío. */
export function methodsFor(accepted: string[], fulfilment: Fulfilment): string[] {
  return accepted.filter((m) =>
    fulfilment === 'PICKUP' ? m !== 'CASH_ON_DELIVERY' : m !== 'IN_STORE',
  );
}

/** Total del pedido: productos y, si se envía, el envío. */
export function orderTotal(
  priceCents: number,
  quantity: number,
  fulfilment: Fulfilment,
  shippingCents: number | null | undefined,
): number {
  return priceCents * quantity + (fulfilment === 'SHIPPING' ? (shippingCents ?? 0) : 0);
}

export interface BuyData {
  shopId: string;
  shopName: string;
  productId: string;
  title: string;
  priceCents: number;
  currency: string;
  stock: number;
}

/**
 * Comprar directamente en una tienda (ADR-107): cantidad, recoger o envío y forma de pago de las que
 * acepta la tienda. Se paga a la tienda; HobbyCenter no cobra nada.
 */
@Component({
  selector: 'hc-shop-buy-dialog',
  imports: [
    FormsModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatRadioModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('shopBuy.title', { title: data.title }) }}</h2>
      <mat-dialog-content>
        @if (error(); as code) {
          <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
        }
        @if (sales(); as s) {
          <div class="stack">
            <mat-form-field>
              <mat-label>{{ t('reservations.quantity') }}</mat-label>
              <mat-select [(ngModel)]="quantity" name="qty">
                @for (n of quantities; track n) {
                  <mat-option [value]="n">{{ n }}</mat-option>
                }
              </mat-select>
            </mat-form-field>

            <div class="group">
              <span class="label" id="buy-how">{{ t('shopBuy.how') }}</span>
              <mat-button-toggle-group
                aria-labelledby="buy-how"
                [value]="fulfilment()"
                (change)="setFulfilment($event.value)"
                hideSingleSelectionIndicator
              >
                <mat-button-toggle value="PICKUP"
                  ><mat-icon>storefront</mat-icon> {{ t('shopBuy.pickup') }}</mat-button-toggle
                >
                @if (s.ships) {
                  <mat-button-toggle value="SHIPPING"
                    ><mat-icon>local_shipping</mat-icon>
                    {{ t('shopBuy.shipping') }}</mat-button-toggle
                  >
                }
              </mat-button-toggle-group>
            </div>

            @if (methods().length) {
              <div class="group">
                <span class="label" id="buy-pay">{{ t('shopBuy.payWith') }}</span>
                <mat-radio-group
                  aria-labelledby="buy-pay"
                  class="methods"
                  [ngModel]="method()"
                  (ngModelChange)="method.set($event)"
                  name="method"
                >
                  @for (m of methods(); track m) {
                    <mat-radio-button [value]="m">{{ t('shopBuy.methods.' + m) }}</mat-radio-button>
                  }
                </mat-radio-group>
              </div>
            } @else {
              <p class="notice info">{{ t('shopBuy.noMethod') }}</p>
            }

            @if (fulfilment() === 'SHIPPING') {
              <fieldset class="address">
                <legend>{{ t('shopBuy.address') }}</legend>
                <mat-form-field>
                  <mat-label>{{ t('shopBuy.name') }}</mat-label>
                  <input matInput name="name" [(ngModel)]="shipName" maxlength="100" required />
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('shopBuy.street') }}</mat-label>
                  <textarea
                    matInput
                    name="address"
                    [(ngModel)]="shipAddress"
                    maxlength="300"
                    rows="2"
                    required
                  ></textarea>
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('shopBuy.phone') }}</mat-label>
                  <input matInput name="phone" type="tel" [(ngModel)]="shipPhone" maxlength="30" />
                </mat-form-field>
              </fieldset>
            }

            <mat-form-field>
              <mat-label>{{ t('reservations.note') }}</mat-label>
              <input matInput name="note" [(ngModel)]="note" maxlength="500" />
            </mat-form-field>

            <div class="summary">
              <span>{{ t('shopBuy.total') }}</span>
              <strong>{{ money(total()) }}</strong>
              @if (fulfilment() === 'SHIPPING') {
                <small>{{
                  s.shippingCents
                    ? t('shopBuy.withShipping', { cost: money(s.shippingCents) })
                    : t('shopBuy.shippingAgreed')
                }}</small>
              }
            </div>
            <p class="hint">{{ t('shopBuy.hint', { shop: data.shopName }) }}</p>
          </div>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button mat-flat-button type="button" [disabled]="!valid() || busy()" (click)="buy()">
          <mat-icon>shopping_cart_checkout</mat-icon>{{ t('shopBuy.confirm') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .stack {
      display: flex;
      flex-direction: column;
      gap: 16px;
      padding-top: 8px;
    }
    .group {
      display: flex;
      flex-direction: column;
      gap: 8px;
    }
    .label {
      font: var(--mat-sys-title-small);
    }
    .methods {
      display: flex;
      flex-direction: column;
      gap: 4px;
    }
    .address {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      padding: 12px 16px 0;
      margin: 0;
      display: flex;
      flex-direction: column;
      gap: 8px;
      legend {
        padding: 0 4px;
        font: var(--mat-sys-title-small);
      }
    }
    .summary {
      display: flex;
      flex-wrap: wrap;
      align-items: baseline;
      gap: 4px 12px;
      padding: 12px 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container);
      strong {
        font: var(--mat-sys-headline-small);
        color: var(--mat-sys-primary);
      }
      small {
        width: 100%;
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .hint {
      margin: 0;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
  `,
})
export class ShopBuyDialog {
  private readonly api = inject(Api);
  private readonly ref = inject(MatDialogRef<ShopBuyDialog, ReservationView>);
  private readonly language = inject(LanguageService);
  protected readonly data = inject<BuyData>(MAT_DIALOG_DATA);
  protected readonly sales = signal<ShopSalesView | null>(null);
  protected readonly fulfilment = signal<Fulfilment>('PICKUP');
  protected readonly method = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly quantities = Array.from(
    { length: Math.max(1, Math.min(this.data.stock, 20)) },
    (_, i) => i + 1,
  );
  protected quantity = 1;
  protected shipName = '';
  protected shipAddress = '';
  protected shipPhone = '';
  protected note = '';
  protected readonly methods = computed(() =>
    methodsFor(this.sales()?.paymentMethods ?? [], this.fulfilment()),
  );

  constructor() {
    this.api
      .invoke(getShopSales, { id: this.data.shopId })
      .then((s) => {
        this.sales.set(s);
        this.method.set(methodsFor(s.paymentMethods, 'PICKUP')[0] ?? null);
      })
      .catch((e) => this.error.set(problemCode(e)));
  }

  protected setFulfilment(f: Fulfilment): void {
    this.fulfilment.set(f);
    const options = this.methods();
    if (!options.includes(this.method() ?? '')) this.method.set(options[0] ?? null);
  }

  protected total(): number {
    return orderTotal(
      this.data.priceCents,
      this.quantity,
      this.fulfilment(),
      this.sales()?.shippingCents,
    );
  }

  protected money(cents: number): string {
    return new Intl.NumberFormat(this.language.current(), {
      style: 'currency',
      currency: this.data.currency,
    }).format(cents / 100);
  }

  protected valid(): boolean {
    if (!this.method()) return false;
    return this.fulfilment() === 'PICKUP' || (!!this.shipName.trim() && !!this.shipAddress.trim());
  }

  protected async buy(): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    const shipping = this.fulfilment() === 'SHIPPING';
    try {
      const order = await this.api.invoke(createShopOrder, {
        id: this.data.shopId,
        productId: this.data.productId,
        body: {
          quantity: this.quantity,
          fulfilment: this.fulfilment(),
          paymentMethod: this.method()!,
          shipName: shipping ? this.shipName.trim() : undefined,
          shipAddress: shipping ? this.shipAddress.trim() : undefined,
          shipPhone: shipping ? this.shipPhone.trim() || undefined : undefined,
          message: this.note.trim() || undefined,
        },
      });
      this.ref.close(order);
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.busy.set(false);
    }
  }
}

export function openBuyDialog(dialog: MatDialog, data: BuyData): Promise<ReservationView | null> {
  const ref = dialog.open<ShopBuyDialog, BuyData, ReservationView>(ShopBuyDialog, {
    data,
    width: '520px',
    maxWidth: '95vw',
  });
  return firstValueFrom(ref.afterClosed()).then((r) => r ?? null);
}
