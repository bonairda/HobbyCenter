import { DatePipe } from '@angular/common';
import { Component, inject, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../api/api';
import { cancelDonation } from '../api/fn/donations-controller/cancel-donation';
import { confirmDonationReceived } from '../api/fn/donations-controller/confirm-donation-received';
import { decideDonation } from '../api/fn/donations-controller/decide-donation';
import { DonationView } from '../api/models/donation-view';
import { MyItems } from '../core/collection/my-items.service';
import { problemKey } from '../core/errors/problem';

/**
 * Donaciones de una lista (ADR-167). Quien la recibe confirma que le ha llegado o la cancela; quien
 * la da puede cancelarla diciendo si aún la tiene, y si la cancela la otra persona, decide después
 * si vuelve a su colección o se queda fuera.
 */
@Component({
  selector: 'hc-list-donations',
  imports: [DatePipe, MatButtonModule, MatIconModule, MatMenuModule, TranslocoDirective],
  template: `
    @if (donations().length) {
      <section class="donations" *transloco="let t" aria-labelledby="donations-title">
        <h2 id="donations-title">{{ t('donations.title') }}</h2>
        <ul>
          @for (d of donations(); track d.id) {
            <li [class.done]="d.status !== 'PENDING'">
              <mat-icon class="kind" aria-hidden="true">volunteer_activism</mat-icon>
              <div class="text">
                <strong>{{ d.itemTitle }}</strong>
                <small>
                  {{ d.mine ? t('donations.byMe') : '@' + d.donorUsername }} ·
                  {{ t('donations.status.' + d.status) }} · {{ d.createdAt | date: 'shortDate' }}
                </small>
                @if (d.needsDecision) {
                  <small class="ask">{{ t('donations.stillHaveQuestion') }}</small>
                }
              </div>
              <div class="actions">
                @if (d.canConfirm) {
                  <button mat-flat-button [disabled]="busy()" (click)="received(d)">
                    <mat-icon>inventory</mat-icon>{{ t('donations.received') }}
                  </button>
                  <button mat-button [disabled]="busy()" (click)="cancel(d, undefined)">
                    {{ t('donations.cancel') }}
                  </button>
                } @else if (d.mine && d.status === 'PENDING') {
                  <button mat-button [disabled]="busy()" [matMenuTriggerFor]="cancelMenu">
                    {{ t('donations.cancel') }}
                  </button>
                  <mat-menu #cancelMenu="matMenu">
                    <button mat-menu-item (click)="cancel(d, true)">
                      <mat-icon>undo</mat-icon>{{ t('donations.cancelKeep') }}
                    </button>
                    <button mat-menu-item (click)="cancel(d, false)">
                      <mat-icon>remove_circle_outline</mat-icon>{{ t('donations.cancelGone') }}
                    </button>
                  </mat-menu>
                } @else if (d.needsDecision) {
                  <button mat-flat-button [disabled]="busy()" (click)="decide(d, true)">
                    {{ t('donations.stillHaveYes') }}
                  </button>
                  <button mat-button [disabled]="busy()" (click)="decide(d, false)">
                    {{ t('donations.stillHaveNo') }}
                  </button>
                }
              </div>
            </li>
          }
        </ul>
      </section>
    }
  `,
  styles: `
    .donations {
      margin: 16px 0 24px;
      padding: 12px 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
    }
    h2 {
      font: var(--mat-sys-title-medium);
      margin: 0 0 8px;
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    li {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 12px;
      padding: 8px 0;
      border-top: 1px solid var(--mat-sys-outline-variant);
      &.done .text {
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .kind {
      color: var(--mat-sys-primary);
    }
    .text {
      flex: 1;
      min-width: 160px;
      display: flex;
      flex-direction: column;
    }
    small {
      color: var(--mat-sys-on-surface-variant);
    }
    .ask {
      color: var(--mat-sys-primary);
      font-weight: 600;
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
  `,
})
export class ListDonations {
  readonly donations = input<DonationView[]>([]);
  /** Algo ha cambiado: la página vuelve a pedir las donaciones. */
  readonly changed = output<void>();
  private readonly api = inject(Api);
  private readonly mine = inject(MyItems);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly busy = signal(false);

  protected received(d: DonationView): void {
    void this.run(this.api.invoke(confirmDonationReceived, { id: d.id }), 'donations.receivedDone');
  }

  /** Quien la recibe la cancela sin más; quien la da dice si aún la tiene. */
  protected cancel(d: DonationView, stillHas: boolean | undefined): void {
    void this.run(
      this.api.invoke(cancelDonation, {
        id: d.id,
        body: stillHas === undefined ? {} : { stillHas },
      }),
      'donations.cancelled',
    );
  }

  protected decide(d: DonationView, stillHas: boolean): void {
    void this.run(
      this.api.invoke(decideDonation, { id: d.id, body: { stillHas } }),
      stillHas ? 'donations.backInCollection' : 'donations.leftOut',
    );
  }

  private async run(call: Promise<unknown>, done: string): Promise<void> {
    this.busy.set(true);
    try {
      await call;
      this.snack.open(this.i18n.translate(done), undefined, { duration: 3000 });
      void this.mine.reload();
      this.changed.emit();
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
    } finally {
      this.busy.set(false);
    }
  }
}
