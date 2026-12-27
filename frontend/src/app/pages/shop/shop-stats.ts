import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getShop } from '../../api/fn/shops-controller/get-shop';
import { getShopStats } from '../../api/fn/shop-extras-controller/get-shop-stats';
import { ShopStatsView } from '../../api/models/shop-stats-view';
import { LanguageService } from '../../core/i18n/language.service';
import { formatPrice } from './shop-products';
import { getShopPlan } from '../../api/fn/products-controller/get-shop-plan';
import { Loading } from '../../shared/loading';

/** Estadísticas de la tienda (/shop/:slug/stats, Tienda Pro). */
@Component({
  selector: 'hc-shop-stats',
  imports: [Loading, DatePipe, RouterLink, MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('shopStats.title') }}</h1>
      @if (proRequired()) {
        <div class="upsell">
          <mat-icon>workspace_premium</mat-icon>
          <span>{{ t('shopStats.proOnly') }}</span>
          <a mat-flat-button routerLink="/shops/pro">{{ t('shop.pro.cta') }}</a>
        </div>
      } @else if (stats(); as s) {
        <p class="muted">{{ t('shopStats.lead') }}</p>
        <div class="kpis">
          <div class="kpi">
            <mat-icon>visibility</mat-icon><strong>{{ s.views30d }}</strong
            ><span>{{ t('shopStats.views') }}</span>
          </div>
          <div class="kpi">
            <mat-icon>shopping_bag</mat-icon><strong>{{ reservationsTotal() }}</strong
            ><span>{{ t('shopStats.reservations') }}</span>
          </div>
          <div class="kpi">
            <mat-icon>sell</mat-icon><strong>{{ s.sales30d }}</strong
            ><span>{{ t('shopStats.sales') }}</span>
          </div>
          <div class="kpi">
            <mat-icon>payments</mat-icon><strong>{{ money(s.revenue30dCents) }}</strong
            ><span>{{ t('shopStats.revenue') }}</span>
          </div>
          <div class="kpi">
            <mat-icon>event</mat-icon><strong>{{ s.upcomingSignups }}</strong
            ><span>{{ t('shopStats.signups') }}</span>
          </div>
        </div>
        <section class="card">
          <h2>{{ t('shopStats.viewsPerDay') }}</h2>
          @if (s.views.length) {
            <div class="bars">
              @for (v of days(); track v.day) {
                <span
                  class="bar"
                  [style.height.%]="(v.views / maxViews()) * 100"
                  [title]="
                    (v.day + 'T00:00:00Z' | date: 'd MMM' : 'UTC' : lang.current()) + ': ' + v.views
                  "
                ></span>
              }
            </div>
            <div class="axis muted">
              <span>{{
                days()[0].day + 'T00:00:00Z' | date: 'd MMM' : 'UTC' : lang.current()
              }}</span>
              <span>{{
                days()[days().length - 1].day + 'T00:00:00Z'
                  | date: 'd MMM' : 'UTC' : lang.current()
              }}</span>
            </div>
          } @else {
            <p class="muted">{{ t('shopStats.noViews') }}</p>
          }
        </section>
        <div class="two">
          <section class="card">
            <h2>{{ t('shopStats.byStatus') }}</h2>
            @for (r of s.reservations; track r.status) {
              <div class="row">
                <span>{{ t('reservations.status.' + r.status) }}</span><strong>{{
                  r.count
                }}</strong>
              </div>
            } @empty {
              <p class="muted">—</p>
            }
          </section>
          <section class="card">
            <h2>{{ t('shopStats.top') }}</h2>
            @for (p of s.top; track $index) {
              <div class="row">
                <span>{{ p.title }}</span><strong>{{ p.sold }}</strong>
              </div>
            } @empty {
              <p class="muted">—</p>
            }
          </section>
        </div>
      } @else {
        <hc-loading />
      }
    </ng-container>
  `,
  styles: `
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .upsell {
      display: flex;
      align-items: center;
      gap: 12px;
      flex-wrap: wrap;
      padding: 14px 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      border: 1px solid var(--mat-sys-outline-variant);
    }
    .kpis {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
      gap: 12px;
    }
    .kpi {
      display: flex;
      flex-direction: column;
      gap: 2px;
      padding: 14px;
      border-radius: var(--hc-radius);
      border: 1px solid var(--mat-sys-outline-variant);
      mat-icon {
        color: var(--mat-sys-primary);
      }
      strong {
        font: var(--mat-sys-headline-small);
        font-weight: 700;
      }
      span {
        color: var(--mat-sys-on-surface-variant);
        font: var(--mat-sys-body-small);
      }
    }
    .card {
      margin-top: 16px;
      padding: 16px;
      border-radius: var(--hc-radius);
      border: 1px solid var(--mat-sys-outline-variant);
      h2 {
        font: var(--mat-sys-title-small);
        margin: 0 0 8px;
      }
    }
    .bars {
      display: flex;
      align-items: flex-end;
      gap: 3px;
      height: 120px;
    }
    .axis {
      display: flex;
      justify-content: space-between;
      font: var(--mat-sys-body-small);
    }
    .bar {
      flex: 1;
      min-height: 2px;
      border-radius: var(--hc-radius-sm) var(--hc-radius-sm) 0 0;
      background: var(--mat-sys-primary);
    }
    .two {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(260px, 1fr));
      gap: 16px;
    }
    .row {
      display: flex;
      justify-content: space-between;
      padding: 4px 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
  `,
})
export class ShopStats {
  readonly slug = input.required<string>();
  private readonly api = inject(Api);
  protected readonly lang = inject(LanguageService);
  protected readonly stats = signal<ShopStatsView | null>(null);
  protected readonly proRequired = signal(false);
  /** Los últimos 30 días, también los que no tuvieron visitas: con un solo día salía una barra enorme. */
  protected readonly days = computed(() => {
    const views = new Map(this.stats()?.views.map((v) => [v.day.slice(0, 10), v.views]));
    const today = Date.now();
    return Array.from({ length: 30 }, (_, i) => {
      const day = new Date(today - (29 - i) * 86_400_000).toISOString().slice(0, 10);
      return { day, views: views.get(day) ?? 0 };
    });
  });
  protected readonly maxViews = computed(() =>
    Math.max(1, ...(this.stats()?.views.map((v) => v.views) ?? [])),
  );
  protected readonly reservationsTotal = computed(() =>
    (this.stats()?.reservations ?? []).reduce((sum, r) => sum + r.count, 0),
  );

  constructor() {
    effect(() => {
      const slug = this.slug();
      untracked(() =>
        this.api.invoke(getShop, { slug }).then(async (s) => {
          // Sin la función de estadísticas (Tienda Pro) no se piden: se muestra la invitación
          const plan = await this.api.invoke(getShopPlan, { id: s.id }).catch(() => null);
          if (plan && !plan.features.includes('shop.stats')) {
            this.proRequired.set(true);
            return;
          }
          this.api
            .invoke(getShopStats, { id: s.id })
            .then((st) => this.stats.set(st))
            .catch(() => this.proRequired.set(true));
        }),
      );
    });
  }

  protected money(cents: number): string {
    return formatPrice(cents, 'EUR', this.lang.current());
  }
}
