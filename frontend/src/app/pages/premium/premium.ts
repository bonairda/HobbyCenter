import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { CurrencyPipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getMySubscription } from '../../api/fn/billing-controller/get-my-subscription';
import { listPublicPlans } from '../../api/fn/entitlements-controller/list-public-plans';
import { openBillingPortal } from '../../api/fn/billing-controller/open-billing-portal';
import { startCheckout } from '../../api/fn/billing-controller/start-checkout';
import { PublicPlanView } from '../../api/models/public-plan-view';
import { SubscriptionView } from '../../api/models/subscription-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';

/** Features que se comparan, en este orden (las claves de la API). */
const FEATURES = [
  'collection.max_items',
  'lists.max_lists',
  'lists.max_items_per_list',
  'dashboard.max_dashboards',
  'files.max_storage_mb',
  'community.max_owned',
  'content.max_proposals_per_day',
  'marketplace.max_active_listings',
  'dashboard.premium_themes',
  'profile.supporter_badge',
  'stats.advanced',
  'ai.assist',
  'ai.daily_requests',
  'early_access',
];

type Interval = 'month' | 'year';

/**
 * Planes (/premium, ADR-051): comparación del gratuito con Premium, precio mensual o anual
 * y alta con Stripe Checkout (prueba gratuita la primera vez). Si ya es Premium, enlaza a
 * la gestión de la suscripción.
 */
@Component({
  selector: 'hc-premium',
  imports: [
    CurrencyPipe,
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatIconModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <header class="hero">
        <mat-icon class="crown">workspace_premium</mat-icon>
        <h1 class="page-title">{{ t('premium.title') }}</h1>
        <p class="lead">{{ t('premium.lead') }}</p>
      </header>

      @if (checkout() === 'cancelled') {
        <p class="notice info">{{ t('premium.cancelled') }}</p>
      }
      @if (sub()?.promotionUntil; as until) {
        <p class="notice info">
          <mat-icon inline>celebration</mat-icon>
          {{ t('premium.promotion', { date: date(until) }) }}
        </p>
      }

      @if (premium(); as p) {
        <div class="toggle">
          <mat-button-toggle-group
            [value]="interval()"
            (change)="interval.set($event.value)"
            [attr.aria-label]="t('premium.interval')"
          >
            <mat-button-toggle value="month">{{ t('premium.monthly') }}</mat-button-toggle>
            <mat-button-toggle value="year"
              >{{ t('premium.yearly') }}
              <span class="save">{{
                t('premium.save', { percent: savings() })
              }}</span></mat-button-toggle
            >
          </mat-button-toggle-group>
        </div>

        <div class="plans">
          @for (plan of plans(); track plan.code) {
            <section class="plan" [class.featured]="plan.code === 'PREMIUM'">
              <h2>{{ plan.name }}</h2>
              <p class="price">
                @if (plan.priceMonthlyCents) {
                  @if (interval() === 'month') {
                    <strong>{{
                      plan.priceMonthlyCents / 100
                        | currency: plan.currency ?? 'EUR' : 'symbol' : '1.2-2' : language.current()
                    }}</strong>
                    <span>{{ t('premium.perMonth') }}</span>
                  } @else {
                    <strong>{{
                      (plan.priceYearlyCents ?? 0) / 100
                        | currency: plan.currency ?? 'EUR' : 'symbol' : '1.2-2' : language.current()
                    }}</strong>
                    <span>{{ t('premium.perYear') }}</span>
                  }
                } @else {
                  <strong>{{
                    0 | currency: plan.currency ?? 'EUR' : 'symbol' : '1.0-0' : language.current()
                  }}</strong>
                }
              </p>
              <ul>
                @for (key of features; track key) {
                  @let f = feature(plan, key);
                  <li [class.off]="!f.enabled">
                    <mat-icon inline>{{ f.enabled ? 'check' : 'remove' }}</mat-icon>
                    <span>{{ line(t('premium.features.' + key, { value: f.label })) }}</span>
                  </li>
                }
              </ul>
              @if (plan.code === 'PREMIUM') {
                <div class="cta">
                  @if (isPremium()) {
                    <p class="muted">{{ t('premium.current') }}</p>
                    @if (sub()?.canManage) {
                      <button mat-stroked-button (click)="manage()" [disabled]="busy()">
                        {{ t('premium.manage') }}
                      </button>
                    }
                  } @else if (!auth.isAuthenticated()) {
                    <a mat-flat-button routerLink="/login">{{ t('premium.loginToSubscribe') }}</a>
                  } @else if (sub() && !sub()!.billingEnabled) {
                    <p class="muted">{{ t('premium.unavailable') }}</p>
                  } @else {
                    <button mat-flat-button (click)="subscribe()" [disabled]="busy()">
                      {{
                        sub()?.trialAvailable
                          ? t('premium.startTrial', { days: sub()!.trialDays })
                          : t('premium.subscribe')
                      }}
                    </button>
                    <p class="muted small">{{ t('premium.terms') }}</p>
                  }
                </div>
              }
            </section>
          }
        </div>
      }
      <p class="muted small footnote">{{ t('premium.footnote') }}</p>
    </ng-container>
  `,
  styles: `
    .hero {
      text-align: center;
      margin-bottom: 16px;
    }
    .hero .page-title::after {
      inset-inline: 0;
      margin-inline: auto;
    }
    .crown {
      font-size: 48px;
      width: 48px;
      height: 48px;
      color: #b8860b;
    }
    .lead {
      max-width: 640px;
      margin: 0 auto;
      color: var(--mat-sys-on-surface-variant);
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .toggle {
      display: flex;
      justify-content: center;
      margin: 16px 0;
    }
    .save {
      font: var(--mat-sys-label-small);
      margin-left: 4px;
      color: var(--mat-sys-primary);
    }
    .plans {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(260px, 1fr));
      gap: 16px;
      max-width: 820px;
      margin: 0 auto;
    }
    .plan {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      padding: 20px;
      display: flex;
      flex-direction: column;
    }
    .plan.featured {
      border: 2px solid var(--mat-sys-primary);
      background: var(--mat-sys-surface-container-low);
    }
    h2 {
      font: var(--mat-sys-headline-small);
      margin: 0;
    }
    .price {
      margin: 8px 0 16px;
      strong {
        font: var(--mat-sys-display-small);
      }
      span {
        margin-left: 4px;
        color: var(--mat-sys-on-surface-variant);
      }
    }
    ul {
      list-style: none;
      padding: 0;
      margin: 0 0 16px;
      flex: 1;
      li {
        display: flex;
        gap: 8px;
        align-items: flex-start;
        padding: 4px 0;
      }
      li.off {
        color: var(--mat-sys-on-surface-variant);
        opacity: 0.7;
      }
    }
    .cta {
      display: flex;
      flex-direction: column;
      gap: 8px;
    }
    .footnote {
      text-align: center;
      margin-top: 24px;
    }
  `,
})
export class Premium implements OnInit {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly auth = inject(AuthService);
  protected readonly language = inject(LanguageService);
  /** ?checkout=cancelled al volver de Stripe sin pagar. */
  readonly checkout = input<string>();
  protected readonly plans = signal<PublicPlanView[]>([]);
  protected readonly sub = signal<SubscriptionView | null>(null);
  protected readonly interval = signal<Interval>('year');
  protected readonly busy = signal(false);
  protected readonly features = FEATURES;
  protected readonly premium = computed(
    () => this.plans().find((p) => p.code === 'PREMIUM') ?? null,
  );
  protected readonly isPremium = computed(() => this.sub()?.plan === 'PREMIUM');
  protected readonly savings = computed(() => {
    const p = this.premium();
    if (!p?.priceMonthlyCents || !p.priceYearlyCents) return 0;
    return Math.round((1 - p.priceYearlyCents / (p.priceMonthlyCents * 12)) * 100);
  });

  ngOnInit(): void {
    // Tienda Pro tiene su propia página (/shops/pro)
    this.api
      .invoke(listPublicPlans)
      .then((p) => this.plans.set(p.filter((plan) => plan.code !== 'SHOP_PRO')));
    if (this.auth.isAuthenticated()) {
      this.api.invoke(getMySubscription).then((s) => this.sub.set(s));
    }
  }

  /** Lo que el plan no incluye va sin cifra: tampoco con los dos puntos. */
  protected line(text: string): string {
    return text.replace(/:\s*$/, '');
  }

  protected feature(plan: PublicPlanView, key: string): { enabled: boolean; label: string } {
    const f = plan.features.find((x) => x.key === key);
    if (!f || !f.enabled) return { enabled: false, label: '' };
    if (f.type !== 'LIMIT') return { enabled: true, label: '' };
    if (f.limit === null || f.limit === undefined)
      return { enabled: true, label: this.i18n.translate('premium.unlimited') };
    const n =
      key === 'files.max_storage_mb' && f.limit >= 1024
        ? `${f.limit / 1024} GB`
        : key === 'files.max_storage_mb'
          ? `${f.limit} MB`
          : f.limit.toLocaleString(this.language.current());
    return { enabled: true, label: n };
  }

  protected date(iso: string): string {
    return new Date(iso).toLocaleDateString(this.language.current(), { dateStyle: 'long' });
  }

  protected subscribe(): void {
    this.busy.set(true);
    this.api
      .invoke(startCheckout, { body: { interval: this.interval() } })
      .then((r) => (window.location.href = r.url))
      .catch((e) => {
        this.busy.set(false);
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
      });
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
