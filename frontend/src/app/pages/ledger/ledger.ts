import { SmallImage } from '../../shared/small-image';
import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule } from '@angular/material/menu';
import { MatSnackBar } from '@angular/material/snack-bar';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';
import { Api } from '../../api/api';
import { fillMyLedgerFromCollection } from '../../api/fn/ledger-controller/fill-my-ledger-from-collection';
import { previewMyLedgerImport } from '../../api/fn/ledger-controller/preview-my-ledger-import';
import { getShop } from '../../api/fn/shops-controller/get-shop';
import { LedgerLotView } from '../../api/models/ledger-lot-view';
import { LedgerStatsView } from '../../api/models/ledger-stats-view';
import { MyItems } from '../../core/collection/my-items.service';
import { RecordPreferences } from '../../core/collection/record-preferences.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { keepSignals } from '../../core/navigation/back.service';
import { CoverPlaceholder } from '../../shared/cover-placeholder';
import { Dialogs } from '../../shared/dialogs';
import { money } from '../../shared/money';
import { GENERAL, HobbyChips, hobbyFilter, HobbyTally } from '../../shared/hobby-filter';
import { onPhone } from '../../shared/screen';
import { MoneyDelta } from '../../shared/money-delta';
import { MoneyMove } from '../../shared/money-move';
import { LedgerMonths } from './ledger-months';
import { LedgerMoves } from './ledger-moves';
import { LedgerNav } from './ledger-nav';
import { LedgerReport } from './ledger-report';
import { LedgerWorth } from './ledger-worth';
import { DealTag, percentOf } from './deal';
import { openLedgerDialog } from './ledger-dialog';
import { openLinkDialog } from './link-dialog';
import { openSellDialog } from './sell-dialog';
import { openTradeDialog } from './trade-dialog';
import { LedgerStore } from './ledger-store';
import { openPurchaseDialog } from './purchase-dialog';
import { Loading } from '../../shared/loading';

const SIZE = 30;

type Show = 'all' | 'open' | 'sold' | 'unlinked';

/**
 * Compras y ventas (/ledger y /shop/:slug/ledger, ADR-197): lo que se compra y se vende, y cuánto se
 * ha ganado o perdido. Lo elegido (año, hobby) va en la dirección.
 */
@Component({
  selector: 'hc-ledger',
  imports: [
    DealTag,
    SmallImage,
    CoverPlaceholder,
    DatePipe,
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    HobbyChips,
    MatInputModule,
    MatMenuModule,
    Loading,
    LedgerMonths,
    LedgerMoves,
    LedgerNav,
    LedgerReport,
    LedgerWorth,
    MoneyDelta,
    MoneyMove,
    RouterLink,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <div class="head">
        <h1 class="page-title">
          {{ t('ledger.title') }}
        </h1>
        <div class="actions">
          @if (!phone() && fair(); as h) {
            <a mat-stroked-button [routerLink]="['/h', h, 'fair']">
              <mat-icon>handshake</mat-icon>{{ t('fair.title') }}
            </a>
          }
          @if (!slug() && !phone()) {
            <button mat-button (click)="bring()">
              <mat-icon>move_to_inbox</mat-icon>{{ t('ledger.bring') }}
            </button>
          }
          @if (!phone()) {
            <button mat-stroked-button (click)="buyMany()">
              <mat-icon>receipt_long</mat-icon>{{ t('ledger.purchase.new') }}
            </button>
            <button mat-stroked-button (click)="sellMany()">
              <mat-icon>sell</mat-icon>{{ t('ledger.trades.sellMany') }}
            </button>
          }
          <button mat-stroked-button (click)="add(true)">
            <mat-icon>point_of_sale</mat-icon>{{ t('ledger.addSale') }}
          </button>
          <button mat-flat-button (click)="add(false)">
            <mat-icon>add_shopping_cart</mat-icon>{{ t('ledger.addBuy') }}
          </button>
          @if (phone()) {
            <!-- Lo que se usa menos, recogido (ADR-257) -->
            <button
              mat-icon-button
              [matMenuTriggerFor]="extra"
              [attr.aria-label]="t('ledger.more')"
            >
              <mat-icon>more_vert</mat-icon>
            </button>
            <mat-menu #extra="matMenu">
              <button mat-menu-item (click)="buyMany()">
                <mat-icon>receipt_long</mat-icon>{{ t('ledger.purchase.new') }}
              </button>
              <button mat-menu-item (click)="sellMany()">
                <mat-icon>sell</mat-icon>{{ t('ledger.trades.sellMany') }}
              </button>
              @if (!slug()) {
                <button mat-menu-item (click)="bring()">
                  <mat-icon>move_to_inbox</mat-icon>{{ t('ledger.bring') }}
                </button>
                @if (fair(); as h) {
                  <a mat-menu-item [routerLink]="['/h', h, 'fair']">
                    <mat-icon>handshake</mat-icon>{{ t('fair.title') }}
                  </a>
                }
              }
            </mat-menu>
          }
        </div>
      </div>
      <hc-ledger-nav [slug]="slug()" />

      @if (failed(); as key) {
        <p class="notice error">
          <mat-icon>error</mat-icon> {{ t(key) }}
          <button mat-button (click)="load()">{{ t('common.retry') }}</button>
        </p>
      } @else if (!stats()) {
        <hc-loading />
      }

      @if (stats(); as s) {
        <div class="pickers">
          <hc-hobby-chips [filter]="filter" />
          @if (s.years.length) {
            <mat-chip-listbox
              class="hc-scroll-chips"
              [attr.aria-label]="t('ledger.when')"
              [value]="year() ?? 0"
              hideSingleSelectionIndicator
            >
              <mat-chip-option
                [value]="0"
                [selectable]="year() !== null"
                (click)="go({ year: null })"
                >{{ t('ledger.always') }}</mat-chip-option
              >
              @for (y of s.years; track y) {
                <mat-chip-option
                  [value]="y"
                  [selectable]="year() !== y"
                  (click)="go({ year: y })"
                  >{{ y }}</mat-chip-option
                >
              }
            </mat-chip-listbox>
          }
          @if (s.currencies.length > 1) {
            <mat-chip-listbox
              class="hc-scroll-chips"
              [attr.aria-label]="t('attributeForm.currency')"
              [value]="s.currency"
              hideSingleSelectionIndicator
            >
              @for (c of s.currencies; track c) {
                <mat-chip-option
                  [value]="c"
                  [selectable]="s.currency !== c"
                  (click)="go({ currency: c })"
                  >{{ c }}</mat-chip-option
                >
              }
            </mat-chip-listbox>
          }
        </div>

        @if (empty()) {
          <section class="panel start">
            <mat-icon aria-hidden="true">currency_exchange</mat-icon>
            <h2>{{ t('ledger.emptyTitle') }}</h2>
            <p>{{ t(slug() ? 'ledger.emptyShop' : 'ledger.empty') }}</p>
          </section>
        } @else {
          <section class="tiles">
            <div class="tile main">
              <span>{{ t(s.profitCents < 0 ? 'ledger.lost' : 'ledger.won') }}</span>
              <strong [class.up]="s.profitCents > 0" [class.down]="s.profitCents < 0">{{
                signed(s.profitCents)
              }}</strong>
              <small>
                @if (s.costOfSoldCents) {
                  {{ t('ledger.margin', { percent: percent(s.profitCents, s.costOfSoldCents) }) }}
                }
                @if (s.unknownCost) {
                  {{ t('ledger.unknownCost', { count: s.unknownCost }) }}
                }
              </small>
            </div>
            <div class="tile">
              <span>{{ t('ledger.income') }}</span>
              <strong>{{ fmt(s.incomeCents) }}</strong>
              <small>{{ t('ledger.soldUnits', { count: s.soldUnits }) }}</small>
              <hc-deal-tag [percent]="percentOf(s.soldPricedCents, s.soldValueCents)" />
            </div>
            <div class="tile">
              <span>{{ t('ledger.spent') }}</span>
              <strong>{{ fmt(s.spentCents) }}</strong>
              <small>{{
                t('ledger.balance', { amount: signed(s.incomeCents - s.spentCents) })
              }}</small>
              <hc-deal-tag
                kind="bought"
                [percent]="percentOf(s.boughtPricedCents, s.boughtValueCents)"
              />
            </div>
            <div class="tile">
              <span>{{ t('ledger.toSell') }}</span>
              <strong>{{ fmt(s.openCents) }}</strong>
              <small>{{ t('ledger.openUnits', { count: s.openUnits }) }}</small>
              @if (s.openValuedCostCents) {
                <hc-money-delta
                  gain
                  [now]="s.openValueCents"
                  [before]="s.openValuedCostCents"
                  [currency]="s.currency"
                  >{{ t('ledger.ifSoldNow') }}</hc-money-delta
                >
              }
            </div>
            @if (s.won + s.lost > 0) {
              <div class="tile hits" [style.--part.%]="(s.won * 100) / (s.won + s.lost)">
                <span>{{ t('ledger.hits') }}</span>
                <strong>{{ percent(s.won, s.won + s.lost) }}</strong>
                <small>{{ t('ledger.hitsHint', { won: s.won, lost: s.lost }) }}</small>
              </div>
            }
          </section>

          <div class="two">
            @if (book(); as b) {
              @if (s.openValuedCostCents) {
                <hc-ledger-worth
                  [store]="b"
                  [stats]="s"
                  [hobby]="filter.hobby() ?? undefined"
                  [version]="version()"
                />
              }
            }
            <hc-ledger-months [stats]="s" />
          </div>
          <hc-ledger-moves [stats]="s" />

          @if (book(); as b) {
            <hc-ledger-report
              [store]="b"
              [hobby]="filter.hobby() ?? ''"
              [currency]="s.currency"
              [version]="version()"
            />
          }

          <div class="filters">
            <mat-chip-listbox
              [attr.aria-label]="t('ledger.show')"
              class="hc-scroll-chips"
              [value]="show()"
              hideSingleSelectionIndicator
            >
              @for (v of shows(); track v) {
                <mat-chip-option
                  [value]="v"
                  [selectable]="show() !== v"
                  (click)="show.set(v); reloadLots()"
                  >{{ t('ledger.shows.' + v) }}</mat-chip-option
                >
              }
            </mat-chip-listbox>
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('ledger.search') }}</mat-label>
              <mat-icon matPrefix>search</mat-icon>
              <input matInput type="search" #box [value]="q()" (input)="search(box.value)" />
            </mat-form-field>
          </div>
          @if (purchase()) {
            <p class="only">
              {{ t('ledger.purchase.only') }}
              <button mat-button (click)="purchase.set(null); reloadLots()">
                {{ t('ledger.purchase.all') }}
              </button>
            </p>
          }
          <ul class="lots">
            @for (l of lots(); track l.id) {
              <li animate.leave="hc-leave-row">
                <span class="cover">
                  @if (l.coverUrl) {
                    <img [src]="l.coverUrl | smallImage" alt="" loading="lazy" />
                  } @else {
                    <hc-cover-placeholder icon="sell" />
                  }
                </span>
                <div class="what">
                  @if (l.itemId && l.hobby) {
                    <a class="name" [routerLink]="['/h', l.hobby, 'items', l.itemId]">{{
                      l.title
                    }}</a>
                  } @else {
                    <span class="name">{{ l.title }}</span>
                  }
                  <small>
                    @if (l.detail) {
                      {{ l.detail }} ·
                    }
                    ×{{ l.quantity }} ·
                    {{
                      l.buyCents === undefined || l.buyCents === null
                        ? t('ledger.noCost')
                        : t('ledger.boughtFor', { amount: fmt(l.buyCents, l.currency) })
                    }}
                    @if (l.boughtOn) {
                      · {{ l.boughtOn | date: 'mediumDate' : undefined : language.current() }}
                    }
                  </small>
                  @if (l.soldOn) {
                    <small>
                      {{ t('ledger.soldFor', { amount: fmt(l.sellCents!, l.currency) }) }}
                      @if (l.costsCents) {
                        ({{ t('ledger.minusCosts', { amount: fmt(l.costsCents, l.currency) }) }})
                      }
                      · {{ l.soldOn | date: 'mediumDate' : undefined : language.current() }}
                    </small>
                  }
                  @if (l.note) {
                    <small class="note">{{ l.note }}</small>
                  }
                  @if (l.match) {
                    <button mat-button class="match" (click)="link(l)">
                      <mat-icon>add_link</mat-icon>{{ t('ledger.link.found') }}
                    </button>
                  }
                </div>
                <div class="result">
                  @if (l.soldOn) {
                    <hc-deal-tag [percent]="percentOf(l.sellCents, l.sellValueCents)" />
                  } @else {
                    <hc-deal-tag kind="bought" [percent]="percentOf(l.buyCents, l.buyValueCents)" />
                  }
                  <!-- De lo que costó a lo que se cobró o a lo que vale hoy (ADR-380) -->
                  @if (move(l); as m) {
                    <hc-money-move [was]="m.was" [now]="m.now" [currency]="l.currency" />
                  } @else if (!l.soldOn && l.valueCents) {
                    <small>{{
                      t('ledger.worthNow', { amount: fmt(l.valueCents, l.currency) })
                    }}</small>
                  }
                  @if (!l.soldOn) {
                    <button mat-stroked-button (click)="sell(l)">{{ t('ledger.sell') }}</button>
                  }
                </div>
                <button
                  mat-icon-button
                  [matMenuTriggerFor]="menu"
                  [attr.aria-label]="t('quickAdd.moreOf', { title: l.title })"
                >
                  <mat-icon>more_vert</mat-icon>
                </button>
                <mat-menu #menu="matMenu">
                  @if (l.purchaseId && purchase() !== l.purchaseId) {
                    <button mat-menu-item (click)="purchase.set(l.purchaseId); reloadLots()">
                      <mat-icon>receipt_long</mat-icon>{{ t('ledger.purchase.see') }}
                    </button>
                  }
                  @if (!l.itemId) {
                    <button mat-menu-item (click)="link(l)">
                      <mat-icon>add_link</mat-icon>{{ t('ledger.link.action') }}
                    </button>
                  }
                  <button mat-menu-item (click)="edit(l)">
                    <mat-icon>edit</mat-icon>{{ t('common.edit') }}
                  </button>
                  @if (l.soldOn) {
                    <button mat-menu-item (click)="reopen(l)">
                      <mat-icon>undo</mat-icon>{{ t('ledger.reopen') }}
                    </button>
                  }
                  <button mat-menu-item (click)="remove(l)">
                    <mat-icon>delete</mat-icon>{{ t('common.delete') }}
                  </button>
                </mat-menu>
              </li>
            } @empty {
              @if (!loading()) {
                <li class="muted">{{ t('ledger.nothing') }}</li>
              }
            }
          </ul>
          @if (lots().length < total()) {
            <button mat-stroked-button class="more" [disabled]="loading()" (click)="more()">
              {{ t('catalog.more') }}
            </button>
          }
        }
        @if (!empty()) {
          <p class="muted small">
            {{ t('ledger.how') }}
            @if (!slug()) {
              <a routerLink="/money">{{ t('money.title') }}</a>
            }
          </p>
        }
      }
    </ng-container>
  `,
  styles: `
    .head,
    .actions {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;
    }
    @media (max-width: 599.98px) {
      /* Los dos de siempre y «Más», en una fila */
      .actions {
        flex: 1 1 100%;
        flex-wrap: nowrap;
        > .mat-mdc-unelevated-button,
        > .mat-mdc-outlined-button {
          flex: 1 1 auto;
          padding: 0 8px;
        }
      }
    }
    .head {
      justify-content: space-between;
    }
    .lead,
    .muted,
    small {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .up {
      color: var(--hc-gain);
    }
    .down {
      color: var(--hc-loss);
    }
    .pickers {
      display: flex;
      flex-direction: column;
      gap: 8px;
      margin: 0 0 16px;
    }
    .tiles {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
      gap: 12px;
      margin-bottom: 16px;
    }
    .tile {
      display: flex;
      flex-direction: column;
      gap: 2px;
      min-width: 0;
      padding: 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container);
      > span,
      small {
        color: var(--mat-sys-on-surface-variant);
        font: var(--mat-sys-body-small);
      }
      > strong {
        font: var(--mat-sys-headline-small);
      }
      &.main > strong {
        font: var(--mat-sys-headline-large);
      }
    }
    .panel {
      display: block;
      min-width: 0;
      margin-bottom: 16px;
      padding: 16px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      h2 {
        margin: 0 0 12px;
        font: var(--mat-sys-title-medium);
      }
    }
    .start {
      text-align: center;
      padding: 32px 16px;
      mat-icon {
        font-size: 48px;
        width: 48px;
        height: 48px;
        color: var(--mat-sys-primary);
      }
      p {
        max-width: 52ch;
        margin: 0 auto;
      }
    }
    .match {
      align-self: flex-start;
      margin-left: -12px;
    }
    .two {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(min(100%, 480px), 1fr));
      gap: 16px;
      margin-bottom: 16px;
    }
    /* Una al lado de la otra, acaban a la misma altura */
    @media (min-width: 1280px) {
      hc-ledger-worth + hc-ledger-months {
        --chart-height: 246px;
      }
    }
    .tile hc-deal-tag {
      align-self: flex-start;
    }
    /* Cuántas han salido bien, en un anillo */
    .hits {
      position: relative;
      padding-right: 72px;
      &::after {
        content: '';
        position: absolute;
        top: 16px;
        right: 16px;
        width: 48px;
        height: 48px;
        border-radius: 50%;
        background: conic-gradient(var(--hc-gain) var(--part), var(--hc-loss) 0);
        mask: radial-gradient(closest-side, transparent 68%, #000 70%);
      }
    }
    .lots {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    .only {
      display: flex;
      align-items: center;
      gap: 8px;
      margin: 0;
    }
    .filters {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 16px;
      margin: 8px 0;
      mat-form-field {
        flex: 1 1 220px;
        max-width: 360px;
      }
    }
    .lots li {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 8px 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .cover {
      position: relative;
      flex: none;
      width: 40px;
      height: 54px;
      overflow: hidden;
      border-radius: var(--hc-radius-sm);
      img {
        width: 100%;
        height: 100%;
        object-fit: contain;
      }
    }
    .what {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
      overflow-wrap: anywhere;
    }
    .name {
      color: inherit;
      text-decoration: none;
      font: var(--mat-sys-title-small);
    }
    a.name:hover {
      text-decoration: underline;
    }
    .note {
      font-style: italic;
    }
    .result {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: flex-end;
      gap: 4px 12px;
      hc-money-move {
        flex: 0 1 260px;
      }
    }
    /* En columnas: se comparan de un vistazo */
    @media (min-width: 1100px) {
      .result {
        display: grid;
        grid-template-columns: 130px 260px 104px;
        hc-deal-tag {
          justify-self: end;
        }
        hc-money-move,
        > small {
          grid-column: 2;
        }
        button {
          grid-column: 3;
        }
      }
    }
    .more {
      margin: 16px auto;
      display: block;
    }
    @media (max-width: 599px) {
      .tiles {
        grid-template-columns: 1fr 1fr;
      }
      .tile.main {
        grid-column: 1 / -1;
      }
      /* Lo que vale y cómo va, debajo del nombre: al lado lo dejaba sin sitio */
      .lots li {
        flex-wrap: wrap;
      }
      .result {
        order: 1;
        flex: 1 1 100%;
        hc-money-move {
          order: -1;
          flex-basis: 100%;
        }
      }
    }
  `,
})
export class Ledger {
  protected readonly phone = onPhone();
  protected readonly percentOf = percentOf;
  /** Tienda de la que son las cuentas; sin ella, las mías. */
  readonly slug = input<string>();
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly dialogs = inject(Dialogs);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly mine = inject(MyItems);
  private readonly preferences = inject(RecordPreferences);
  protected readonly language = inject(LanguageService);
  /** «Sin relacionar», solo si hay algo. */
  protected readonly shows = computed<Show[]>(() =>
    this.stats()?.unlinked || this.show() === 'unlinked'
      ? ['all', 'open', 'sold', 'unlinked']
      : ['all', 'open', 'sold'],
  );

  private readonly params = toSignal(this.route.queryParamMap, {
    initialValue: this.route.snapshot.queryParamMap,
  });
  /** Cuántas hay de cada hobby; siempre se mira uno (ADR-297). */
  private readonly counts = signal<HobbyTally[] | null>(null);
  protected readonly filter = hobbyFilter({
    remember: 'mine',
    counts: this.counts,
    all: true,
    general: 'if-any',
  });
  private readonly chosen = computed(() => this.filter.hobby() ?? undefined);
  /** Para apuntar algo: lo general no es un hobby. */
  protected readonly hobby = computed(() => {
    const hobby = this.filter.hobby();
    return hobby && hobby !== GENERAL ? hobby : '';
  });
  protected readonly year = computed(() => Number(this.params().get('year')) || null);
  private readonly currency = computed(() => this.params().get('currency') ?? undefined);
  /** El hobby del modo feria (ADR-300): el que se está mirando. */
  protected readonly fair = computed(() => (this.slug() ? '' : this.hobby()));

  protected readonly stats = signal<LedgerStatsView | null>(null);
  protected readonly lots = signal<LedgerLotView[]>([]);
  protected readonly total = signal(0);
  protected readonly show = signal<Show>('all');
  protected readonly q = signal('');
  /** La compra conjunta que se está mirando. */
  protected readonly purchase = signal<string | null>(null);
  protected readonly loading = signal(false);
  protected readonly failed = signal<string | null>(null);
  private store: LedgerStore | null = null;
  /** El mismo cuaderno, para el balance; {@code version} sube cuando cambia algo. */
  protected readonly book = signal<LedgerStore | null>(null);
  protected readonly version = signal(0);
  private asked = 0;
  private typing: ReturnType<typeof setTimeout> | null = null;

  /** Todavía no hay nada apuntado (no es que el filtro no encuentre). */
  protected readonly empty = computed(
    () => !this.counts()?.some((h) => h.count) && !this.lots().length,
  );
  constructor() {
    // Al volver de una ficha, lo que se estaba mirando (ADR-149)
    keepSignals('ledger', { show: this.show, q: this.q });
    effect(() => {
      this.slug();
      untracked(() => {
        this.counts.set(null);
        void this.count();
      });
    });
    effect(() => {
      this.slug();
      this.chosen();
      this.year();
      this.currency();
      if (this.filter.ready()) untracked(() => void this.load());
    });
    const sell = this.route.snapshot.queryParamMap.get('sell');
    if (sell) void this.sellMine(sell);
    // Desde «Añadir»: directo a la compra conjunta
    if (this.route.snapshot.queryParamMap.has('buy')) {
      this.go({ buy: null });
      void this.buyMany();
    }
  }

  protected fmt(cents: number, currency = this.stats()?.currency ?? 'EUR'): string {
    return money(cents, currency, this.language.current());
  }

  protected signed(cents: number, currency?: string): string {
    return (cents > 0 ? '+' : '') + this.fmt(cents, currency);
  }

  protected percent(part: number, whole: number): string {
    return new Intl.NumberFormat(this.language.current(), {
      style: 'percent',
      maximumFractionDigits: 0,
    }).format(whole ? part / whole : 0);
  }

  /** Lo que costó y lo que se ha sacado o vale ahora; null si no se sabe. */
  protected move(l: LedgerLotView): { was: number; now: number } | null {
    const now = l.soldOn ? (l.sellCents ?? 0) - l.costsCents : l.valueCents;
    return l.buyCents == null || now == null ? null : { was: l.buyCents, now };
  }

  protected go(queryParams: Record<string, string | number | null>): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams,
      queryParamsHandling: 'merge',
      replaceUrl: true,
    });
  }

  private async open(): Promise<LedgerStore> {
    const slug = this.slug();
    if (!slug)
      return (this.store =
        this.store?.shopId === null ? this.store : new LedgerStore(this.api, null));
    const shop = await this.api.invoke(getShop, { slug });
    return (this.store = new LedgerStore(this.api, shop.id));
  }

  private async count(): Promise<void> {
    try {
      this.counts.set(await (await this.open()).hobbies());
    } catch (e) {
      this.counts.set([]);
      this.failed.set(problemKey(e));
    }
  }

  /** Tras apuntar algo: se enseña el hobby de lo apuntado, o no se vería. */
  private async showing(hobby: string | null | undefined): Promise<void> {
    await this.count();
    const to = hobby ?? GENERAL;
    if (to !== this.filter.hobby()) this.filter.pick(to);
    else await this.load();
  }

  protected async changed(): Promise<void> {
    await Promise.all([this.count(), this.load()]);
  }

  protected async load(): Promise<void> {
    const n = ++this.asked;
    this.loading.set(true);
    this.failed.set(null);
    try {
      const store = await this.open();
      const [stats, page] = await Promise.all([
        store.stats({
          hobby: this.chosen(),
          year: this.year() ?? undefined,
          currency: this.currency(),
        }),
        store.lots(this.query(0)),
      ]);
      if (n !== this.asked) return;
      this.stats.set(stats);
      this.book.set(store);
      this.version.update((v) => v + 1);
      this.lots.set(page.content);
      this.total.set(page.totalElements);
    } catch (e) {
      if (n === this.asked) this.failed.set(problemKey(e));
    } finally {
      if (n === this.asked) this.loading.set(false);
    }
  }

  private query(page: number) {
    const show = this.show();
    return {
      sold: show === 'sold' ? true : show === 'open' ? false : undefined,
      unlinked: show === 'unlinked' || undefined,
      hobby: this.chosen(),
      year: this.year() ?? undefined,
      q: this.q().trim() || undefined,
      purchase: this.purchase() ?? undefined,
      page,
      size: SIZE,
    };
  }

  protected async reloadLots(page = 0): Promise<void> {
    if (!this.store) return;
    const n = ++this.asked;
    this.loading.set(true);
    try {
      const r = await this.store.lots(this.query(page));
      if (n !== this.asked) return;
      this.lots.update((all) => (page ? [...all, ...r.content] : r.content));
      this.total.set(r.totalElements);
    } catch (e) {
      this.say(problemKey(e));
    } finally {
      if (n === this.asked) this.loading.set(false);
    }
  }

  protected more(): void {
    void this.reloadLots(Math.floor(this.lots().length / SIZE));
  }

  protected search(value: string): void {
    this.q.set(value);
    if (this.typing) clearTimeout(this.typing);
    this.typing = setTimeout(() => void this.reloadLots(), 300);
  }

  protected add(sold: boolean, lot?: Partial<LedgerLotView>): Promise<void> {
    return this.dialogFor('add', lot, sold);
  }

  protected edit(l: LedgerLotView): Promise<void> {
    return this.dialogFor('edit', l);
  }

  protected sell(l: LedgerLotView): Promise<void> {
    return this.dialogFor('sell', l);
  }

  /** Lo que se apuntó sin estar en el catálogo, con su ficha (ADR-355). */
  protected async link(l: LedgerLotView): Promise<void> {
    const store = this.store ?? (await this.open());
    await this.preferences.load();
    const done = await openLinkDialog(this.dialog, {
      title: l.title,
      hobby: l.hobby,
      match: l.match,
      collection: !store.shopId && !l.soldOn,
      save: (body) => store.link(body),
    });
    if (!done) return;
    this.snack.open(this.i18n.translate('ledger.link.done', { count: done.linked }), undefined, {
      duration: 4000,
    });
    if (!store.shopId) void this.mine.reload();
    if (this.show() === 'unlinked') this.show.set('all');
    await this.showing(done.hobby);
  }

  private async dialogFor(
    mode: 'add' | 'edit' | 'sell',
    lot?: Partial<LedgerLotView>,
    sold = false,
  ): Promise<void> {
    const store = this.store ?? (await this.open());
    const id = lot?.id ?? null;
    await this.preferences.load();
    const saved = await openLedgerDialog(this.dialog, {
      mode,
      lot,
      sold,
      personal: !store.shopId,
      hobby: this.hobby(),
      save: (body) => store.save(mode === 'edit' ? id : null, body),
      sell: (body) => store.sell(id!, body),
    });
    if (!saved) return;
    this.say(
      mode === 'edit' ? 'common.saved' : saved.soldOn ? 'ledger.saleSaved' : 'ledger.buySaved',
    );
    if (!store.shopId) void this.mine.reload();
    await this.showing(saved.hobby);
  }

  /** Una compra conjunta (ADR-204). */
  protected async buyMany(): Promise<void> {
    const store = this.store ?? (await this.open());
    await this.preferences.load();
    const saved = await openPurchaseDialog(this.dialog, {
      personal: !store.shopId,
      hobby: this.hobby(),
      save: (body) => store.purchase(body),
    });
    if (!saved) return;
    this.say('ledger.purchase.saved');
    if (!store.shopId) void this.mine.reload();
    await this.changed();
  }

  /** Varias cosas vendidas de una vez: un intercambio en el que solo se recibe dinero (ADR-276). */
  protected async sellMany(): Promise<void> {
    const store = this.store ?? (await this.open());
    await this.preferences.load();
    const saved = await openTradeDialog(this.dialog, {
      personal: !store.shopId,
      hobby: this.hobby(),
      sale: true,
      save: (body) => store.saveTrade(null, body),
    });
    if (!saved) return;
    this.say('ledger.saleSaved');
    if (!store.shopId) void this.mine.reload();
    await this.changed();
  }

  /** «Vender» desde un enlace: la misma ventana que en las tarjetas (ADR-295). */
  private async sellMine(itemId: string): Promise<void> {
    this.go({ sell: null });
    if (await openSellDialog(this.dialog, [itemId])) {
      this.say('ledger.saleSaved');
      await this.changed();
    }
  }

  protected async reopen(l: LedgerLotView): Promise<void> {
    try {
      await this.store!.reopen(l.id);
      await this.load();
    } catch (e) {
      this.say(problemKey(e));
    }
  }

  protected async remove(l: LedgerLotView): Promise<void> {
    const sure = await this.dialogs.confirm(
      this.i18n.translate('ledger.deleteConfirm', { title: l.title }),
      { confirmKey: 'common.delete', danger: true },
    );
    if (!sure) return;
    try {
      await this.store!.delete(l.id);
      this.lots.update((all) => all.filter((x) => x.id !== l.id));
      await this.changed();
    } catch (e) {
      this.say(problemKey(e));
    }
  }

  protected async bring(): Promise<void> {
    try {
      const hobby = this.hobby() || undefined;
      const found = await this.api.invoke(previewMyLedgerImport, { hobby });
      if (!found.paid && !found.estimated) return this.say('ledger.broughtNone');
      const { BringDialog } = await import('./bring-dialog');
      const choice = await firstValueFrom(
        this.dialog
          .open<unknown, unknown, { estimated: boolean }>(BringDialog, {
            data: found,
            width: '440px',
          })
          .afterClosed(),
      );
      if (!choice) return;
      const { added } = await this.api.invoke(fillMyLedgerFromCollection, { hobby, ...choice });
      this.snack.open(
        this.i18n.translate(added ? 'ledger.brought' : 'ledger.broughtNone', { count: added }),
        undefined,
        { duration: 5000 },
      );
      if (added) await this.changed();
    } catch (e) {
      this.say(problemKey(e));
    }
  }

  private say(key: string): void {
    this.snack.open(this.i18n.translate(key), undefined, { duration: 4000 });
  }
}
