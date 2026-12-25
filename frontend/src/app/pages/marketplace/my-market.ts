import { SmallImage } from '../../shared/small-image';
import { KeepTab } from '../../shared/back-link';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTabsModule } from '@angular/material/tabs';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { HobbyChips, hobbyFilter, tallyBy } from '../../shared/hobby-filter';
import { Api } from '../../api/api';
import { listMyListings } from '../../api/fn/marketplace-controller/list-my-listings';
import { listMyOffers } from '../../api/fn/marketplace-controller/list-my-offers';
import { listMyTransactions } from '../../api/fn/marketplace-controller/list-my-transactions';
import { ListingSummaryView } from '../../api/models/listing-summary-view';
import { OfferView } from '../../api/models/offer-view';
import { TransactionView } from '../../api/models/transaction-view';
import { LanguageService } from '../../core/i18n/language.service';
import { EmptyState } from '../../shared/states';
import { money } from './market-utils';

/** Mis anuncios y ofertas (/marketplace/me): mis anuncios, ofertas y transacciones. */
@Component({
  selector: 'hc-my-market',
  imports: [
    EmptyState,
    SmallImage,
    HobbyChips,
    KeepTab,
    DatePipe,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatTabsModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <header class="head">
        <h1 class="page-title">{{ t('market.mine') }}</h1>
        <a mat-flat-button routerLink="/marketplace/sell"
          ><mat-icon>add</mat-icon>{{ t('market.sellSomething') }}</a
        >
        <a mat-stroked-button routerLink="/marketplace"
          ><mat-icon>storefront</mat-icon>{{ t('market.title') }}</a
        >
      </header>
      <hc-hobby-chips [filter]="filter" />
      <mat-tab-group hcKeepTab animationDuration="0ms">
        <mat-tab [label]="tab('transactions', deals().length)">
          <ul class="list">
            @for (x of deals(); track x.id) {
              <li>
                <a [routerLink]="['/marketplace/transactions', x.id]">
                  @if (x.item.coverUrl) {
                    <img [src]="x.item.coverUrl | smallImage" alt="" />
                  }
                  <div>
                    <strong>{{ x.item.title }}</strong>
                    <span class="muted small">
                      {{ t('market.roles.' + x.role) }} ·
                      {{ x.role === 'SELLER' ? '@' + x.buyer.username : '@' + x.seller.username }}
                      @if (x.amountCents !== null && x.amountCents !== undefined) {
                        · {{ price(x.amountCents, x.currency) }}
                      }
                    </span>
                  </div>
                  <span
                    class="tag"
                    [class.ok]="x.status === 'COMPLETED'"
                    [class.bad]="x.status === 'DISPUTED'"
                    >{{ t('market.txStatus.' + x.status) }}</span
                  >
                </a>
              </li>
            } @empty {
              <li>
                <hc-empty-state compact icon="handshake" [title]="t('market.noTransactions')">
                  <a mat-stroked-button routerLink="/marketplace">{{ t('market.browse') }}</a>
                </hc-empty-state>
              </li>
            }
          </ul>
        </mat-tab>
        <mat-tab [label]="tab('offers', pendingOffers())">
          <ul class="list">
            @for (o of bids(); track o.id) {
              <li>
                <a
                  [routerLink]="
                    o.transactionId
                      ? ['/marketplace/transactions', o.transactionId]
                      : ['/marketplace', o.listingId]
                  "
                >
                  @if (o.item.coverUrl) {
                    <img [src]="o.item.coverUrl | smallImage" alt="" />
                  }
                  <div>
                    <strong>{{ o.item.title }}</strong>
                    <span class="muted small">
                      {{
                        t(o.parentOfferId ? 'market.counterBy' : 'market.offerBy', {
                          username: o.author.username,
                        })
                      }}
                      @if (o.amountCents !== null && o.amountCents !== undefined) {
                        · {{ price(o.amountCents, o.currency) }}
                      }
                      @if (o.offeredItems.length) {
                        · {{ t('market.plusItems', { count: o.offeredItems.length }) }}
                      }
                      · {{ o.createdAt | date: 'short' : undefined : language.current() }}
                    </span>
                  </div>
                  <span class="tag" [class.ok]="o.canRespond">{{
                    o.canRespond ? t('market.yourTurn') : t('market.offerStatus.' + o.status)
                  }}</span>
                </a>
              </li>
            } @empty {
              <li>
                <hc-empty-state compact icon="local_offer" [title]="t('market.noOffers')">
                  <a mat-stroked-button routerLink="/marketplace">{{ t('market.browse') }}</a>
                </hc-empty-state>
              </li>
            }
          </ul>
        </mat-tab>
        <mat-tab [label]="tab('listings', ads().length)">
          <ul class="list">
            @for (l of ads(); track l.id) {
              <li>
                <a [routerLink]="['/marketplace', l.id]">
                  @if (l.photoUrl) {
                    <img [src]="l.photoUrl | smallImage" alt="" />
                  }
                  <div>
                    <strong>{{ l.item.title }}</strong>
                    <span class="muted small">
                      {{ t('market.types.' + l.type) }}
                      @if (l.priceCents !== null && l.priceCents !== undefined) {
                        · {{ price(l.priceCents, l.currency) }}
                      }
                    </span>
                  </div>
                  <span class="tag" [class.ok]="l.status === 'ACTIVE'">{{
                    t('market.status.' + l.status)
                  }}</span>
                </a>
              </li>
            } @empty {
              <li>
                <hc-empty-state compact icon="sell" [title]="t('market.noListings')">
                  <a mat-stroked-button routerLink="/marketplace/sell">{{
                    t('market.sellSomething')
                  }}</a>
                </hc-empty-state>
              </li>
            }
          </ul>
        </mat-tab>
      </mat-tab-group>
    </ng-container>
  `,
  styles: `
    .head .page-title {
      margin-inline-end: auto;
    }
    .head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 12px;
      flex-wrap: wrap;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .list {
      list-style: none;
      padding: 0;
      max-width: 860px;
      a:not(.mat-mdc-button-base) {
        display: flex;
        gap: 12px;
        align-items: center;
        padding: 10px 0;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
        color: inherit;
        text-decoration: none;
      }
      img {
        width: 48px;
        height: 48px;
        object-fit: contain;
        border-radius: var(--hc-radius-sm);
      }
      div {
        flex: 1;
        min-width: 0;
        display: flex;
        flex-direction: column;
      }
    }
    .tag {
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-surface-container-high);
      font: var(--mat-sys-label-medium);
      white-space: nowrap;
    }
    .tag.ok {
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
    .tag.bad {
      background: var(--mat-sys-error-container);
      color: var(--mat-sys-on-error-container);
    }
  `,
})
export class MyMarket implements OnInit {
  private readonly i18n = inject(TranslocoService);
  private readonly api = inject(Api);
  protected readonly language = inject(LanguageService);
  protected readonly listings = signal<ListingSummaryView[]>([]);
  protected readonly offers = signal<OfferView[]>([]);
  protected readonly transactions = signal<TransactionView[]>([]);
  private readonly loaded = signal(false);
  private readonly hobbyOf = (x: { item: { hobby: string } }) => x.item.hobby;
  /** Lo de un hobby cada vez (ADR-192). */
  protected readonly filter = hobbyFilter({
    remember: 'mine',
    counts: computed(() =>
      this.loaded()
        ? tallyBy<{ item: { hobby: string } }>(
            [...this.transactions(), ...this.offers(), ...this.listings()],
            this.hobbyOf,
          )
        : null,
    ),
  });
  protected readonly deals = computed(() => this.filter.only(this.transactions(), this.hobbyOf));
  protected readonly bids = computed(() => this.filter.only(this.offers(), this.hobbyOf));
  protected readonly ads = computed(() => this.filter.only(this.listings(), this.hobbyOf));
  protected readonly pendingOffers = computed(
    () => this.bids().filter((x) => x.status === 'PENDING').length,
  );

  ngOnInit(): void {
    void Promise.allSettled([
      this.api.invoke(listMyTransactions).then((t) => this.transactions.set(t)),
      this.api.invoke(listMyOffers).then((o) => this.offers.set(o)),
      this.api.invoke(listMyListings).then((l) => this.listings.set(l)),
    ]).then(() => this.loaded.set(true));
  }

  protected price(cents: number, currency: string): string {
    return money(cents, currency, this.language.current());
  }

  /** Con cuántos hay, si hay: sin ceros caben las tres en un móvil. */
  protected tab(name: string, count: number): string {
    return this.i18n.translate('market.tabs.' + name) + (count ? ` (${count})` : '');
  }
}
