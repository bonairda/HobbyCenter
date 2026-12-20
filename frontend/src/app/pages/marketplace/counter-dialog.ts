import { Component, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';
import { CounterRequest } from '../../api/models/counter-request';
import { OfferView } from '../../api/models/offer-view';

/** @param available unidades que quedan en el anuncio; @param previous la oferta, ya escrita */
export interface CounterData {
  offer: OfferView;
  available: number;
  previous: string;
}

/** Contraoferta: parte de lo que se ofreció y deja explicarla. */
@Component({
  selector: 'hc-counter-dialog',
  imports: [
    FormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('market.counter') }}</h2>
      <form (submit)="$event.preventDefault(); accept()">
        <mat-dialog-content class="content">
          <p class="muted">{{ t('market.counterPrevious', { offer: data.previous }) }}</p>
          <mat-form-field>
            <mat-label>{{
              t('market.counterPrompt', { currency: data.offer.currency })
            }}</mat-label>
            <input
              matInput
              type="number"
              min="0"
              step="0.01"
              name="amount"
              cdkFocusInitial
              [(ngModel)]="amount"
            />
          </mat-form-field>
          @if (data.available > 1) {
            <mat-form-field>
              <mat-label>{{ t('market.units') }}</mat-label>
              <input
                matInput
                type="number"
                min="1"
                [max]="data.available"
                name="quantity"
                [(ngModel)]="quantity"
              />
              <mat-hint>{{ t('market.unitsLeft', { count: data.available }) }}</mat-hint>
            </mat-form-field>
          }
          <mat-form-field>
            <mat-label>{{ t('market.message') }}</mat-label>
            <textarea
              matInput
              name="message"
              rows="3"
              maxlength="1000"
              [(ngModel)]="message"
            ></textarea>
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button mat-button type="button" [mat-dialog-close]="null">
            {{ t('common.cancel') }}
          </button>
          <button mat-flat-button type="submit" [disabled]="!valid()">
            {{ t('market.sendCounter') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      min-width: min(380px, 75vw);
    }
    .muted {
      margin: 0 0 12px;
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class CounterDialog {
  private readonly ref = inject(MatDialogRef<CounterDialog, CounterRequest | null>);
  protected readonly data = inject<CounterData>(MAT_DIALOG_DATA);
  protected amount: number | null =
    this.data.offer.amountCents === null || this.data.offer.amountCents === undefined
      ? null
      : this.data.offer.amountCents / 100;
  protected quantity = this.data.offer.quantity;
  protected message = '';

  protected valid(): boolean {
    const amount = this.amount === null ? NaN : Number(this.amount);
    const quantity = Number(this.quantity);
    return amount >= 0 && quantity >= 1 && quantity <= Math.max(1, this.data.available);
  }

  protected accept(): void {
    if (!this.valid()) return;
    this.ref.close({
      amountCents: Math.round(Number(this.amount) * 100),
      quantity: Number(this.quantity),
      message: this.message.trim() || undefined,
    });
  }
}
