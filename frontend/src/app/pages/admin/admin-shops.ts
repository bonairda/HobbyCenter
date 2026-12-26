import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listAdminShops } from '../../api/fn/admin-shops-controller/list-admin-shops';
import { setShopStatus } from '../../api/fn/admin-shops-controller/set-shop-status';
import { setShopVerification } from '../../api/fn/admin-shops-controller/set-shop-verification';
import { AdminShopView } from '../../api/models/admin-shop-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { Dialogs } from '../../shared/dialogs';
import { EmptyState, SkeletonGrid } from '../../shared/states';

/**
 * Tiendas (/admin/shops, ADR-075): por verificar primero; dar o quitar la insignia de
 * verificada y suspender o reactivar. Filtro en la URL (?verified=false desde el resumen).
 */
@Component({
  selector: 'hc-admin-shops',
  imports: [
    DatePipe,
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
    EmptyState,
    SkeletonGrid,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.shops.title') }}</h1>
      <p class="muted">{{ t('admin.shops.lead') }}</p>
      <div class="filters">
        <mat-button-toggle-group [value]="verified() ?? 'all'" (change)="setVerified($event.value)">
          <mat-button-toggle value="false">{{ t('admin.shops.pending') }}</mat-button-toggle>
          <mat-button-toggle value="true">{{ t('admin.shops.verifiedOnes') }}</mat-button-toggle>
          <mat-button-toggle value="all">{{ t('admin.shops.all') }}</mat-button-toggle>
        </mat-button-toggle-group>
        <mat-form-field class="hc-search">
          <mat-label>{{ t('admin.shops.search') }}</mat-label>
          <mat-icon matPrefix>search</mat-icon>
          <input matInput #q (input)="search(q.value)" />
        </mat-form-field>
      </div>
      @if (loading()) {
        <hc-skeleton-grid [count]="4" layout="list" />
      } @else {
        <ul class="shops">
          @for (s of shops(); track s.id) {
            <li [class.suspended]="s.status === 'SUSPENDED'">
              <span class="logo" aria-hidden="true">
                @if (s.logoUrl) {
                  <img [src]="s.logoUrl" alt="" />
                } @else {
                  <mat-icon>storefront</mat-icon>
                }
              </span>
              <div class="main">
                <a [routerLink]="['/s', s.slug]"
                  ><strong>{{ s.name }}</strong></a
                >
                @if (s.verified) {
                  <mat-icon class="verified">verified</mat-icon>
                }
                <span class="muted">
                  {{ s.city || '—' }} ·
                  {{ t('admin.shops.counts', { members: s.members, products: s.products }) }} ·
                  {{ s.createdAt | date: 'mediumDate' : undefined : lang.current() }}
                  @if (s.status === 'SUSPENDED') {
                    · <strong class="warn">{{ t('admin.shops.suspended') }}</strong>
                  }
                </span>
              </div>
              <button mat-stroked-button (click)="verify(s, !s.verified)">
                <mat-icon>{{ s.verified ? 'remove_moderator' : 'verified' }}</mat-icon>
                {{ s.verified ? t('admin.shops.unverify') : t('admin.shops.verify') }}
              </button>
              <button mat-button (click)="toggleStatus(s)">
                {{
                  s.status === 'SUSPENDED' ? t('admin.shops.reactivate') : t('admin.shops.suspend')
                }}
              </button>
            </li>
          } @empty {
            <li class="empty-item">
              <hc-empty-state icon="storefront" [title]="t('admin.shops.empty')" />
            </li>
          }
        </ul>
      }
    </ng-container>
  `,
  styles: `
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .filters {
      display: flex;
      flex-wrap: wrap;
      gap: 12px;
      align-items: center;
      margin-bottom: 12px;
    }
    .shops {
      list-style: none;
      padding: 0;
      li {
        display: flex;
        align-items: center;
        gap: 12px;
        padding: 10px 0;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
        &.suspended .logo {
          opacity: 0.6;
        }
      }
    }
    .logo {
      width: 44px;
      height: 44px;
      flex: none;
      border-radius: var(--hc-radius);
      overflow: hidden;
      display: grid;
      place-items: center;
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
      img {
        width: 100%;
        height: 100%;
        object-fit: cover;
      }
    }
    .main {
      flex: 1;
      min-width: 0;
      a {
        color: inherit;
      }
      .muted {
        display: block;
        font: var(--mat-sys-body-small);
      }
    }
    .verified {
      vertical-align: middle;
      font-size: 18px;
      width: 18px;
      height: 18px;
      color: var(--mat-sys-primary);
      font-variation-settings: 'FILL' 1;
    }
    .warn {
      color: var(--mat-sys-error);
    }
    @media (max-width: 600px) {
      /* Los botones, debajo: al lado aplastan el nombre */
      .shops li {
        flex-wrap: wrap;
      }
      .main {
        flex-basis: calc(100% - 56px);
      }
    }
  `,
})
export class AdminShops {
  /** ?verified=false|true */
  readonly verified = input<string>();
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);
  protected readonly lang = inject(LanguageService);
  protected readonly shops = signal<AdminShopView[]>([]);
  protected readonly loading = signal(true);
  private query = '';
  private timer: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    effect(() => {
      this.verified();
      untracked(() => this.load());
    });
  }

  private load(): void {
    const v = this.verified();
    this.api
      .invoke(listAdminShops, {
        verified: v === 'true' ? true : v === 'false' ? false : undefined,
        q: this.query || undefined,
      })
      .then((s) => this.shops.set(s))
      .catch((e) => this.error(e))
      .finally(() => this.loading.set(false));
  }

  protected setVerified(value: string): void {
    void this.router.navigate([], { queryParams: { verified: value === 'all' ? null : value } });
  }

  protected search(value: string): void {
    this.query = value.trim();
    clearTimeout(this.timer);
    this.timer = setTimeout(() => this.load(), 250);
  }

  protected verify(s: AdminShopView, verified: boolean): void {
    this.api
      .invoke(setShopVerification, { id: s.id, body: { verified } })
      .then(() => {
        this.snack.open(
          this.i18n.translate(
            verified ? 'admin.shops.verifiedDone' : 'admin.shops.unverifiedDone',
            { name: s.name },
          ),
          undefined,
          { duration: 2500 },
        );
        this.load();
      })
      .catch((e) => this.error(e));
  }

  protected async toggleStatus(s: AdminShopView): Promise<void> {
    const suspend = s.status !== 'SUSPENDED';
    if (
      suspend &&
      !(await this.dialogs.confirm(
        this.i18n.translate('admin.shops.suspendConfirm', { name: s.name }),
        { danger: true },
      ))
    )
      return;
    this.api
      .invoke(setShopStatus, { id: s.id, body: { status: suspend ? 'SUSPENDED' : 'ACTIVE' } })
      .then(() => this.load())
      .catch((e) => this.error(e));
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
