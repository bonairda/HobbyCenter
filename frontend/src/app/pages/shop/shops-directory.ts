import { SmallImage } from '../../shared/small-image';
import { keepOnBack } from '../../core/navigation/back.service';
import { Component, inject, input, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listShops } from '../../api/fn/shop-extras-controller/list-shops';
import { listUpcomingShopEvents } from '../../api/fn/shop-extras-controller/list-upcoming-shop-events';
import { acceptShopInvitation } from '../../api/fn/shops-controller/accept-shop-invitation';
import { declineShopInvitation } from '../../api/fn/shops-controller/decline-shop-invitation';
import { listMyShopInvitations } from '../../api/fn/shops-controller/list-my-shop-invitations';
import { ShopInvitationView } from '../../api/models/shop-invitation-view';
import { problemKey } from '../../core/errors/problem';
import { ShopContext } from '../../core/shops/shop-context.service';
import { ShopCardView } from '../../api/models/shop-card-view';
import { ShopEventView } from '../../api/models/shop-event-view';
import { LanguageService } from '../../core/i18n/language.service';
import { EmptyState, SkeletonGrid } from '../../shared/states';
import { Stars, ShopEventCard, signupToggle } from './shop-bits';

/** Directorio de tiendas (/shops): buscar por nombre o ciudad, «cerca de mí» y próximos eventos. */
@Component({
  selector: 'hc-shops-directory',
  imports: [
    SmallImage,
    DecimalPipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
    EmptyState,
    SkeletonGrid,
    Stars,
    ShopEventCard,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('shopsDir.title') }}</h1>
      @for (i of invitations(); track i.shopId) {
        <section class="invite" role="status">
          <mat-icon aria-hidden="true">badge</mat-icon>
          <p>
            <strong>{{
              t(i.invitedBy ? 'shopsDir.invited' : 'shopsDir.invitedNoName', {
                user: i.invitedBy,
                shop: i.name,
              })
            }}</strong>
            <span class="muted small">{{
              t('shopsDir.invitedAs', { role: t('shop.roles.' + i.role) })
            }}</span>
          </p>
          <button mat-button type="button" [disabled]="answering()" (click)="answer(i, false)">
            {{ t('shopsDir.decline') }}
          </button>
          <button mat-flat-button type="button" [disabled]="answering()" (click)="answer(i, true)">
            {{ t('shopsDir.accept') }}
          </button>
        </section>
      }
      <div class="search">
        <mat-form-field class="hc-search grow">
          <mat-label>{{ t('shopsDir.search') }}</mat-label>
          <mat-icon matPrefix>search</mat-icon>
          <input matInput [(ngModel)]="q" (keyup.enter)="byText()" name="q" />
        </mat-form-field>
        <button mat-flat-button (click)="nearMe()" [disabled]="locating()">
          <mat-icon>my_location</mat-icon>{{ t('shopsDir.nearMe') }}
        </button>
      </div>
      @if (near()) {
        <p class="muted small"><mat-icon inline>info</mat-icon> {{ t('shopsDir.nearNote') }}</p>
      }
      @if (loading()) {
        <hc-skeleton-grid [count]="4" layout="list" />
      } @else {
        <div class="cards">
          @for (s of shops(); track s.slug) {
            <a class="card" [routerLink]="['/s', s.slug]">
              <span class="logo" aria-hidden="true">
                @if (s.logoUrl) {
                  <img [src]="s.logoUrl | smallImage" alt="" />
                } @else {
                  <mat-icon>storefront</mat-icon>
                }
              </span>
              <span class="main">
                <strong>
                  {{ s.name }}
                  @if (s.verified) {
                    <mat-icon class="verified" [attr.aria-label]="t('shop.verified')"
                      >verified</mat-icon
                    >
                  }
                </strong>
                <span class="muted small">
                  @if (s.city) {
                    {{ s.city }} ·
                  }
                  @if (s.distanceKm != null) {
                    {{
                      t('shopsDir.km', { km: (s.distanceKm | number: '1.0-1' : lang.current()) })
                    }}
                    ·
                  }
                  {{ t('shopsDir.products', { count: s.products }) }}
                </span>
                @if (s.ratingCount) {
                  <span class="rating"
                    ><hc-stars [value]="s.ratingAvg" />
                    <small class="muted">({{ s.ratingCount }})</small></span
                  >
                }
              </span>
              @if (s.featured) {
                <span class="badge">{{ t('shop.offers.featured') }}</span>
              }
            </a>
          } @empty {
            <hc-empty-state
              compact
              icon="storefront"
              [title]="t(near() ? 'shopsDir.noneNear' : 'shopsDir.none')"
            />
          }
        </div>
      }
      @if (events().length) {
        <h2>{{ t('shopEvents.upcoming') }}</h2>
        <div class="events">
          @for (e of events(); track e.id) {
            <hc-shop-event-card [event]="e" [showShop]="true" (toggle)="toggle($event)" />
          }
        </div>
      }
    </ng-container>
  `,
  styles: `
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .invite {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 12px;
      max-width: 760px;
      margin-bottom: 16px;
      padding: 12px 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      p {
        flex: 1 1 220px;
        margin: 0;
        display: flex;
        flex-direction: column;
      }
    }
    .search {
      display: flex;
      flex-wrap: wrap;
      gap: 12px;
      align-items: center;
      max-width: 760px;
      .grow {
        flex: 1 1 260px;
      }
    }
    .cards {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
      gap: 12px;
      margin-top: 12px;
    }
    .card {
      display: flex;
      gap: 12px;
      align-items: center;
      padding: 12px 14px;
      border-radius: var(--hc-radius);
      border: 1px solid var(--mat-sys-outline-variant);
      color: inherit;
      text-decoration: none;
      &:hover {
        background: var(--mat-sys-surface-container-low);
      }
    }
    .logo {
      width: 52px;
      height: 52px;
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
      display: flex;
      flex-direction: column;
      gap: 2px;
      strong {
        display: inline-flex;
        align-items: center;
        gap: 4px;
      }
    }
    .verified {
      font-size: 16px;
      width: 16px;
      height: 16px;
      color: var(--mat-sys-primary);
      font-variation-settings: 'FILL' 1;
    }
    .badge {
      align-self: flex-start;
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      font: var(--mat-sys-label-small);
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
    }
    h2 {
      font: var(--mat-sys-title-large);
      margin: 28px 0 12px;
    }
    .events {
      display: flex;
      flex-direction: column;
      gap: 10px;
      max-width: 860px;
    }
  `,
})
export class ShopsDirectory {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly lang = inject(LanguageService);
  protected readonly shops = signal<ShopCardView[]>([]);
  protected readonly events = signal<ShopEventView[]>([]);
  protected readonly loading = signal(true);
  protected readonly locating = signal(false);
  protected readonly near = signal(false);
  protected q = '';
  protected readonly invitations = signal<ShopInvitationView[]>([]);
  protected readonly answering = signal(false);
  private readonly context = inject(ShopContext);

  /** Nadie entra en el equipo de una tienda sin decir que sí (ADR-193). */
  protected async answer(i: ShopInvitationView, accept: boolean): Promise<void> {
    this.answering.set(true);
    try {
      await this.api.invoke(accept ? acceptShopInvitation : declineShopInvitation, {
        shopId: i.shopId,
      });
      this.invitations.update((all) => all.filter((x) => x.shopId !== i.shopId));
      if (accept) {
        await this.context.reload();
        this.context.switchTo(i.slug);
      }
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    } finally {
      this.answering.set(false);
    }
  }

  constructor() {
    keepOnBack(
      'shops',
      () => this.q,
      (q) => (this.q = q),
    );
    this.byText();
    this.api
      .invoke(listMyShopInvitations, {})
      .then((l) => this.invitations.set(l))
      .catch(() => undefined);
    this.api
      .invoke(listUpcomingShopEvents, { limit: 8 })
      .then((e) => this.events.set(e))
      .catch(() => undefined);
  }

  protected byText(): void {
    this.near.set(false);
    this.load({ q: this.q.trim() || undefined });
  }

  /** La posición se pide al navegador, se redondea (~1 km) y no se guarda. */
  protected nearMe(): void {
    if (!navigator.geolocation) {
      this.snack.open(this.i18n.translate('shopsDir.noGeo'), undefined, { duration: 4000 });
      return;
    }
    this.locating.set(true);
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        this.locating.set(false);
        this.near.set(true);
        const round = (v: number) => Math.round(v * 100) / 100;
        this.load({ lat: round(pos.coords.latitude), lng: round(pos.coords.longitude) });
      },
      () => {
        this.locating.set(false);
        this.snack.open(this.i18n.translate('shopsDir.noGeo'), undefined, { duration: 4000 });
      },
      { maximumAge: 600_000, timeout: 10_000 },
    );
  }

  /** La última búsqueda: una respuesta anterior que llega tarde no la pisa. */
  private asked = 0;

  private load(params: { q?: string; lat?: number; lng?: number }): void {
    const asked = ++this.asked;
    this.loading.set(true);
    this.api
      .invoke(listShops, params)
      .catch(() => [])
      .then((s) => {
        if (asked !== this.asked) return;
        this.shops.set(s);
        this.loading.set(false);
      });
  }

  protected toggle(e: ShopEventView): void {
    signupToggle(this.api, this.snack, this.i18n, e, (next) =>
      this.events.update((list) => list.map((x) => (x.id === next.id ? next : x))),
    );
  }
}
