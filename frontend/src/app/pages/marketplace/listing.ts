import { SmallImage } from '../../shared/small-image';
import { BackLink } from '../../shared/back-link';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { acceptOffer } from '../../api/fn/marketplace-controller/accept-offer';
import { cancelListing } from '../../api/fn/marketplace-controller/cancel-listing';
import { counterOffer } from '../../api/fn/marketplace-controller/counter-offer';
import { getListing } from '../../api/fn/marketplace-controller/get-listing';
import { listListingOffers } from '../../api/fn/marketplace-controller/list-listing-offers';
import { listMyItems } from '../../api/fn/collection-controller/list-my-items';
import { makeOffer } from '../../api/fn/marketplace-controller/make-offer';
import { rejectOffer } from '../../api/fn/marketplace-controller/reject-offer';
import { withdrawOffer } from '../../api/fn/marketplace-controller/withdraw-offer';
import { ListingView } from '../../api/models/listing-view';
import { OfferView } from '../../api/models/offer-view';
import { UserItemView } from '../../api/models/user-item-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { ImageViewerService } from '../../shared/image-viewer';
import { ReportButton } from '../../shared/report-button';
import { money, rating } from './market-utils';
import { Dialogs } from '../../shared/dialogs';
import { MatDialog } from '@angular/material/dialog';
import { firstValueFrom } from 'rxjs';
import { CounterRequest } from '../../api/models/counter-request';
import { ShareButton } from '../../shared/share-button';
import { CounterData, CounterDialog } from './counter-dialog';
import { OfferItems } from './offer-items';
import { Loading } from '../../shared/loading';

/** Importe por todas las unidades, a céntimos. */
function round(price: number | null, units: number): number | null {
  return price === null ? null : Math.round(price * units * 100) / 100;
}

/**
 * Anuncio (/marketplace/:id): fotos y datos, vendedor con su reputación, hacer una oferta
 * (dinero y/o items de la colección para intercambio) y, para el vendedor, sus ofertas
 * con aceptar, rechazar o contraofertar (ADR-053).
 */
@Component({
  selector: 'hc-listing',
  imports: [
    Loading,
    SmallImage,
    BackLink,
    DatePipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    ShareButton,
    TranslocoDirective,
    ReportButton,
    OfferItems,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (notFound()) {
        <h1>{{ t('notFound.title') }}</h1>
        <p>{{ t('notFound.text') }}</p>
      } @else if (l(); as l) {
        <a class="back" hcBack="/marketplace"
          ><mat-icon inline>arrow_back</mat-icon> {{ t('market.title') }}</a
        >
        <div class="layout">
          <section class="photos">
            @if (selected() ?? l.photoUrls[0] ?? l.item.coverUrl; as main) {
              <button
                type="button"
                class="enlarge"
                (click)="viewer.open(l.photoUrls.length ? l.photoUrls : [main], main, l.item.title)"
                [attr.aria-label]="t('viewer.open', { title: l.item.title })"
              >
                <img class="main" [src]="main" [alt]="l.item.title" />
              </button>
            } @else {
              <span class="nophoto"><mat-icon>image</mat-icon></span>
            }
            @if (l.photoUrls.length > 1) {
              <div class="thumbs">
                @for (p of l.photoUrls; track p) {
                  <button
                    type="button"
                    (click)="selected.set(p)"
                    [attr.aria-label]="t('market.photo')"
                  >
                    <img [src]="p" alt="" />
                  </button>
                }
              </div>
            }
          </section>
          <section class="info">
            <a class="item" [routerLink]="['/h', l.item.hobby, 'items', l.item.id]">{{
              t('market.seeItem')
            }}</a>
            <h1 class="page-title">{{ l.item.title }}</h1>
            @if (l.item.detail) {
              <p class="muted detail">{{ l.item.detail }}</p>
            }
            @if (l.status !== 'ACTIVE') {
              <p class="notice info">{{ t('market.status.' + l.status) }}</p>
            }
            <p class="price">
              @if (l.priceCents !== null && l.priceCents !== undefined) {
                {{ price(l.priceCents, l.currency) }}
              }
              <span class="chip">{{ t('market.types.' + l.type) }}</span>
              <hc-share-button [title]="l.item.title" [path]="'/marketplace/' + l.id" />
            </p>
            <dl class="facts">
              @if (l.editionLabel) {
                <dt>{{ t('editions.edition') }}</dt>
                <dd>{{ l.editionLabel }}</dd>
              }
              @if (l.condition) {
                <dt>{{ t('market.condition') }}</dt>
                <dd>{{ t('market.conditions.' + l.condition) }}</dd>
              }
              <dt>{{ t('market.quantity') }}</dt>
              <dd>
                {{ l.quantity }}
                @if (l.quantity > 1 && l.priceCents) {
                  · {{ t('market.eachPrice', { price: price(l.priceCents, l.currency) }) }}
                }
              </dd>
              @if (l.item.valueCents) {
                <dt>{{ t('market.marketValue') }}</dt>
                <dd>{{ price(l.item.valueCents, l.item.valueCurrency ?? 'EUR') }}</dd>
              }
              <dt>{{ t('market.shipping') }}</dt>
              <dd>{{ shippingText(l.shipping) }}</dd>
              @if (l.location) {
                <dt>{{ t('market.location') }}</dt>
                <dd>{{ l.location }}</dd>
              }
              <dt>{{ t('market.published') }}</dt>
              <dd>{{ l.createdAt | date: 'mediumDate' : undefined : language.current() }}</dd>
            </dl>
            @if (l.description) {
              <p class="description">{{ l.description }}</p>
            }
            <p class="seller">
              <mat-icon inline>person</mat-icon>
              <a [routerLink]="['/u', l.seller.username]">{{
                l.seller.displayName || l.seller.username
              }}</a>
              @if (l.seller.ratingCount) {
                ·
                <a [routerLink]="['/u', l.seller.username, 'feedback']">{{
                  stars(l.seller.rating, l.seller.ratingCount)
                }}</a>
              } @else {
                · <span class="muted">{{ t('market.noRatings') }}</span>
              }
            </p>

            @if (l.mine) {
              <div class="actions">
                @if (l.status === 'ACTIVE') {
                  <a mat-stroked-button [routerLink]="['/marketplace', l.id, 'edit']"
                    ><mat-icon>edit</mat-icon>{{ t('common.edit') }}</a
                  >
                  <button mat-button class="danger" (click)="cancel()">
                    <mat-icon>close</mat-icon>{{ t('market.cancelListing') }}
                  </button>
                }
              </div>
            } @else if (l.canOffer) {
              <form class="box" (submit)="$event.preventDefault(); offer()">
                <h2>{{ t('market.makeOffer') }}</h2>
                @if (l.quantity > 1) {
                  <mat-form-field>
                    <mat-label>{{ t('market.units') }}</mat-label>
                    <input
                      matInput
                      type="number"
                      min="1"
                      [max]="l.quantity"
                      name="units"
                      [ngModel]="units()"
                      (ngModelChange)="setUnits($event)"
                    />
                    <mat-hint>{{ t('market.unitsLeft', { count: l.quantity }) }}</mat-hint>
                  </mat-form-field>
                }
                <mat-form-field>
                  <mat-label
                    >{{
                      t(
                        l.type === 'TRADE'
                          ? 'market.extraMoney'
                          : units() > 1
                            ? 'market.amountForAll'
                            : 'market.amount',
                        { count: units() }
                      )
                    }}
                    ({{ l.currency }})</mat-label
                  >
                  <input
                    matInput
                    type="number"
                    min="0"
                    step="0.01"
                    name="amount"
                    [(ngModel)]="amount"
                  />
                  @if (units() > 1 && amount) {
                    <mat-hint>{{
                      t('market.eachPrice', {
                        price: price((amount * 100) / units(), l.currency),
                      })
                    }}</mat-hint>
                  }
                </mat-form-field>
                @if (l.type !== 'SALE') {
                  <p class="muted small">{{ t('market.offerItems') }}</p>
                  <div class="mine-items">
                    @for (u of myItems(); track u.itemId) {
                      <mat-checkbox
                        [checked]="offered().includes(u.item!.id)"
                        (change)="toggleItem(u.item!.id)"
                        ><span class="pick">
                          @if (u.item!.coverUrl) {
                            <img [src]="u.item!.coverUrl | smallImage" alt="" loading="lazy" />
                          }
                          <span
                            >{{ u.item!.title }} <small>{{ pickDetail(u) }}</small></span
                          ></span
                        ></mat-checkbox
                      >
                    } @empty {
                      <span class="muted small">{{ t('market.noItemsToOffer') }}</span>
                    }
                  </div>
                }
                <mat-form-field>
                  <mat-label>{{ t('market.message') }}</mat-label>
                  <textarea
                    matInput
                    name="message"
                    rows="3"
                    maxlength="1000"
                    [(ngModel)]="message"
                  ></textarea>
                </mat-form-field>
                <div>
                  <button
                    mat-flat-button
                    type="submit"
                    [disabled]="busy() || units() < 1 || units() > l.quantity"
                  >
                    {{ t('market.sendOffer') }}
                  </button>
                </div>
              </form>
            } @else if (!auth.isAuthenticated() && l.status === 'ACTIVE') {
              <p>
                <a mat-flat-button routerLink="/login">{{ t('market.loginToOffer') }}</a>
              </p>
            }

            @if (offers().length) {
              <h2>{{ t(l.mine ? 'market.offersReceived' : 'market.yourNegotiation') }}</h2>
              <ul class="offers">
                @for (o of offers(); track o.id) {
                  <li>
                    <div>
                      <strong>{{
                        o.amountCents !== null && o.amountCents !== undefined
                          ? price(o.amountCents, o.currency)
                          : ''
                      }}</strong>
                      @if (o.quantity > 1) {
                        <span class="chip">{{ t('market.unitsN', { count: o.quantity }) }}</span>
                      }
                      @if (o.offeredItems.length) {
                        <span class="chip"
                          ><mat-icon inline>swap_horiz</mat-icon>{{ t('market.inExchange') }}</span
                        >
                        <hc-offer-items class="full" [items]="o.offeredItems" />
                      }
                      <span class="muted small">
                        {{
                          t(o.parentOfferId ? 'market.counterBy' : 'market.offerBy', {
                            username: o.author.username,
                          })
                        }}
                        · {{ o.createdAt | date: 'short' : undefined : language.current() }} ·
                        {{ t('market.offerStatus.' + o.status) }}
                      </span>
                      @if (o.message) {
                        <p class="msg">«{{ o.message }}»</p>
                      }
                    </div>
                    <div class="actions">
                      @if (o.canRespond) {
                        <button mat-flat-button (click)="accept(o)">
                          {{ t('market.accept') }}
                        </button>
                        <button mat-stroked-button (click)="counter(o)">
                          {{ t('market.counter') }}
                        </button>
                        <button mat-button (click)="respond(o, 'reject')">
                          {{ t('market.reject') }}
                        </button>
                      }
                      @if (o.canWithdraw) {
                        <button mat-button (click)="withdraw(o)">{{ t('market.withdraw') }}</button>
                      }
                      @if (o.transactionId) {
                        <a
                          mat-stroked-button
                          [routerLink]="['/marketplace/transactions', o.transactionId]"
                          >{{ t('market.openTransaction') }}</a
                        >
                      }
                    </div>
                  </li>
                }
              </ul>
            }

            <p class="muted small"><mat-icon inline>info</mat-icon> {{ t('market.disclaimer') }}</p>
            @if (auth.isAuthenticated() && !l.mine) {
              <hc-report-button targetType="LISTING" [targetId]="l.id" />
            }
          </section>
        </div>
      } @else {
        <hc-loading />
      }
    </ng-container>
  `,
  styles: `
    .back {
      color: var(--mat-sys-on-surface-variant);
      text-decoration: none;
    }
    .layout {
      display: grid;
      grid-template-columns: minmax(0, 1fr) minmax(0, 1.2fr);
      gap: 24px;
      margin-top: 12px;
    }
    @media (max-width: 760px) {
      .layout {
        grid-template-columns: 1fr;
      }
    }
    .photos .main,
    .nophoto {
      width: 100%;
      aspect-ratio: 4 / 3;
      object-fit: contain;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container);
      display: grid;
      place-items: center;
    }
    .enlarge {
      display: block;
      width: 100%;
      padding: 0;
      border: 0;
      background: none;
      cursor: zoom-in;
    }
    .thumbs {
      display: flex;
      gap: 8px;
      margin-top: 8px;
      flex-wrap: wrap;
      button {
        border: 0;
        padding: 0;
        background: none;
        cursor: pointer;
      }
      img {
        width: 64px;
        height: 64px;
        object-fit: contain;
        border-radius: var(--hc-radius-sm);
      }
    }
    .detail {
      margin: -8px 0 8px;
    }
    .pick {
      display: flex;
      align-items: center;
      gap: 10px;
      padding: 4px 0;
      img {
        width: 32px;
        height: 44px;
        object-fit: contain;
      }
      small {
        display: block;
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .full {
      flex-basis: 100%;
    }
    .item {
      font: var(--mat-sys-label-large);
    }
    .price {
      font: var(--mat-sys-headline-small);
      display: flex;
      align-items: center;
      gap: 8px;
      flex-wrap: wrap;
    }
    .chip {
      font: var(--mat-sys-label-small);
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      margin-right: 4px;
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
    .facts {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 4px 16px;
      dt {
        color: var(--mat-sys-on-surface-variant);
      }
      dd {
        margin: 0;
      }
    }
    .description {
      white-space: pre-line;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .box {
      display: flex;
      flex-direction: column;
      padding: 16px;
      margin: 16px 0;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      h2 {
        margin: 0 0 12px;
        font: var(--mat-sys-title-medium);
      }
    }
    .mine-items {
      display: flex;
      flex-direction: column;
      max-height: 280px;
      overflow: auto;
      margin-bottom: 12px;
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin: 8px 0;
    }
    .danger {
      color: var(--mat-sys-error);
    }
    .offers {
      list-style: none;
      padding: 0;
      li {
        padding: 12px 0;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
        div:first-child {
          display: flex;
          flex-wrap: wrap;
          gap: 6px;
          align-items: center;
        }
      }
    }
    .msg {
      flex-basis: 100%;
      margin: 4px 0 0;
    }
  `,
})
export class ListingPage {
  private readonly api = inject(Api);
  protected readonly viewer = inject(ImageViewerService);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly auth = inject(AuthService);
  protected readonly language = inject(LanguageService);
  private readonly dialogs = inject(Dialogs);
  readonly id = input.required<string>();
  protected readonly l = signal<ListingView | null>(null);
  protected readonly offers = signal<OfferView[]>([]);
  protected readonly myItems = signal<UserItemView[]>([]);
  protected readonly offered = signal<string[]>([]);
  protected readonly selected = signal<string | null>(null);
  protected readonly notFound = signal(false);
  protected readonly busy = signal(false);
  protected amount: number | null = null;
  /** Unidades que se piden; el importe de la oferta es por todas. */
  protected readonly units = signal(1);
  private readonly dialog = inject(MatDialog);
  protected message = '';

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => this.load(id));
    });
  }

  private load(id: string): void {
    this.notFound.set(false);
    this.api
      .invoke(getListing, { id })
      .then((l) => {
        const first = this.l()?.id !== l.id;
        this.l.set(l);
        // La oferta parte del precio pedido
        if (first) this.setUnits(1);
        if (this.auth.isAuthenticated()) {
          this.api
            .invoke(listListingOffers, { id })
            .then((o) => this.offers.set(o))
            .catch(() => this.offers.set([]));
          if (l.canOffer && l.type !== 'SALE') {
            this.api
              .invoke(listMyItems, { hobby: l.item.hobby, inCollection: true, size: 100 })
              .then((p) =>
                this.myItems.set(p.content.filter((u) => u.item && u.item.id !== l.item.id)),
              );
          }
        }
      })
      .catch(() => this.notFound.set(true));
  }

  protected price(cents: number, currency: string): string {
    return money(cents, currency, this.language.current());
  }

  protected stars(value: number | null | undefined, count: number): string {
    return rating(value, count, this.language.current());
  }

  protected shippingText(options: string[]): string {
    return options.map((o) => this.i18n.translate('market.shippingOptions.' + o)).join(', ');
  }

  protected setUnits(value: number | null): void {
    const l = this.l();
    const before = this.units();
    const units = Math.trunc(Number(value) || 0);
    const asked = l?.type !== 'TRADE' && l?.priceCents ? l.priceCents / 100 : null;
    // Si no ha cambiado el importe, sigue al precio pedido
    const untouched = this.amount === null || this.amount === round(asked, before);
    this.units.set(units);
    if (l?.canOffer && asked !== null && untouched) this.amount = round(asked, Math.max(1, units));
  }

  protected pickDetail(u: UserItemView): string {
    const m = u.item?.market;
    return [
      u.item?.detail,
      m?.amountCents ? money(m.amountCents, m.currency ?? 'EUR', this.language.current()) : null,
    ]
      .filter(Boolean)
      .join(' · ');
  }

  protected toggleItem(id: string): void {
    this.offered.update((ids) => (ids.includes(id) ? ids.filter((x) => x !== id) : [...ids, id]));
  }

  protected offer(): void {
    const l = this.l();
    if (!l) return;
    this.busy.set(true);
    this.api
      .invoke(makeOffer, {
        id: l.id,
        body: {
          amountCents:
            this.amount !== null && this.amount !== undefined && String(this.amount) !== ''
              ? Math.round(Number(this.amount) * 100)
              : undefined,
          offeredItemIds: this.offered().length ? this.offered() : undefined,
          message: this.message.trim() || undefined,
          quantity: this.units(),
        },
      })
      .then(() => {
        this.snack.open(this.i18n.translate('market.offerSent'), undefined, { duration: 3000 });
        this.amount = null;
        this.message = '';
        this.offered.set([]);
        this.units.set(1);
        this.load(l.id);
      })
      .catch((e) => this.error(e))
      .finally(() => this.busy.set(false));
  }

  /** Lo que se ofrece, en una línea: «2 unidades · 5,00 € · Sol Ring». */
  private summary(o: OfferView): string {
    return [
      o.quantity > 1 ? this.i18n.translate('market.unitsN', { count: o.quantity }) : null,
      o.amountCents !== null && o.amountCents !== undefined
        ? this.price(o.amountCents, o.currency)
        : null,
      ...o.offeredItems.map((i) => (i.detail ? `${i.title} (${i.detail})` : i.title)),
    ]
      .filter(Boolean)
      .join(' · ');
  }

  protected async accept(o: OfferView): Promise<void> {
    const ok = await this.dialogs.confirm(
      this.i18n.translate('market.acceptConfirm', {
        username: this.l()?.mine ? o.buyer.username : this.l()?.seller.username,
        offer: this.summary(o),
        title: this.l()?.item.title,
      }),
      { confirmKey: 'market.accept' },
    );
    if (ok) this.respond(o, 'accept');
  }

  protected respond(o: OfferView, action: 'accept' | 'reject'): void {
    const call =
      action === 'accept'
        ? this.api.invoke(acceptOffer, { id: o.id })
        : this.api.invoke(rejectOffer, { id: o.id });
    call
      .then((r) => {
        if (action === 'accept' && r.transactionId) {
          this.router.navigate(['/marketplace/transactions', r.transactionId]);
        } else {
          this.load(this.id());
        }
      })
      .catch((e) => this.error(e));
  }

  protected async counter(o: OfferView): Promise<void> {
    const ref = this.dialog.open<CounterDialog, CounterData, CounterRequest | null>(CounterDialog, {
      data: { offer: o, available: this.l()?.quantity ?? 1, previous: this.summary(o) },
    });
    const body = await firstValueFrom(ref.afterClosed());
    if (!body) return;
    this.api
      .invoke(counterOffer, { id: o.id, body })
      .then(() => this.load(this.id()))
      .catch((e) => this.error(e));
  }

  protected withdraw(o: OfferView): void {
    this.api
      .invoke(withdrawOffer, { id: o.id })
      .then(() => this.load(this.id()))
      .catch((e) => this.error(e));
  }

  protected async cancel(): Promise<void> {
    if (
      !(await this.dialogs.confirm(this.i18n.translate('market.cancelConfirm'), { danger: true }))
    )
      return;
    this.api
      .invoke(cancelListing, { id: this.id() })
      .then(() => this.load(this.id()))
      .catch((e) => this.error(e));
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
