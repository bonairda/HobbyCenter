import { Component, DestroyRef, inject, input, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getMySubscription } from '../../api/fn/billing-controller/get-my-subscription';
import { openBillingPortal } from '../../api/fn/billing-controller/open-billing-portal';
import { SubscriptionView } from '../../api/models/subscription-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';

/**
 * Suscripción (/settings/subscription): plan, estado, próxima renovación o fin y gestión en
 * el Customer Portal de Stripe. Al volver de Checkout (?checkout=success) espera a que el
 * webhook active Premium.
 */
@Component({
  selector: 'hc-subscription-settings',
  imports: [RouterLink, MatButtonModule, MatIconModule, MatProgressBarModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @if (waiting()) {
        <p class="notice info">{{ t('subscription.activating') }}</p>
        <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
      } @else if (checkout() === 'success' && sub()?.plan === 'PREMIUM') {
        <p class="notice success">
          <mat-icon inline>celebration</mat-icon> {{ t('subscription.welcome') }}
        </p>
      }
      @if (sub(); as s) {
        <section class="card">
          <div class="plan">
            <mat-icon [class.gold]="s.plan === 'PREMIUM'">{{
              s.plan === 'PREMIUM' ? 'workspace_premium' : 'person'
            }}</mat-icon>
            <div>
              <h2>{{ t('subscription.plan.' + s.plan) }}</h2>
              @if (s.status) {
                <p class="muted">{{ statusText(s) }}</p>
              } @else if (s.grantedByAdmin) {
                <p class="muted">
                  {{
                    s.grantedUntil
                      ? t('subscription.grantedUntil', { date: date(s.grantedUntil) })
                      : t('subscription.granted')
                  }}
                </p>
              } @else if (s.plan !== 'PREMIUM') {
                <p class="muted">{{ t('subscription.freeText') }}</p>
              }
            </div>
          </div>
          @if (s.promotionUntil) {
            <p class="notice info">
              {{ t('subscription.promotion', { date: date(s.promotionUntil) }) }}
            </p>
          }
          @if (s.status === 'past_due') {
            <p class="notice error">{{ t('subscription.pastDue') }}</p>
          }
          <div class="actions">
            @if (s.canManage) {
              <button mat-flat-button (click)="manage()" [disabled]="busy()">
                <mat-icon>credit_card</mat-icon>{{ t('subscription.manage') }}
              </button>
            }
            @if (s.plan !== 'PREMIUM') {
              <a mat-stroked-button routerLink="/premium"
                ><mat-icon>workspace_premium</mat-icon>{{ t('subscription.seePremium') }}</a
              >
            }
          </div>
          @if (s.canManage) {
            <p class="muted small">{{ t('subscription.manageHint') }}</p>
          }
        </section>
      }
    </ng-container>
  `,
  styles: `
    .card {
      max-width: 640px;
      padding: 20px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
    }
    .plan {
      display: flex;
      gap: 16px;
      align-items: center;
      mat-icon {
        font-size: 40px;
        width: 40px;
        height: 40px;
      }
      h2 {
        margin: 0;
        font: var(--mat-sys-title-large);
      }
      p {
        margin: 4px 0 0;
      }
    }
    .gold {
      color: #b8860b;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin: 16px 0 8px;
    }
    .notice.success {
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
    .notice.error {
      background: var(--mat-sys-error-container);
      color: var(--mat-sys-on-error-container);
    }
  `,
})
export class SubscriptionSettings implements OnInit {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly language = inject(LanguageService);
  /** ?checkout=success al volver de Stripe. */
  readonly checkout = input<string>();
  protected readonly sub = signal<SubscriptionView | null>(null);
  protected readonly waiting = signal(false);
  protected readonly busy = signal(false);
  private timer: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.timer));
  }

  ngOnInit(): void {
    this.load(this.checkout() === 'success' ? 15 : 0);
  }

  /** Con {@code retries}, vuelve a preguntar cada 2 s hasta que el webhook active Premium. */
  private load(retries: number): void {
    this.api.invoke(getMySubscription).then((s) => {
      this.sub.set(s);
      if (s.plan !== 'PREMIUM' && retries > 0) {
        this.waiting.set(true);
        this.timer = setTimeout(() => this.load(retries - 1), 2000);
      } else {
        this.waiting.set(false);
        if (s.plan === 'PREMIUM' && this.checkout() === 'success') {
          void this.auth.loadMe().catch(() => undefined);
        }
      }
    });
  }

  protected date(iso: string | null | undefined): string {
    return iso
      ? new Date(iso).toLocaleDateString(this.language.current(), { dateStyle: 'long' })
      : '';
  }

  protected statusText(s: SubscriptionView): string {
    const end = this.date(s.currentPeriodEnd);
    const interval = s.interval ? this.i18n.translate('subscription.interval.' + s.interval) : '';
    if (s.status === 'trialing') {
      return this.i18n.translate('subscription.trialing', {
        date: this.date(s.trialEnd ?? s.currentPeriodEnd),
      });
    }
    if (s.status === 'active' && s.cancelAtPeriodEnd) {
      return this.i18n.translate('subscription.cancels', { date: end });
    }
    if (s.status === 'active') {
      return this.i18n.translate('subscription.renews', { date: end, interval });
    }
    return this.i18n.translate('subscription.status.' + s.status);
  }

  protected manage(): void {
    this.busy.set(true);
    this.api
      .invoke(openBillingPortal)
      .then((r) => (window.location.href = r.url))
      .catch((e) => {
        this.busy.set(false);
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
      });
  }
}
