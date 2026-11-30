import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../api/api';
import { getProtectedPayment } from '../api/fn/protected-payments-controller/get-protected-payment';
import { getProtectedPaymentsConfig } from '../api/fn/protected-payments-controller/get-protected-payments-config';
import { startProtectedPayment } from '../api/fn/protected-payments-controller/start-protected-payment';
import { ProtectedPaymentView } from '../api/models/protected-payment-view';
import { ProtectedPaymentsConfigView } from '../api/models/protected-payments-config-view';
import { TransactionView } from '../api/models/transaction-view';
import { problemCode } from '../core/errors/problem';

/** ¿Puede el comprador pagar esta transacción con pago protegido? */
export function canPayProtected(
  config: ProtectedPaymentsConfigView | null,
  tx: Pick<TransactionView, 'role' | 'status' | 'amountCents'>,
  payment: ProtectedPaymentView | null,
): boolean {
  return (
    !!config?.enabled &&
    tx.role === 'BUYER' &&
    tx.status === 'AGREED' &&
    (tx.amountCents ?? 0) > 0 &&
    (!payment || payment.status === 'CANCELLED' || payment.status === 'FAILED')
  );
}

/**
 * Pago protegido de una transacción (ADR-106). PREPARADO Y OCULTO: mientras el servidor diga que no
 * está activo (ahora siempre), no se pinta nada.
 */
@Component({
  selector: 'hc-protected-payment',
  imports: [MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    @if (config()?.enabled) {
      <section class="box" *transloco="let t">
        <h2><mat-icon>verified_user</mat-icon> {{ t('protectedPay.title') }}</h2>
        @if (error(); as code) {
          <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
        }
        @if (payment(); as p) {
          <p>{{ t('protectedPay.status.' + p.status) }}</p>
        }
        @if (canPay()) {
          <p class="muted">
            {{ t('protectedPay.lead', { fee: config()!.feePercent, days: config()!.holdDays }) }}
          </p>
          <button mat-flat-button type="button" [disabled]="busy()" (click)="pay()">
            <mat-icon>lock</mat-icon>{{ t('protectedPay.pay') }}
          </button>
        }
      </section>
    }
  `,
  styles: `
    h2 {
      display: flex;
      align-items: center;
      gap: 8px;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class ProtectedPayment {
  private readonly api = inject(Api);
  readonly tx = input.required<TransactionView>();
  protected readonly config = signal<ProtectedPaymentsConfigView | null>(null);
  protected readonly payment = signal<ProtectedPaymentView | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  constructor() {
    effect(() => {
      const tx = this.tx();
      untracked(() => this.load(tx.id));
    });
  }

  protected canPay(): boolean {
    return canPayProtected(this.config(), this.tx(), this.payment());
  }

  protected async pay(): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      const p = await this.api.invoke(startProtectedPayment, {
        id: this.tx().id,
        body: { returnUrl: location.href },
      });
      if (p.checkoutUrl) location.assign(p.checkoutUrl);
      else this.payment.set(p);
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.busy.set(false);
    }
  }

  private async load(txId: string): Promise<void> {
    try {
      const config = await this.api.invoke(getProtectedPaymentsConfig, {});
      this.config.set(config);
      if (!config.enabled) return;
      this.payment.set((await this.api.invoke(getProtectedPayment, { id: txId })) ?? null);
    } catch {
      this.config.set(null);
    }
  }
}
