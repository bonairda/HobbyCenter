import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getShopSalesSettings } from '../../api/fn/reservations-controller/get-shop-sales-settings';
import { updateShopSales } from '../../api/fn/reservations-controller/update-shop-sales';
import { problemKey } from '../../core/errors/problem';

export const PAYMENT_METHODS = ['IN_STORE', 'CASH_ON_DELIVERY', 'BIZUM', 'TRANSFER'];

/** Venta directa de una tienda (ADR-107): formas de pago, envíos y su coste, e instrucciones de pago. */
@Component({
  selector: 'hc-shop-sales',
  imports: [
    FormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    MatSlideToggleModule,
    TranslocoDirective,
  ],
  template: `
    @if (loaded()) {
      <section class="sales" *transloco="let t" aria-labelledby="sales-title">
        <h2 id="sales-title">{{ t('shopSales.title') }}</h2>
        <p class="muted">{{ t('shopSales.lead') }}</p>
        <form class="stack" (ngSubmit)="save()">
          <fieldset>
            <legend>{{ t('shopSales.methods') }}</legend>
            @for (m of methods; track m) {
              <mat-checkbox [checked]="selected().has(m)" (change)="toggle(m, $event.checked)">{{
                t('shopBuy.methods.' + m)
              }}</mat-checkbox>
            }
          </fieldset>
          <mat-slide-toggle name="ships" [(ngModel)]="ships">{{
            t('shopSales.ships')
          }}</mat-slide-toggle>
          @if (ships) {
            <mat-form-field class="cost">
              <mat-label>{{ t('shopSales.shippingCost') }}</mat-label>
              <input
                matInput
                type="number"
                min="0"
                step="0.01"
                name="cost"
                [(ngModel)]="shippingEuros"
              />
              <span matTextSuffix>€</span>
            </mat-form-field>
          }
          @if (!ships && selected().has('CASH_ON_DELIVERY')) {
            <p class="notice warning">{{ t('shopSales.codNeedsShipping') }}</p>
          }
          <mat-form-field>
            <mat-label>{{ t('shopSales.instructions') }}</mat-label>
            <textarea
              matInput
              name="instructions"
              rows="3"
              maxlength="500"
              [(ngModel)]="instructions"
            ></textarea>
            <mat-hint>{{ t('shopSales.instructionsHint') }}</mat-hint>
          </mat-form-field>
          <div class="save-bar">
            <button mat-flat-button type="submit" [disabled]="busy() || selected().size === 0">
              {{ t('shopSales.save') }}
            </button>
          </div>
        </form>
      </section>
    }
  `,
  styles: `
    .sales {
      max-width: 760px;
      margin-top: 32px;
      padding-top: 24px;
      border-top: 1px solid var(--mat-sys-outline-variant);
      h2 {
        font: var(--mat-sys-title-large);
        margin: 0 0 4px;
      }
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
      margin: 0 0 16px;
    }
    .stack {
      display: flex;
      flex-direction: column;
      gap: 16px;
    }
    fieldset {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      padding: 8px 16px 12px;
      margin: 0;
      display: flex;
      flex-direction: column;
      gap: 4px;
      legend {
        padding: 0 4px;
        font: var(--mat-sys-title-small);
      }
    }
    .cost {
      max-width: 240px;
    }
  `,
})
export class ShopSales {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  readonly shopId = input.required<string>();
  protected readonly methods = PAYMENT_METHODS;
  protected readonly selected = signal<Set<string>>(new Set());
  protected readonly loaded = signal(false);
  protected readonly busy = signal(false);
  protected ships = false;
  protected shippingEuros: number | null = null;
  protected instructions = '';

  constructor() {
    effect(() => {
      const id = this.shopId();
      untracked(() =>
        this.api.invoke(getShopSalesSettings, { id }).then((s) => {
          this.selected.set(new Set(s.paymentMethods));
          this.ships = s.ships;
          this.shippingEuros = s.shippingCents == null ? null : s.shippingCents / 100;
          this.instructions = s.paymentInstructions ?? '';
          this.loaded.set(true);
        }),
      );
    });
  }

  protected toggle(m: string, on: boolean): void {
    const next = new Set(this.selected());
    if (on) next.add(m);
    else next.delete(m);
    this.selected.set(next);
  }

  protected async save(): Promise<void> {
    this.busy.set(true);
    try {
      await this.api.invoke(updateShopSales, {
        id: this.shopId(),
        body: {
          paymentMethods: [...this.selected()],
          ships: this.ships,
          shippingCents:
            this.ships && this.shippingEuros != null && `${this.shippingEuros}` !== ''
              ? Math.round(this.shippingEuros * 100)
              : undefined,
          paymentInstructions: this.instructions.trim() || undefined,
        },
      });
      this.snack.open(this.i18n.translate('shopSales.saved'), undefined, { duration: 2500 });
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    } finally {
      this.busy.set(false);
    }
  }
}
