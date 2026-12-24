import { SmallImage } from '../../shared/small-image';
import { RichText } from '../../shared/rich-text';
import { BackLink } from '../../shared/back-link';
import { MessagesService } from '../../core/messages/messages.service';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { cancelReservation } from '../../api/fn/reservations-controller/cancel-reservation';
import { completeReservation } from '../../api/fn/reservations-controller/complete-reservation';
import { confirmReservation } from '../../api/fn/reservations-controller/confirm-reservation';
import { getReservation } from '../../api/fn/reservations-controller/get-reservation';
import { getShop } from '../../api/fn/shops-controller/get-shop';
import { listMyReservations } from '../../api/fn/reservations-controller/list-my-reservations';
import { listReservationMessages } from '../../api/fn/reservations-controller/list-reservation-messages';
import { listShopReservations } from '../../api/fn/reservations-controller/list-shop-reservations';
import { postReservationMessage } from '../../api/fn/reservations-controller/post-reservation-message';
import { getMyItem } from '../../api/fn/collection-controller/get-my-item';
import { patchMyItem } from '../../api/fn/collection-controller/patch-my-item';
import { reviewReservation } from '../../api/fn/shop-extras-controller/review-reservation';
import { ReservationMessageView } from '../../api/models/reservation-message-view';
import { ReservationView } from '../../api/models/reservation-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { Dialogs } from '../../shared/dialogs';
import { EmptyState, SkeletonGrid } from '../../shared/states';
import { formatPrice } from './shop-products';
import { markShopOrderPaid } from '../../api/fn/reservations-controller/mark-shop-order-paid';
import { receiveShopOrder } from '../../api/fn/reservations-controller/receive-shop-order';
import { shipShopOrder } from '../../api/fn/reservations-controller/ship-shop-order';

/**
 * Clave de texto del estado: las reservas usan su estado; un pedido abierto (ADR-107) dice si está
 * pendiente de pago, pagado o enviado.
 */
export function stageKey(
  r: Pick<ReservationView, 'kind' | 'status' | 'paidAt' | 'shippedAt'>,
): string {
  if (r.kind === 'ORDER' && r.status === 'CONFIRMED') {
    return 'shopBuy.stage.' + (r.shippedAt ? 'SHIPPED' : r.paidAt ? 'PAID' : 'UNPAID');
  }
  return (r.kind === 'ORDER' ? 'shopBuy.stage.' : 'reservations.status.') + r.status;
}
import { Stars } from './shop-bits';
import { continuesGroup, endsGroup } from '../../shared/chat-groups';

/** Fila de una reserva (mis reservas y las de la tienda). */
@Component({
  selector: 'hc-reservation-row',
  imports: [SmallImage, DatePipe, RouterLink, MatIconModule, TranslocoDirective],
  template: `
    @let r = reservation();
    <a class="row" [routerLink]="['/reservations', r.id]" *transloco="let t">
      <span class="cover" aria-hidden="true">
        @if (r.item.coverUrl) {
          <img [src]="r.item.coverUrl | smallImage" alt="" loading="lazy" />
        } @else {
          <mat-icon>category</mat-icon>
        }
      </span>
      <span class="main">
        <strong>{{ r.item.title }}</strong>
        <small>
          @if (r.asShop && r.customer) {
            &#64;{{ r.customer.username }}
          } @else {
            {{ r.shop.name }}
          }
          · {{ r.quantity }} × {{ price(r) }} ·
          {{ r.createdAt | date: 'short' : undefined : lang.current() }}
        </small>
      </span>
      @if (r.kind === 'ORDER') {
        <span class="kind">{{ t('shopBuy.order') }}</span>
      }
      <span class="status" [attr.data-status]="r.status">{{ t(stage(r)) }}</span>
    </a>
  `,
  styles: `
    .row {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 10px 4px;
      color: inherit;
      text-decoration: none;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      &:hover {
        background: var(--mat-sys-surface-container-low);
      }
    }
    .cover {
      width: 40px;
      height: 52px;
      flex: none;
      border-radius: var(--hc-radius-sm);
      overflow: hidden;
      display: grid;
      place-items: center;
      background: var(--mat-sys-surface-container);
      img {
        width: 100%;
        height: 100%;
        object-fit: contain;
      }
    }
    .main {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
      small {
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .kind {
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      font: var(--mat-sys-label-small);
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
      margin-right: 6px;
    }
    .order {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 8px 16px;
      margin: 16px 0;
      padding: 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      dt {
        font: var(--mat-sys-label-large);
        color: var(--mat-sys-on-surface-variant);
      }
      dd {
        margin: 0;
      }
    }
    .instructions {
      flex-direction: column;
      gap: 4px;
      margin: 0 0 16px;
      p {
        margin: 4px 0 0;
      }
    }
    .pre {
      white-space: pre-line;
    }
    .status {
      padding: 2px 10px;
      border-radius: var(--hc-control-radius);
      font: var(--mat-sys-label-medium);
      background: var(--mat-sys-surface-container-high);
      &[data-status='PENDING'] {
        background: var(--mat-sys-tertiary-container);
        color: var(--mat-sys-on-tertiary-container);
      }
      &[data-status='CONFIRMED'] {
        background: var(--mat-sys-primary-container);
        color: var(--mat-sys-on-primary-container);
      }
      &[data-status='COMPLETED'] {
        background: var(--mat-sys-secondary-container);
        color: var(--mat-sys-on-secondary-container);
      }
    }
  `,
})
export class ReservationRow {
  readonly reservation = input.required<ReservationView>();
  protected readonly lang = inject(LanguageService);

  protected readonly stage = stageKey;

  protected price(r: ReservationView): string {
    return formatPrice(r.priceCents, r.currency, this.lang.current());
  }
}

/** Mis reservas (/reservations). */
@Component({
  selector: 'hc-my-reservations',
  imports: [
    TranslocoDirective,
    ReservationRow,
    EmptyState,
    SkeletonGrid,
    RouterLink,
    MatButtonModule,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('reservations.mine') }}</h1>
      <p class="muted">{{ t('reservations.mineLead') }}</p>
      @if (loading()) {
        <hc-skeleton-grid [count]="4" layout="list" />
      } @else {
        @for (r of list(); track r.id) {
          <hc-reservation-row [reservation]="r" />
        } @empty {
          <hc-empty-state
            icon="shopping_bag"
            [title]="t('reservations.emptyMine')"
            [text]="t('reservations.emptyMineText')"
          >
            <a mat-flat-button routerLink="/marketplace">{{ t('reservations.goMarket') }}</a>
          </hc-empty-state>
        }
      }
    </ng-container>
  `,
  styles: `
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class MyReservations {
  private readonly api = inject(Api);
  protected readonly list = signal<ReservationView[]>([]);
  protected readonly loading = signal(true);

  constructor() {
    this.api
      .invoke(listMyReservations)
      .then((r) => this.list.set(r))
      .finally(() => this.loading.set(false));
  }
}

/** Reservas de la tienda (/shop/:slug/reservations): abiertas primero o todas. */
@Component({
  selector: 'hc-shop-reservations',
  imports: [TranslocoDirective, ReservationRow, EmptyState, SkeletonGrid, MatButtonToggleModule],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('reservations.shopTitle') }}</h1>
      <mat-button-toggle-group [value]="open()" (change)="open.set($event.value); load()">
        <mat-button-toggle [value]="true">{{ t('reservations.open') }}</mat-button-toggle>
        <mat-button-toggle [value]="false">{{ t('reservations.all') }}</mat-button-toggle>
      </mat-button-toggle-group>
      @if (loading()) {
        <hc-skeleton-grid [count]="4" layout="list" />
      } @else {
        @for (r of list(); track r.id) {
          <hc-reservation-row [reservation]="r" />
        } @empty {
          <hc-empty-state icon="shopping_bag" [title]="t('reservations.emptyShop')" />
        }
      }
    </ng-container>
  `,
  styles: `
    mat-button-toggle-group {
      margin-bottom: 8px;
    }
  `,
})
export class ShopReservations {
  readonly slug = input.required<string>();
  private readonly api = inject(Api);
  protected readonly list = signal<ReservationView[]>([]);
  protected readonly loading = signal(true);
  protected readonly open = signal(true);
  private shopId: string | null = null;

  constructor() {
    effect(() => {
      const slug = this.slug();
      untracked(() =>
        this.api.invoke(getShop, { slug }).then((s) => {
          this.shopId = s.id;
          this.load();
        }),
      );
    });
  }

  protected load(): void {
    if (!this.shopId) return;
    this.api
      .invoke(listShopReservations, { id: this.shopId, open: this.open() })
      .then((r) => this.list.set(r))
      .finally(() => this.loading.set(false));
  }
}

/** Una reserva (/reservations/:id): estado, acciones de cada parte y conversación. */
@Component({
  selector: 'hc-reservation-detail',
  imports: [
    SmallImage,
    RichText,
    BackLink,
    Stars,
    DatePipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
    EmptyState,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (r(); as r) {
        <a
          class="back"
          [hcBack]="r.asShop ? ['/shop', r.shop.slug, 'reservations'] : ['/reservations']"
        >
          <mat-icon>arrow_back</mat-icon
          >{{ r.asShop ? t('reservations.shopTitle') : t('reservations.mine') }}
        </a>
        <header class="head">
          <span class="cover" aria-hidden="true">
            @if (r.item.coverUrl) {
              <img [src]="r.item.coverUrl | smallImage" alt="" />
            } @else {
              <mat-icon>category</mat-icon>
            }
          </span>
          <div>
            <h1 class="page-title">{{ r.item.title }}</h1>
            <p class="muted">
              {{ r.quantity }} × {{ price(r.priceCents, r.currency) }} ·
              <a [routerLink]="['/s', r.shop.slug]">{{ r.shop.name }}</a>
            </p>
            @if (r.kind === 'ORDER') {
              <span class="kind">{{ t('shopBuy.order') }}</span>
            }
            <span class="status" [attr.data-status]="r.status">{{ t(stage(r)) }}</span>
          </div>
        </header>

        <p class="help">{{ t(helpKey(r)) }}</p>
        @if (r.kind === 'ORDER') {
          <dl class="order">
            <dt>{{ t('shopBuy.how') }}</dt>
            <dd>{{ t(r.fulfilment === 'SHIPPING' ? 'shopBuy.shipping' : 'shopBuy.pickup') }}</dd>
            <dt>{{ t('shopBuy.payWith') }}</dt>
            <dd>{{ t('shopBuy.methods.' + r.paymentMethod) }}</dd>
            <dt>{{ t('shopBuy.total') }}</dt>
            <dd>
              <strong>{{ price(r.totalCents, r.currency) }}</strong>
              @if (r.shippingCents) {
                <small class="muted">
                  ({{
                    t('shopBuy.withShipping', { cost: price(r.shippingCents, r.currency) })
                  }})</small
                >
              }
            </dd>
            @if (r.shipAddress) {
              <dt>{{ t('shopBuy.address') }}</dt>
              <dd class="pre">
                {{
                  [r.shipName, r.shipAddress, r.shipPhone].filter(ok).join(
                    '
'
                  )
                }}
              </dd>
            }
            @if (r.tracking) {
              <dt>{{ t('shopBuy.tracking') }}</dt>
              <dd>{{ r.tracking }}</dd>
            }
          </dl>
          @if (!r.asShop && r.paymentInstructions && !r.paidAt && r.status === 'CONFIRMED') {
            <div class="notice info instructions">
              <strong>{{ t('shopBuy.instructions', { shop: r.shop.name }) }}</strong>
              <p class="pre">{{ r.paymentInstructions }}</p>
            </div>
          }
        }
        @if (r.expiresAt && (r.status === 'PENDING' || r.status === 'CONFIRMED')) {
          <p class="muted small">
            {{
              t('reservations.expires', {
                date: (r.expiresAt | date: 'medium' : undefined : lang.current()),
              })
            }}
          </p>
        }
        @if (r.status === 'COMPLETED' && r.soldAmountCents != null) {
          <p class="muted">
            {{
              t(r.asShop ? 'reservations.sold' : 'reservations.bought', {
                amount: price(r.soldAmountCents, r.currency),
              })
            }}
          </p>
        }
        @if (!r.asShop && r.status === 'CONFIRMED' && r.fulfilment !== 'SHIPPING') {
          <dl class="pickup">
            @if (r.shop.address || r.shop.city) {
              <dt><mat-icon>place</mat-icon></dt>
              <dd>{{ place(r.shop.address, r.shop.city) }}</dd>
            }
            @if (r.shop.openingHours) {
              <dt><mat-icon>schedule</mat-icon></dt>
              <dd class="pre">{{ r.shop.openingHours }}</dd>
            }
            @if (r.shop.phone) {
              <dt><mat-icon>call</mat-icon></dt>
              <dd>
                <a [href]="'tel:' + r.shop.phone">{{ r.shop.phone }}</a>
              </dd>
            }
          </dl>
        }
        @if (r.asShop && r.customer) {
          <p class="muted">
            {{ t('reservations.customer') }}:
            <a [routerLink]="['/u', r.customer.username]">&#64;{{ r.customer.username }}</a>
          </p>
        }

        <div class="actions">
          @if (r.canMarkPaid) {
            <button mat-flat-button (click)="order('paid')" [disabled]="busy()">
              <mat-icon>payments</mat-icon>{{ t('shopBuy.markPaid') }}
            </button>
          }
          @if (r.canShip) {
            <button mat-flat-button (click)="order('ship')" [disabled]="busy()">
              <mat-icon>local_shipping</mat-icon>{{ t('shopBuy.markShipped') }}
            </button>
          }
          @if (r.canReceive) {
            <button mat-flat-button (click)="order('received')" [disabled]="busy()">
              <mat-icon>inventory</mat-icon>{{ t('shopBuy.received') }}
            </button>
          }
          @if (r.canConfirm) {
            <button mat-flat-button (click)="act('confirm')" [disabled]="busy()">
              <mat-icon>check</mat-icon>{{ t('reservations.confirm') }}
            </button>
          }
          @if (r.canComplete) {
            <mat-form-field class="amount" subscriptSizing="dynamic">
              <mat-label>{{ t('reservations.amount') }}</mat-label>
              <input matInput type="number" min="0" step="0.01" [(ngModel)]="amount" />
              <span matTextSuffix>€</span>
            </mat-form-field>
            <button mat-flat-button (click)="act('complete')" [disabled]="busy()">
              <mat-icon>sell</mat-icon>{{ t('reservations.complete') }}
            </button>
          }
          @if (r.canCancel) {
            <button mat-button (click)="cancel()" [disabled]="busy()">
              {{ t(r.kind === 'ORDER' ? 'shopBuy.cancel' : 'reservations.cancel') }}
            </button>
          }
        </div>

        <!-- Comprado y en casa: a la colección con lo pagado, sin buscarlo otra vez (ADR-193) -->
        @if (!r.asShop && r.status === 'COMPLETED' && r.item.id && !added()) {
          <div class="notice info got">
            <span>{{ t('reservations.addIt') }}</span>
            <button mat-flat-button type="button" [disabled]="busy()" (click)="addToCollection()">
              <mat-icon>add</mat-icon>{{ t('reservations.addToCollection') }}
            </button>
          </div>
        }
        @if (r.canReview) {
          <form class="review" (ngSubmit)="sendReview()">
            <strong>{{ t('shopReviews.ask', { shop: r.shop.name }) }}</strong>
            <hc-stars [value]="rating" [pickable]="true" (picked)="rating = $event" />
            <textarea
              name="review"
              [(ngModel)]="reviewText"
              rows="2"
              maxlength="1000"
              [placeholder]="t('shopReviews.placeholder')"
            ></textarea>
            <div>
              <button mat-flat-button type="submit" [disabled]="!rating">
                {{ t('shopReviews.send') }}
              </button>
            </div>
          </form>
        }
        <section class="chat" aria-labelledby="chat-title">
          <h2 id="chat-title">{{ t('reservations.messages') }}</h2>
          @if (r.message) {
            <div class="msg" [class.mine]="!r.asShop">
              <small>{{ t('reservations.initialMessage') }}</small>
              <p>{{ r.message }}</p>
            </div>
          }
          @for (m of messages(); track m.id; let i = $index) {
            <div
              class="msg"
              [class.mine]="m.asShop === r.asShop"
              [class.cont]="continues(i)"
              [title]="m.createdAt | date: 'medium' : undefined : lang.current()"
            >
              <p><hc-rich-text [text]="m.body" /></p>
              @if (ends(i)) {
                <small>
                  @if (m.asShop !== r.asShop) {
                    {{ m.asShop ? r.shop.name : m.author ? '@' + m.author.username : '' }} ·
                  }
                  {{ m.createdAt | date: 'short' : undefined : lang.current() }}
                </small>
              }
            </div>
          } @empty {
            @if (!r.message) {
              <hc-empty-state compact icon="chat" [title]="t('reservations.noMessages')" />
            }
          }
          <form class="send" (ngSubmit)="send()">
            <mat-form-field class="grow" subscriptSizing="dynamic">
              <mat-label>{{ t('reservations.write') }}</mat-label>
              <input matInput name="body" [(ngModel)]="body" maxlength="2000" />
            </mat-form-field>
            <button mat-flat-button type="submit" [disabled]="!body.trim()">
              <mat-icon>send</mat-icon>{{ t('reservations.send') }}
            </button>
          </form>
        </section>
      } @else if (notFound()) {
        <hc-empty-state icon="shopping_bag" [title]="t('reservations.notFound')" />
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
    .back {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      color: var(--mat-sys-primary);
      text-decoration: none;
      margin-bottom: 8px;
    }
    .head {
      display: flex;
      gap: 16px;
      align-items: center;
      h1 {
        margin: 0;
      }
      p {
        margin: 4px 0;
      }
    }
    .cover {
      width: 72px;
      height: 96px;
      flex: none;
      border-radius: var(--hc-radius);
      overflow: hidden;
      display: grid;
      place-items: center;
      background: var(--mat-sys-surface-container);
      img {
        width: 100%;
        height: 100%;
        object-fit: contain;
      }
    }
    .kind {
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      font: var(--mat-sys-label-small);
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
      margin-right: 6px;
    }
    .order {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 8px 16px;
      margin: 16px 0;
      padding: 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      dt {
        font: var(--mat-sys-label-large);
        color: var(--mat-sys-on-surface-variant);
      }
      dd {
        margin: 0;
      }
    }
    .got {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 16px;
      span {
        flex: 1 1 220px;
      }
    }
    .instructions {
      margin: 0 0 16px;
      p {
        margin: 4px 0 0;
      }
    }
    .pre {
      white-space: pre-line;
    }
    .status {
      display: inline-block;
      padding: 2px 10px;
      border-radius: var(--hc-control-radius);
      font: var(--mat-sys-label-medium);
      background: var(--mat-sys-surface-container-high);
      &[data-status='PENDING'] {
        background: var(--mat-sys-tertiary-container);
        color: var(--mat-sys-on-tertiary-container);
      }
      &[data-status='CONFIRMED'] {
        background: var(--mat-sys-primary-container);
        color: var(--mat-sys-on-primary-container);
      }
    }
    .help {
      max-width: 640px;
    }
    .pickup {
      display: grid;
      grid-template-columns: auto 1fr;
      gap: 6px 10px;
      align-items: center;
      dt {
        color: var(--mat-sys-on-surface-variant);
      }
      dd {
        margin: 0;
      }
      .pre {
        white-space: pre-line;
      }
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      align-items: center;
      margin: 12px 0;
    }
    .amount {
      width: 140px;
    }
    .review {
      display: flex;
      flex-direction: column;
      gap: 8px;
      max-width: 720px;
      margin: 12px 0;
      padding: 14px 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      textarea {
        all: unset;
        box-sizing: border-box;
        width: 100%;
        white-space: pre-wrap;
        font: var(--mat-sys-body-large);
      }
    }
    .chat {
      max-width: 720px;
      margin-top: 16px;
      h2 {
        font: var(--mat-sys-title-medium);
      }
    }
    .msg {
      max-width: 80%;
      margin: 6px 0;
      padding: 8px 12px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container);
      small {
        color: var(--mat-sys-on-surface-variant);
      }
      p {
        margin: 0;
        white-space: pre-line;
      }
      small {
        display: block;
        margin-top: 2px;
      }
      /* Mensajes seguidos de la misma persona: juntos y sin repetir quién y la hora */
      &.cont {
        margin-top: -4px;
      }
      &.mine {
        margin-left: auto;
        background: var(--mat-sys-primary-container);
        color: var(--mat-sys-on-primary-container);
        small {
          color: inherit;
          opacity: 0.8;
        }
      }
    }
    .send {
      display: flex;
      gap: 8px;
      align-items: center;
      margin-top: 8px;
      .grow {
        flex: 1;
      }
    }
  `,
})
export class ReservationDetail {
  /** Mismo «lado» de la conversación: la tienda (cualquiera de su equipo) o el cliente. */
  private readonly side = (m: ReservationMessageView) => (m.asShop ? 'shop' : 'customer');

  protected continues(i: number): boolean {
    return continuesGroup(this.messages(), i, this.side);
  }

  protected ends(i: number): boolean {
    return endsGroup(this.messages(), i, this.side);
  }

  private readonly inbox = inject(MessagesService);
  readonly id = input.required<string>();
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);
  protected readonly lang = inject(LanguageService);
  protected readonly r = signal<ReservationView | null>(null);
  protected readonly messages = signal<ReservationMessageView[]>([]);
  protected readonly notFound = signal(false);
  protected readonly busy = signal(false);
  protected body = '';
  protected amount: number | null = null;
  protected rating = 0;
  protected reviewText = '';
  protected readonly total = computed(() => {
    const r = this.r();
    return r ? (r.priceCents * r.quantity) / 100 : null;
  });

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => {
        this.load(id);
        this.inbox.read('RESERVATION', id);
      });
    });
  }

  private load(id: string): void {
    this.api
      .invoke(getReservation, { id })
      .then((r) => {
        this.r.set(r);
        this.amount = r.totalCents / 100;
      })
      .catch(() => this.notFound.set(true));
    this.api
      .invoke(listReservationMessages, { id })
      .then((m) => this.messages.set(m))
      .catch(() => this.messages.set([]));
  }

  protected readonly stage = stageKey;

  protected ok(v: unknown): boolean {
    return !!v;
  }

  /** Ayuda del estado: la de los pedidos según la etapa, la de las reservas según el estado. */
  protected helpKey(r: ReservationView): string {
    const side = r.asShop ? '_shop' : '';
    if (r.kind === 'ORDER') {
      const stage = stageKey(r).replace('shopBuy.stage.', '');
      return 'shopBuy.help.' + stage + side;
    }
    return 'reservations.help.' + r.status + side;
  }

  protected async order(action: 'paid' | 'ship' | 'received'): Promise<void> {
    const id = this.id();
    let tracking: string | null = null;
    if (action === 'ship') {
      tracking = await this.dialogs.prompt({
        title: this.i18n.translate('shopBuy.markShipped'),
        label: this.i18n.translate('shopBuy.trackingOptional'),
        maxLength: 100,
      });
      if (tracking === null) return;
    }
    this.busy.set(true);
    const call =
      action === 'paid'
        ? this.api.invoke(markShopOrderPaid, { id })
        : action === 'ship'
          ? this.api.invoke(shipShopOrder, { id, body: { tracking: tracking || undefined } })
          : this.api.invoke(receiveShopOrder, { id });
    call
      .then((r) => this.r.set(r))
      .catch((e) => this.error(e))
      .finally(() => this.busy.set(false));
  }

  protected async act(action: 'confirm' | 'complete'): Promise<void> {
    const id = this.id();
    if (
      action === 'complete' &&
      !(await this.dialogs.confirm(
        this.i18n.translate('reservations.completeConfirm', {
          title: this.r()?.item.title,
          amount: this.price(Math.round((this.amount ?? 0) * 100), this.r()?.currency ?? 'EUR'),
        }),
        { confirmKey: 'reservations.complete' },
      ))
    ) {
      return;
    }
    this.busy.set(true);
    const call =
      action === 'confirm'
        ? this.api.invoke(confirmReservation, { id })
        : this.api.invoke(completeReservation, {
            id,
            body: { amountCents: this.amount == null ? undefined : Math.round(this.amount * 100) },
          });
    call
      .then((r) => this.r.set(r))
      .catch((e) => this.error(e))
      .finally(() => this.busy.set(false));
  }

  protected async cancel(): Promise<void> {
    const order = this.r()?.kind === 'ORDER';
    const reason = await this.dialogs.prompt({
      title: this.i18n.translate(order ? 'shopBuy.cancel' : 'reservations.cancel'),
      message: this.i18n.translate('reservations.cancelConfirm'),
      label: this.i18n.translate('reservations.cancelReason'),
      maxLength: 500,
      optional: true,
      danger: true,
      confirmKey: order ? 'shopBuy.cancel' : 'reservations.cancel',
      cancelKey: 'reservations.keep',
    });
    if (reason === null) return;
    this.busy.set(true);
    this.api
      .invoke(cancelReservation, { id: this.id(), body: { reason: reason || undefined } })
      .then((r) => this.r.set(r))
      .catch((e) => this.error(e))
      .finally(() => this.busy.set(false));
  }

  protected readonly added = signal(false);

  /** Lo comprado, a mi colección con su precio de compra; si lo deseaba, deja la lista de deseos. */
  protected async addToCollection(): Promise<void> {
    const r = this.r();
    if (!r?.item.id) return;
    this.busy.set(true);
    try {
      const itemId = r.item.id;
      const mine = await this.api.invoke(getMyItem, { itemId }).catch(() => null);
      await this.api.invoke(patchMyItem, {
        itemId,
        body: {
          inCollection: true,
          inWishlist: false,
          quantity: (mine?.inCollection ? mine.quantity : 0) + r.quantity,
          ...(mine?.purchasePriceCents
            ? {}
            : { purchasePriceCents: r.priceCents, purchaseCurrency: r.currency }),
        },
      });
      this.added.set(true);
      this.snack.open(this.i18n.translate('reservations.addedToCollection'), undefined, {
        duration: 3500,
      });
    } catch (e) {
      this.error(e);
    } finally {
      this.busy.set(false);
    }
  }

  protected sendReview(): void {
    this.api
      .invoke(reviewReservation, {
        id: this.id(),
        body: { rating: this.rating, body: this.reviewText.trim() || undefined },
      })
      .then(() => {
        this.snack.open(this.i18n.translate('shopReviews.thanks'), undefined, { duration: 3000 });
        this.r.update((r) => (r ? { ...r, canReview: false } : r));
      })
      .catch((e) => this.error(e));
  }

  protected send(): void {
    const text = this.body.trim();
    if (!text) return;
    this.api
      .invoke(postReservationMessage, { id: this.id(), body: { body: text } })
      .then((m) => {
        this.messages.update((list) => [...list, m]);
        this.body = '';
      })
      .catch((e) => this.error(e));
  }

  /** Dirección y ciudad, o la que haya. */
  protected place(...parts: (string | null | undefined)[]): string {
    return parts.filter(Boolean).join(' · ');
  }

  protected price(cents: number, currency: string): string {
    return formatPrice(cents, currency, this.lang.current());
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
