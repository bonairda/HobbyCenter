import { KeepTab } from '../../shared/back-link';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { CurrencyPipe, DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatIconModule } from '@angular/material/icon';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTabsModule } from '@angular/material/tabs';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listFeatures } from '../../api/fn/entitlements-controller/list-features';
import { listPlans } from '../../api/fn/entitlements-controller/list-plans';
import { listSubscriptions } from '../../api/fn/billing-controller/list-subscriptions';
import { updatePlanFeature } from '../../api/fn/entitlements-controller/update-plan-feature';
import { AdminSubscriptionsView } from '../../api/models/admin-subscriptions-view';
import { FeatureView } from '../../api/models/feature-view';
import { PlanView } from '../../api/models/plan-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';

const PAGE = 50;

/**
 * Planes y suscripciones (/admin/billing, ADR-052): qué da cada plan (features y límites,
 * con efecto inmediato) y las suscripciones de Stripe con su estado. Los precios no se
 * editan aquí: van con los precios de Stripe.
 */
@Component({
  selector: 'hc-admin-billing',
  imports: [
    KeepTab,
    CurrencyPipe,
    DatePipe,
    RouterLink,
    MatButtonModule,
    MatChipsModule,
    MatIconModule,
    MatSlideToggleModule,
    MatTabsModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.billing.title') }}</h1>
      <mat-tab-group hcKeepTab animationDuration="0ms" (selectedIndexChange)="onTab($event)">
        <mat-tab [label]="t('admin.billing.plans')">
          <p class="muted">
            {{ t(canWrite() ? 'admin.billing.plansLead' : 'admin.billing.plansReadOnly') }}
          </p>
          <div class="table-wrap">
            <table class="table">
              <thead>
                <tr>
                  <th>{{ t('admin.billing.feature') }}</th>
                  @for (p of plans(); track p.code) {
                    <th>
                      {{ p.code }}
                      @if (!p.active) {
                        <span class="tag">{{ t('admin.billing.inactive') }}</span>
                      }
                      <div class="price">
                        @if (p.priceMonthlyCents) {
                          {{
                            p.priceMonthlyCents / 100
                              | currency
                                : p.currency ?? 'EUR'
                                : 'symbol'
                                : '1.2-2'
                                : language.current()
                          }}
                          ·
                          {{
                            (p.priceYearlyCents ?? 0) / 100
                              | currency
                                : p.currency ?? 'EUR'
                                : 'symbol'
                                : '1.2-2'
                                : language.current()
                          }}
                        } @else {
                          {{ t('admin.billing.free') }}
                        }
                      </div>
                    </th>
                  }
                </tr>
              </thead>
              <tbody>
                @for (f of features(); track f.key) {
                  <tr>
                    <td>
                      <code>{{ f.key }}</code>
                      <div class="muted small">{{ f.description }}</div>
                    </td>
                    @for (p of plans(); track p.code) {
                      @let v = value(p, f.key);
                      <td>
                        <div class="cell">
                          <mat-slide-toggle
                            [checked]="v.enabled"
                            [disabled]="!canWrite() || saving()"
                            (change)="save(p, f, $event.checked, v.limit)"
                            [aria-label]="p.code + ' ' + f.key"
                          />
                          @if (f.type === 'LIMIT' && v.enabled) {
                            <input
                              class="limit"
                              type="number"
                              min="0"
                              [value]="v.limit ?? ''"
                              [placeholder]="t('admin.billing.unlimited')"
                              [disabled]="!canWrite() || saving()"
                              (change)="saveLimit(p, f, $any($event.target).value)"
                              [attr.aria-label]="
                                t('admin.billing.limitFor', { plan: p.code, feature: f.key })
                              "
                            />
                          }
                        </div>
                      </td>
                    }
                  </tr>
                }
              </tbody>
            </table>
          </div>
        </mat-tab>

        <mat-tab [label]="t('admin.billing.subscriptions')">
          @if (subs(); as s) {
            <mat-chip-listbox [attr.aria-label]="t('admin.billing.status')" class="filters">
              <mat-chip-option [selected]="!status()" (click)="filter(null)"
                >{{ t('admin.billing.all') }} ({{ totalCount() }})</mat-chip-option
              >
              @for (c of s.counts; track c.status) {
                <mat-chip-option [selected]="status() === c.status" (click)="filter(c.status)">
                  {{ t('subscription.statusName.' + c.status) }} ({{ c.count }})
                </mat-chip-option>
              }
            </mat-chip-listbox>
            <div class="table-wrap">
              <table class="table">
                <thead>
                  <tr>
                    <th>{{ t('admin.billing.user') }}</th>
                    <th>{{ t('admin.billing.status') }}</th>
                    <th>{{ t('admin.billing.interval') }}</th>
                    <th>{{ t('admin.billing.periodEnd') }}</th>
                    <th>{{ t('admin.billing.updated') }}</th>
                  </tr>
                </thead>
                <tbody>
                  @for (r of s.content; track r.id) {
                    <tr>
                      <td>
                        @if (r.username) {
                          <a [routerLink]="['/u', r.username]">&#64;{{ r.username }}</a>
                          <div class="muted small">{{ r.email }}</div>
                        } @else {
                          <span class="muted">{{ t('admin.billing.deletedUser') }}</span>
                        }
                        <div class="muted small">
                          <code>{{ r.id }}</code>
                        </div>
                      </td>
                      <td>
                        <span
                          class="tag"
                          [class.ok]="r.status === 'active' || r.status === 'trialing'"
                          [class.bad]="r.status === 'past_due' || r.status === 'unpaid'"
                        >
                          {{ t('subscription.statusName.' + r.status) }}
                        </span>
                        @if (r.cancelAtPeriodEnd) {
                          <div class="muted small">{{ t('admin.billing.cancelsAtEnd') }}</div>
                        }
                      </td>
                      <td>{{ r.interval ? t('subscription.interval.' + r.interval) : '—' }}</td>
                      <td>
                        {{
                          (r.trialEnd && r.status === 'trialing' ? r.trialEnd : r.currentPeriodEnd)
                            | date: 'mediumDate' : undefined : language.current()
                        }}
                      </td>
                      <td>{{ r.updatedAt | date: 'short' : undefined : language.current() }}</td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="5" class="muted">{{ t('admin.billing.none') }}</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
            @if (s.totalPages > 1) {
              <div class="pager">
                <button mat-button [disabled]="s.page === 0" (click)="load(s.page - 1)">
                  {{ t('community.previous') }}
                </button>
                <span>{{ s.page + 1 }} / {{ s.totalPages }}</span>
                <button
                  mat-button
                  [disabled]="s.page + 1 >= s.totalPages"
                  (click)="load(s.page + 1)"
                >
                  {{ t('community.next') }}
                </button>
              </div>
            }
          }
        </mat-tab>
      </mat-tab-group>
    </ng-container>
  `,
  styles: `
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .table-wrap {
      overflow-x: auto;
    }
    .table {
      border-collapse: collapse;
      min-width: 100%;
      th,
      td {
        text-align: left;
        padding: 8px 12px;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
        vertical-align: top;
      }
      th {
        font: var(--mat-sys-label-large);
        white-space: nowrap;
      }
    }
    .price {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .cell {
      display: flex;
      align-items: center;
      gap: 8px;
    }
    .limit {
      width: 90px;
      padding: 4px 6px;
      border-radius: var(--hc-radius-sm);
      border: 1px solid var(--mat-sys-outline);
      background: var(--mat-sys-surface);
      color: var(--mat-sys-on-surface);
    }
    .tag {
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      margin-left: 4px;
      background: var(--mat-sys-surface-container-high);
      font: var(--mat-sys-label-medium);
    }
    .tag.ok {
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
    .tag.bad {
      background: var(--mat-sys-error-container);
      color: var(--mat-sys-on-error-container);
    }
    .filters {
      margin: 12px 0;
      display: block;
    }
    .pager {
      display: flex;
      align-items: center;
      gap: 12px;
      margin: 16px 0;
    }
  `,
})
export class AdminBilling implements OnInit {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly language = inject(LanguageService);
  protected readonly plans = signal<PlanView[]>([]);
  protected readonly features = signal<FeatureView[]>([]);
  protected readonly subs = signal<AdminSubscriptionsView | null>(null);
  protected readonly status = signal<string | null>(null);
  protected readonly saving = signal(false);
  protected readonly canWrite = computed(() => this.auth.hasPermission('admin.billing.write'));
  protected readonly totalCount = computed(() =>
    (this.subs()?.counts ?? []).reduce((a, c) => a + c.count, 0),
  );

  ngOnInit(): void {
    this.api.invoke(listFeatures).then((f) => this.features.set(f));
    this.loadPlans();
  }

  private loadPlans(): void {
    this.api.invoke(listPlans).then((p) =>
      // Activos primero (del gratuito al de pago); los inactivos, al final
      this.plans.set(
        [...p].sort(
          (a, b) =>
            Number(!!b.active) - Number(!!a.active) ||
            (a.priceMonthlyCents ?? 0) - (b.priceMonthlyCents ?? 0),
        ),
      ),
    );
  }

  protected onTab(index: number): void {
    if (index === 1 && !this.subs()) this.load(0);
  }

  protected load(page: number): void {
    this.api
      .invoke(listSubscriptions, { status: this.status() ?? undefined, page, size: PAGE })
      .then((s) => this.subs.set(s));
  }

  protected filter(status: string | null): void {
    this.status.set(status);
    this.load(0);
  }

  protected value(plan: PlanView, key: string): { enabled: boolean; limit: number | null } {
    const f = plan.features?.find((x) => x.key === key);
    return f ? { enabled: !!f.enabled, limit: f.limit ?? null } : { enabled: false, limit: null };
  }

  protected saveLimit(plan: PlanView, feature: FeatureView, raw: string): void {
    const text = String(raw).trim();
    const limit = text === '' ? null : Number(text);
    if (limit !== null && (!Number.isInteger(limit) || limit < 0)) {
      this.snack.open(this.i18n.translate('admin.billing.invalidLimit'), undefined, {
        duration: 3000,
      });
      return;
    }
    this.save(plan, feature, true, limit);
  }

  protected save(
    plan: PlanView,
    feature: FeatureView,
    enabled: boolean,
    limit: number | null,
  ): void {
    this.saving.set(true);
    this.api
      .invoke(updatePlanFeature, {
        code: plan.code!,
        key: feature.key,
        body: {
          enabled,
          limit: feature.type === 'LIMIT' && enabled ? (limit ?? undefined) : undefined,
        },
      })
      .then((updated) => {
        this.plans.update((all) => all.map((p) => (p.code === updated.code ? updated : p)));
        this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 1500 });
      })
      .catch((e) => {
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
        this.loadPlans();
      })
      .finally(() => this.saving.set(false));
  }
}
