import {
  Component,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
} from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { cancelShopEvent } from '../../api/fn/shop-extras-controller/cancel-shop-event';
import { createShopEvent } from '../../api/fn/shop-extras-controller/create-shop-event';
import { getShop } from '../../api/fn/shops-controller/get-shop';
import { getShopPlan } from '../../api/fn/products-controller/get-shop-plan';
import { getShopStats } from '../../api/fn/shop-extras-controller/get-shop-stats';
import { leaveShopEvent } from '../../api/fn/shop-extras-controller/leave-shop-event';
import { listShopEvents } from '../../api/fn/shop-extras-controller/list-shop-events';
import { listShopEventSignups } from '../../api/fn/shop-extras-controller/list-shop-event-signups';
import { listShopReviews } from '../../api/fn/shop-extras-controller/list-shop-reviews';
import { listShops } from '../../api/fn/shop-extras-controller/list-shops';
import { listUpcomingShopEvents } from '../../api/fn/shop-extras-controller/list-upcoming-shop-events';
import { signUpShopEvent } from '../../api/fn/shop-extras-controller/sign-up-shop-event';
import { AttendeeView } from '../../api/models/attendee-view';
import { ShopCardView } from '../../api/models/shop-card-view';
import { ShopEventView } from '../../api/models/shop-event-view';
import { ShopReviewView } from '../../api/models/shop-review-view';
import { ShopStatsView } from '../../api/models/shop-stats-view';
import { ShopView } from '../../api/models/shop-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { Dialogs } from '../../shared/dialogs';
import { AgoPipe, Avatar } from '../../shared/forum-bits';
import { EmptyState, SkeletonGrid } from '../../shared/states';
import { formatPrice } from './shop-products';

/** Estrellas de 1 a 5 (solo lectura o para elegir). */
@Component({
  selector: 'hc-stars',
  imports: [MatIconModule],
  template: `
    <span
      class="stars"
      [class.pick]="pickable()"
      role="img"
      [attr.aria-label]="(value() ?? 0) + ' / 5'"
    >
      @for (n of [1, 2, 3, 4, 5]; track n) {
        @if (pickable()) {
          <button type="button" (click)="picked.emit(n)" [attr.aria-label]="n + ' / 5'">
            <mat-icon [class.on]="n <= (value() ?? 0)">star</mat-icon>
          </button>
        } @else {
          <mat-icon [class.on]="n <= Math.round(value() ?? 0)">star</mat-icon>
        }
      }
    </span>
  `,
  styles: `
    .stars {
      display: inline-flex;
      align-items: center;
    }
    /* .mat-icon (clase) para ganar a los estilos globales del icono y que se rellenen */
    .stars .mat-icon {
      font-size: 18px;
      width: 18px;
      height: 18px;
      color: var(--mat-sys-outline-variant);
      font-variation-settings: 'FILL' 1;
      &.on {
        color: #f5b301;
      }
    }
    .stars.pick .mat-icon {
      font-size: 30px;
      width: 30px;
      height: 30px;
    }
    button {
      all: unset;
      cursor: pointer;
    }
  `,
})
export class Stars {
  protected readonly Math = Math;
  readonly value = input<number | null | undefined>(0);
  readonly pickable = input(false);
  readonly picked = output<number>();
}

/** Tarjeta de un evento: fecha, plazas, precio y apuntarse. */
@Component({
  selector: 'hc-shop-event-card',
  imports: [DatePipe, RouterLink, MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    @let e = event();
    <article class="event" *transloco="let t" [class.cancelled]="e.status === 'CANCELLED'">
      <div class="date" aria-hidden="true">
        <span class="day">{{ e.startsAt | date: 'd' : undefined : lang.current() }}</span>
        <span class="month">{{ e.startsAt | date: 'MMM' : undefined : lang.current() }}</span>
      </div>
      <div class="main">
        <strong>{{ e.title }}</strong>
        <span class="muted small">
          {{ e.startsAt | date: 'EEEE, HH:mm' : undefined : lang.current() }}
          @if (showShop()) {
            · <a [routerLink]="['/s', e.shop.slug]">{{ e.shop.name }}</a>
            @if (e.shop.city) {
              ({{ e.shop.city }})
            }
          }
        </span>
        @if (e.description) {
          <p class="desc">{{ e.description }}</p>
        }
        <span class="meta">
          @if (e.priceCents) {
            <span class="pill">{{ money(e.priceCents, e.currency) }}</span>
          } @else {
            <span class="pill">{{ t('shopEvents.free') }}</span>
          }
          @if (e.capacity != null) {
            <span class="pill" [class.full]="e.spotsLeft === 0">{{
              t('shopEvents.spotsLeft', { count: e.spotsLeft, total: e.capacity })
            }}</span>
          }
          <span class="muted small">{{ t('shopEvents.signups', { count: e.signups }) }}</span>
          @if (e.status === 'CANCELLED') {
            <span class="pill warn">{{ t('shopEvents.cancelled') }}</span>
          }
        </span>
      </div>
      @if (e.status === 'ACTIVE' && auth.isAuthenticated() && !e.canManage) {
        @if (e.signedUp) {
          <button mat-stroked-button (click)="toggle.emit(e)">
            <mat-icon>check</mat-icon>{{ t('shopEvents.going') }}
          </button>
        } @else {
          <button mat-flat-button (click)="toggle.emit(e)" [disabled]="e.spotsLeft === 0">
            {{ t('shopEvents.signUp') }}
          </button>
        }
      }
      <ng-content />
    </article>
  `,
  styles: `
    .event {
      display: flex;
      gap: 14px;
      align-items: flex-start;
      padding: 14px 16px;
      border-radius: var(--hc-radius, 16px);
      border: 1px solid var(--mat-sys-outline-variant);
      &.cancelled .main {
        opacity: 0.6;
      }
    }
    .date {
      flex: none;
      width: 52px;
      padding: 6px 0;
      border-radius: 12px;
      display: flex;
      flex-direction: column;
      align-items: center;
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
      .day {
        font: var(--mat-sys-title-large);
        font-weight: 700;
        line-height: 1;
      }
      .month {
        font: var(--mat-sys-label-medium);
        text-transform: uppercase;
      }
    }
    .main {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
      gap: 4px;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .desc {
      margin: 2px 0;
      white-space: pre-line;
    }
    .meta {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
      align-items: center;
    }
    .pill {
      padding: 1px 8px;
      border-radius: 999px;
      font: var(--mat-sys-label-medium);
      background: var(--mat-sys-surface-container-high);
      &.full,
      &.warn {
        background: var(--mat-sys-error-container);
        color: var(--mat-sys-on-error-container);
      }
    }
  `,
})
export class ShopEventCard {
  readonly event = input.required<ShopEventView>();
  readonly showShop = input(false);
  readonly toggle = output<ShopEventView>();
  protected readonly auth = inject(AuthService);
  protected readonly lang = inject(LanguageService);

  protected money(cents: number, currency: string): string {
    return formatPrice(cents, currency, this.lang.current());
  }
}

/** Ajusta la lista tras apuntarse o desapuntarse. */
function signupToggle(
  api: Api,
  snack: MatSnackBar,
  i18n: TranslocoService,
  e: ShopEventView,
  done: (next: ShopEventView) => void,
): void {
  const call = e.signedUp
    ? api.invoke(leaveShopEvent, { id: e.id })
    : api.invoke(signUpShopEvent, { id: e.id });
  call
    .then((next) => {
      done(next);
      snack.open(
        i18n.translate(next.signedUp ? 'shopEvents.joined' : 'shopEvents.left'),
        undefined,
        { duration: 2500 },
      );
    })
    .catch((err) => snack.open(i18n.translate(problemKey(err)), undefined, { duration: 4000 }));
}

/** Directorio de tiendas (/shops): buscar por nombre o ciudad, «cerca de mí» y próximos eventos. */
@Component({
  selector: 'hc-shops-directory',
  imports: [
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
      <p class="muted">{{ t('shopsDir.lead') }}</p>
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
                  <img [src]="s.logoUrl" alt="" />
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
                  {{ s.city || '—' }}
                  @if (s.distanceKm != null) {
                    ·
                    {{
                      t('shopsDir.km', { km: (s.distanceKm | number: '1.0-1' : lang.current()) })
                    }}
                  }
                  · {{ t('shopsDir.products', { count: s.products }) }}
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
      border-radius: var(--hc-radius, 16px);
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
      border-radius: 14px;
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
      border-radius: 999px;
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

  constructor() {
    this.byText();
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

  private load(params: { q?: string; lat?: number; lng?: number }): void {
    this.loading.set(true);
    this.api
      .invoke(listShops, params)
      .then((s) => this.shops.set(s))
      .catch(() => this.shops.set([]))
      .finally(() => this.loading.set(false));
  }

  protected toggle(e: ShopEventView): void {
    signupToggle(this.api, this.snack, this.i18n, e, (next) =>
      this.events.update((list) => list.map((x) => (x.id === next.id ? next : x))),
    );
  }
}

/** Eventos y reseñas en la página pública de la tienda. */
@Component({
  selector: 'hc-shop-community',
  imports: [AgoPipe, Avatar, TranslocoDirective, Stars, ShopEventCard],
  template: `
    <ng-container *transloco="let t">
      @if (events().length) {
        <h2>{{ t('shopEvents.upcoming') }}</h2>
        <div class="events">
          @for (e of events(); track e.id) {
            <hc-shop-event-card [event]="e" (toggle)="toggle($event)" />
          }
        </div>
      }
      @if (reviews().length) {
        <h2>{{ t('shopReviews.title') }}</h2>
        <ul class="reviews">
          @for (r of reviews(); track r.id) {
            <li>
              <hc-avatar
                [url]="r.author?.avatarUrl"
                [name]="r.author?.displayName || r.author?.username"
                [size]="32"
              />
              <div>
                <div class="head">
                  <strong>{{ r.author?.displayName || r.author?.username || '—' }}</strong>
                  <hc-stars [value]="r.rating" />
                  <span class="muted small">{{ r.createdAt | ago }}</span>
                </div>
                @if (r.body) {
                  <p>{{ r.body }}</p>
                }
              </div>
            </li>
          }
        </ul>
      }
    </ng-container>
  `,
  styles: `
    h2 {
      font: var(--mat-sys-title-large);
      margin: 24px 0 12px;
    }
    .events {
      display: flex;
      flex-direction: column;
      gap: 10px;
      max-width: 860px;
    }
    .reviews {
      list-style: none;
      padding: 0;
      max-width: 760px;
      li {
        display: flex;
        gap: 12px;
        padding: 10px 0;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
      }
      p {
        margin: 4px 0 0;
        white-space: pre-line;
      }
    }
    .head {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      align-items: center;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
  `,
})
export class ShopCommunity {
  readonly slug = input.required<string>();
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly events = signal<ShopEventView[]>([]);
  protected readonly reviews = signal<ShopReviewView[]>([]);

  constructor() {
    effect(() => {
      const slug = this.slug();
      untracked(() => {
        this.api
          .invoke(listShopEvents, { slug })
          .then((e) => this.events.set(e))
          .catch(() => this.events.set([]));
        this.api
          .invoke(listShopReviews, { slug })
          .then((r) => this.reviews.set(r))
          .catch(() => this.reviews.set([]));
      });
    });
  }

  protected toggle(e: ShopEventView): void {
    signupToggle(this.api, this.snack, this.i18n, e, (next) =>
      this.events.update((list) => list.map((x) => (x.id === next.id ? next : x))),
    );
  }
}

/** Eventos de la tienda (/shop/:slug/events): crear, ver apuntados y cancelar (Tienda Pro). */
@Component({
  selector: 'hc-shop-events-admin',
  imports: [
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
    EmptyState,
    ShopEventCard,
    Avatar,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('shopEvents.title') }}</h1>
      @if (allowed() === false) {
        <div class="upsell">
          <mat-icon>workspace_premium</mat-icon>
          <span>{{ t('shopEvents.proOnly') }}</span>
          <a mat-flat-button routerLink="/shops/pro">{{ t('shop.pro.cta') }}</a>
        </div>
      } @else if (allowed()) {
        <form class="form" (ngSubmit)="create()">
          <mat-form-field class="grow">
            <mat-label>{{ t('shopEvents.name') }}</mat-label>
            <input matInput name="title" [(ngModel)]="title" maxlength="120" required />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('shopEvents.when') }}</mat-label>
            <input matInput type="datetime-local" name="starts" [(ngModel)]="startsAt" required />
          </mat-form-field>
          <mat-form-field class="small">
            <mat-label>{{ t('shopEvents.capacity') }}</mat-label>
            <input matInput type="number" min="1" name="capacity" [(ngModel)]="capacity" />
          </mat-form-field>
          <mat-form-field class="small">
            <mat-label>{{ t('shopEvents.price') }}</mat-label>
            <input matInput type="number" min="0" step="0.01" name="price" [(ngModel)]="price" />
            <span matTextSuffix>€</span>
          </mat-form-field>
          <mat-form-field class="full">
            <mat-label>{{ t('shopEvents.description') }}</mat-label>
            <textarea
              matInput
              rows="2"
              name="description"
              [(ngModel)]="description"
              maxlength="2000"
            ></textarea>
          </mat-form-field>
          <button mat-flat-button type="submit" [disabled]="!title.trim() || !startsAt">
            <mat-icon>add</mat-icon>{{ t('shopEvents.create') }}
          </button>
        </form>
      }
      <div class="list">
        @for (e of events(); track e.id) {
          <hc-shop-event-card [event]="e">
            <div class="actions">
              <button mat-button (click)="showSignups(e)">
                <mat-icon>group</mat-icon>{{ t('shopEvents.signups', { count: e.signups }) }}
              </button>
              @if (e.status === 'ACTIVE' && e.canManage) {
                <button mat-button (click)="cancel(e)">{{ t('shopEvents.cancel') }}</button>
              }
            </div>
          </hc-shop-event-card>
          @if (open() === e.id) {
            <ul class="attendees">
              @for (a of attendees(); track a.username) {
                <li>
                  <hc-avatar [url]="a.avatarUrl" [name]="a.displayName || a.username" [size]="24" />
                  &#64;{{ a.username }}
                </li>
              } @empty {
                <li class="muted">{{ t('shopEvents.noSignups') }}</li>
              }
            </ul>
          }
        } @empty {
          <hc-empty-state compact icon="event" [title]="t('shopEvents.none')" />
        }
      </div>
    </ng-container>
  `,
  styles: `
    .upsell {
      display: flex;
      align-items: center;
      gap: 12px;
      flex-wrap: wrap;
      padding: 14px 16px;
      border-radius: var(--hc-radius, 16px);
      background: var(--mat-sys-surface-container-low);
      border: 1px solid var(--mat-sys-outline-variant);
    }
    .form {
      display: flex;
      flex-wrap: wrap;
      gap: 12px;
      align-items: center;
      max-width: 860px;
      .grow {
        flex: 1 1 240px;
      }
      .small {
        width: 130px;
      }
      .full {
        flex-basis: 100%;
      }
    }
    .list {
      display: flex;
      flex-direction: column;
      gap: 10px;
      margin-top: 16px;
      max-width: 860px;
    }
    .actions {
      display: flex;
      flex-direction: column;
    }
    .attendees {
      list-style: none;
      margin: -4px 0 4px 66px;
      padding: 0;
      li {
        display: flex;
        align-items: center;
        gap: 8px;
        padding: 4px 0;
      }
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class ShopEventsAdmin {
  readonly slug = input.required<string>();
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);
  protected readonly events = signal<ShopEventView[]>([]);
  protected readonly allowed = signal<boolean | null>(null);
  protected readonly open = signal<string | null>(null);
  protected readonly attendees = signal<AttendeeView[]>([]);
  private shop: ShopView | null = null;
  protected title = '';
  protected startsAt = '';
  protected capacity: number | null = null;
  protected price: number | null = null;
  protected description = '';

  constructor() {
    effect(() => {
      const slug = this.slug();
      untracked(() =>
        this.api.invoke(getShop, { slug }).then((s) => {
          this.shop = s;
          this.api
            .invoke(getShopPlan, { id: s.id })
            .then((p) => this.allowed.set(p.features.includes('shop.events')));
          this.load();
        }),
      );
    });
  }

  private load(): void {
    this.api
      .invoke(listShopEvents, { slug: this.slug(), all: true })
      .then((e) => this.events.set(e));
  }

  protected create(): void {
    if (!this.shop) return;
    this.api
      .invoke(createShopEvent, {
        id: this.shop.id,
        body: {
          title: this.title.trim(),
          startsAt: new Date(this.startsAt).toISOString(),
          capacity: this.capacity || undefined,
          priceCents: this.price ? Math.round(this.price * 100) : undefined,
          description: this.description.trim() || undefined,
        },
      })
      .then(() => {
        this.title = '';
        this.startsAt = '';
        this.capacity = null;
        this.price = null;
        this.description = '';
        this.load();
      })
      .catch((e) =>
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 }),
      );
  }

  protected showSignups(e: ShopEventView): void {
    if (this.open() === e.id) {
      this.open.set(null);
      return;
    }
    this.open.set(e.id);
    this.api.invoke(listShopEventSignups, { id: e.id }).then((a) => this.attendees.set(a));
  }

  protected async cancel(e: ShopEventView): Promise<void> {
    if (
      !(await this.dialogs.confirm(
        this.i18n.translate('shopEvents.cancelConfirm', { title: e.title }),
        { danger: true },
      ))
    )
      return;
    this.api
      .invoke(cancelShopEvent, { id: e.id })
      .then(() => this.load())
      .catch((err) =>
        this.snack.open(this.i18n.translate(problemKey(err)), undefined, { duration: 4000 }),
      );
  }
}

/** Estadísticas de la tienda (/shop/:slug/stats, Tienda Pro). */
@Component({
  selector: 'hc-shop-stats',
  imports: [DatePipe, RouterLink, MatButtonModule, MatIconModule, TranslocoDirective],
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
              @for (v of s.views; track v.day) {
                <span
                  class="bar"
                  [style.height.%]="(v.views / maxViews()) * 100"
                  [title]="(v.day | date: 'd MMM' : 'UTC') + ': ' + v.views"
                ></span>
              }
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
            @for (p of s.top; track p.itemId) {
              <div class="row">
                <span>{{ p.title }}</span><strong>{{ p.sold }}</strong>
              </div>
            } @empty {
              <p class="muted">—</p>
            }
          </section>
        </div>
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
      border-radius: var(--hc-radius, 16px);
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
      border-radius: var(--hc-radius, 16px);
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
      border-radius: var(--hc-radius, 16px);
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
    .bar {
      flex: 1;
      min-height: 2px;
      border-radius: 4px 4px 0 0;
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
  private readonly lang = inject(LanguageService);
  protected readonly stats = signal<ShopStatsView | null>(null);
  protected readonly proRequired = signal(false);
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
        this.api.invoke(getShop, { slug }).then((s) =>
          this.api
            .invoke(getShopStats, { id: s.id })
            .then((st) => this.stats.set(st))
            .catch(() => this.proRequired.set(true)),
        ),
      );
    });
  }

  protected money(cents: number): string {
    return formatPrice(cents, 'EUR', this.lang.current());
  }
}
