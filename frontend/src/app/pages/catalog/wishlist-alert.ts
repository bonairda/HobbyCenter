import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getMyWishlistAlert } from '../../api/fn/collection-controller/get-my-wishlist-alert';
import { saveMyWishlistAlert } from '../../api/fn/collection-controller/save-my-wishlist-alert';
import { problemKey } from '../../core/errors/problem';

/**
 * Alerta de la lista de deseos de un item (ADR-095): avisar cuando aparezca a la venta en el mercado
 * o en una tienda (o baje de precio), y si se quiere, solo por debajo de un precio máximo.
 */
@Component({
  selector: 'hc-wishlist-alert',
  imports: [
    FormsModule,
    MatFormFieldModule,
    MatInputModule,
    MatSlideToggleModule,
    TranslocoDirective,
  ],
  template: `
    <div class="alert" *transloco="let t">
      <mat-slide-toggle [checked]="enabled()" (change)="toggle($event.checked)">
        {{ t('wishlistAlert.notify') }}
      </mat-slide-toggle>
      @if (enabled()) {
        <mat-form-field subscriptSizing="dynamic" class="max">
          <mat-label>{{ t('wishlistAlert.maxPrice') }}</mat-label>
          <input
            matInput
            type="number"
            min="0"
            step="0.01"
            inputmode="decimal"
            [ngModel]="max()"
            (ngModelChange)="draft = $event"
            (blur)="saveMax()"
            (keydown.enter)="saveMax()"
          />
          <span matTextSuffix>{{ currency() }}</span>
          <mat-hint>{{ t('wishlistAlert.maxHint') }}</mat-hint>
        </mat-form-field>
      }
    </div>
  `,
  styles: `
    .alert {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 16px;
      margin-top: 8px;
    }
    .max {
      width: min(260px, 100%);
    }
  `,
})
export class WishlistAlert {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  readonly itemId = input.required<string>();
  protected readonly enabled = signal(true);
  /** Precio máximo en unidades (p. ej. 20.5), o null. */
  protected readonly max = signal<number | null>(null);
  protected readonly currency = signal('EUR');
  protected draft: number | string | null = null;

  constructor() {
    effect(() => {
      const itemId = this.itemId();
      untracked(() =>
        this.api
          .invoke(getMyWishlistAlert, { itemId })
          .then((a) => {
            this.enabled.set(a.enabled);
            this.max.set(a.maxPriceCents == null ? null : a.maxPriceCents / 100);
            this.currency.set(a.currency);
            this.draft = this.max();
          })
          .catch(() => undefined),
      );
    });
  }

  protected toggle(on: boolean): void {
    this.enabled.set(on);
    void this.persist();
  }

  protected saveMax(): void {
    const value = this.draft === '' || this.draft == null ? null : Number(this.draft);
    if (value !== null && (!Number.isFinite(value) || value <= 0)) return;
    if (value === this.max()) return;
    this.max.set(value);
    void this.persist();
  }

  private async persist(): Promise<void> {
    const max = this.max();
    try {
      await this.api.invoke(saveMyWishlistAlert, {
        itemId: this.itemId(),
        body: {
          enabled: this.enabled(),
          maxPriceCents: max == null ? undefined : Math.round(max * 100),
          currency: this.currency(),
        },
      });
      this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2000 });
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    }
  }
}
