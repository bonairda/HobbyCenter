import { SmallImage } from '../../shared/small-image';
import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule } from '@angular/material/menu';
import { MatSnackBar } from '@angular/material/snack-bar';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getMyItem } from '../../api/fn/collection-controller/get-my-item';
import { getShop } from '../../api/fn/shops-controller/get-shop';
import { LedgerTradeLineView } from '../../api/models/ledger-trade-line-view';
import { LedgerTradePointView } from '../../api/models/ledger-trade-point-view';
import { LedgerTradeStatsView } from '../../api/models/ledger-trade-stats-view';
import { LedgerTradeView } from '../../api/models/ledger-trade-view';
import { MyItems } from '../../core/collection/my-items.service';
import { RecordPreferences } from '../../core/collection/record-preferences.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { keepSignals } from '../../core/navigation/back.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { cardLanguageName } from '../../shared/card-language';
import { CoverPlaceholder } from '../../shared/cover-placeholder';
import { Dialogs } from '../../shared/dialogs';
import { GENERAL, HobbyChips, hobbyFilter, HobbyTally } from '../../shared/hobby-filter';
import { money } from '../../shared/money';
import { PairChart, PairPoint } from '../../shared/pair-chart';
import { today } from './day';
import { DealTag, percentOf, tradePercent } from './deal';
import { draft, DraftLine } from './ledger-lines';
import { LedgerNav } from './ledger-nav';
import { LedgerStore } from './ledger-store';
import { TradeScale } from './trade-scale';
import { openLinkDialog } from './link-dialog';
import { openTradeDialog, tradeKind } from './trade-dialog';
import { Loading } from '../../shared/loading';

const SIZE = 20;

/**
 * Intercambios (/ledger/trades y /shop/:slug/ledger/trades, ADR-203): lo dado y lo recibido con el precio
 * de aquel día, que no cambia, y al lado cuánto vale ahora cada parte y cómo ha ido.
 */
@Component({
  selector: 'hc-trades-book',
  imports: [
    DealTag,
    SmallImage,
    CoverPlaceholder,
    DatePipe,
    HobbyChips,
    LedgerNav,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatMenuModule,
    Loading,
    RouterLink,
    PairChart,
    TradeScale,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <div class="head">
        <h1 class="page-title">{{ t('ledger.trades.title') }}</h1>
        <div class="actions">
          <button mat-flat-button (click)="open()">
            <mat-icon>swap_horiz</mat-icon>{{ t('ledger.trades.new') }}
          </button>
          @if (!slug() && fair(); as h) {
            <a mat-stroked-button [routerLink]="['/h', h, 'fair']">
              <mat-icon>handshake</mat-icon>{{ t('fair.title') }}
            </a>
          }
        </div>
      </div>
      <hc-ledger-nav [slug]="slug()" />

      <hc-hobby-chips [filter]="filter" />

      @if (failed(); as key) {
        <p class="notice error">
          <mat-icon>error</mat-icon> {{ t(key) }}
          <button mat-button (click)="load()">{{ t('common.retry') }}</button>
        </p>
      } @else if (!stats()) {
        <hc-loading />
      }

      @if (stats(); as s) {
        @if (s.trades) {
          <section class="tiles">
            <div class="tile">
              <span>{{ t('ledger.trades.count') }}</span>
              <strong>{{ s.trades }}</strong>
              @if (s.trades > s.priced) {
                <small>{{ t('ledger.trades.unpriced', { count: s.trades - s.priced }) }}</small>
              }
            </div>
            <div class="tile">
              <span>{{ t('ledger.trades.then') }}</span>
              <strong [class.up]="s.differenceCents > 0" [class.down]="s.differenceCents < 0">{{
                signed(s.differenceCents, s.currency)
              }}</strong>
              <small>{{ t('ledger.trades.thenHint') }}</small>
              <hc-deal-tag kind="traded" [percent]="percentOf(s.paidCents, s.gotCents)" />
              <hc-deal-tag [percent]="percentOf(s.soldCents, s.soldValueCents)" />
            </div>
            <div class="tile">
              <span>{{ t('ledger.trades.today') }}</span>
              <strong
                [class.up]="s.differenceNowCents > 0"
                [class.down]="s.differenceNowCents < 0"
                >{{ signed(s.differenceNowCents, s.currency) }}</strong
              >
              <small>{{ t('ledger.trades.todayHint') }}</small>
            </div>
          </section>
          <mat-form-field class="search" subscriptSizing="dynamic">
            <mat-label>{{ t('ledger.trades.search') }}</mat-label>
            <mat-icon matPrefix>search</mat-icon>
            <input matInput type="search" #box [value]="q()" (input)="search(box.value)" />
          </mat-form-field>
        } @else {
          <section class="start">
            <mat-icon aria-hidden="true">swap_horiz</mat-icon>
            <h2>{{ t('ledger.trades.emptyTitle') }}</h2>
            <p>{{ t('ledger.trades.empty') }}</p>
          </section>
        }

        @for (x of trades(); track x.id) {
          <article class="trade" animate.leave="hc-leave-row">
            <header>
              <h2>
                @if (kind(x); as k) {
                  <span class="kind">{{ t('ledger.trades.' + k) }}</span> ·
                }
                {{ x.tradedOn | date: 'mediumDate' : undefined : language.current() }}
                @if (x.place) {
                  <span>· {{ x.place }}</span>
                }
                @if (x.person) {
                  <span>· {{ t('ledger.trades.with', { person: x.person }) }}</span>
                }
              </h2>
              <button
                mat-icon-button
                [matMenuTriggerFor]="menu"
                [attr.aria-label]="t('ledger.trades.more')"
              >
                <mat-icon>more_vert</mat-icon>
              </button>
              <mat-menu #menu="matMenu">
                <button mat-menu-item (click)="open(x)">
                  <mat-icon>edit</mat-icon>{{ t('common.edit') }}
                </button>
                <button mat-menu-item (click)="remove(x)">
                  <mat-icon>delete</mat-icon>{{ t('common.delete') }}
                </button>
              </mat-menu>
            </header>
            <div class="sides">
              @for (side of sides(x); track side.key) {
                <section>
                  <h3>{{ t('ledger.trades.' + side.key) }}</h3>
                  <ul>
                    @for (l of side.lines; track l.id) {
                      <li>
                        <span class="cover">
                          @if (l.coverUrl) {
                            <img [src]="l.coverUrl | smallImage" alt="" loading="lazy" />
                          } @else {
                            <hc-cover-placeholder icon="swap_horiz" />
                          }
                        </span>
                        <div class="what">
                          @if (l.itemId && l.hobby) {
                            <a [routerLink]="['/h', l.hobby, 'items', l.itemId]">{{ l.title }}</a>
                          } @else {
                            <span>{{ l.title }}</span>
                          }
                          <small>{{ about(l) }}</small>
                          @if (!l.itemId) {
                            <button mat-button class="link" (click)="link(l)">
                              <mat-icon>add_link</mat-icon>{{ t('ledger.link.action') }}
                            </button>
                          }
                        </div>
                        <div class="price">
                          @if (known(l.unitCents)) {
                            <span>{{ fmt(l.unitCents! * l.quantity, x.currency) }}</span>
                            @if (known(l.unitNowCents) && l.unitNowCents !== l.unitCents) {
                              <small>{{
                                t('ledger.trades.nowWorth', {
                                  amount: fmt(l.unitNowCents! * l.quantity, x.currency),
                                })
                              }}</small>
                            }
                          } @else {
                            <small>{{ t('ledger.lines.noPrice') }}</small>
                          }
                        </div>
                      </li>
                    }
                    @if (side.cash) {
                      <li>
                        <span class="cover"><mat-icon aria-hidden="true">payments</mat-icon></span>
                        <div class="what">{{ t('ledger.trades.cash') }}</div>
                        <div class="price">{{ fmt(side.cash, x.currency) }}</div>
                      </li>
                    }
                  </ul>
                  <p class="total">
                    <span>{{ fmt(side.then, x.currency) }}</span>
                    @if (side.now !== side.then) {
                      <small>{{
                        t('ledger.trades.nowWorth', { amount: fmt(side.now, x.currency) })
                      }}</small>
                    }
                  </p>
                </section>
              }
            </div>
            @if (x.note) {
              <p class="note">{{ x.note }}</p>
            }
            @if (known(x.differenceCents)) {
              <hc-trade-scale [trade]="x" />
            }
            <footer>
              <hc-deal-tag
                [kind]="x.receivedCashCents > x.givenCashCents ? 'sold' : 'traded'"
                [percent]="percent(x)"
              />
              @if (!known(x.differenceCents)) {
                <span>{{ t('ledger.trades.missing') }}</span>
              }
              @if (x.inAccounts) {
                <small>{{ t('ledger.trades.counted') }}</small>
              }
              @if (followed(x)) {
                <button
                  mat-button
                  class="evolution"
                  [attr.aria-expanded]="shown() === x.id"
                  (click)="toggle(x)"
                >
                  <mat-icon>show_chart</mat-icon>{{ t('ledger.trades.evolution') }}
                </button>
              }
            </footer>
            @if (shown() === x.id) {
              @if (history(); as h) {
                @if (h.length > 1) {
                  <hc-pair-chart
                    compare
                    [points]="points(h)"
                    [currency]="x.currency"
                    [outLabel]="t('ledger.trades.give')"
                    [inLabel]="t('ledger.trades.get')"
                    [label]="t('ledger.trades.chart')"
                  />
                } @else {
                  <p class="muted">{{ t('ledger.trades.tooSoon') }}</p>
                }
              } @else {
                <hc-loading />
              }
            }
          </article>
        } @empty {
          @if (s.trades && !loading()) {
            <p class="muted">{{ t('ledger.nothing') }}</p>
          }
        }
        @if (trades().length < total()) {
          <button mat-stroked-button class="more" [disabled]="loading()" (click)="more()">
            {{ t('catalog.more') }}
          </button>
        }
      }
    </ng-container>
  `,
  styles: `
    .head,
    .actions,
    header,
    footer {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;
    }
    .head,
    header {
      justify-content: space-between;
    }
    header {
      flex-wrap: nowrap;
    }
    .lead,
    .muted,
    small {
      color: var(--mat-sys-on-surface-variant);
    }
    .up {
      color: light-dark(#0b6b2b, #7ddc95);
    }
    .down {
      color: light-dark(#b3261e, #ffb4ab);
    }
    .tiles {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
      gap: 12px;
      margin: 16px 0;
    }
    .tile {
      display: flex;
      flex-direction: column;
      gap: 2px;
      min-width: 0;
      padding: 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container);
      strong {
        font: var(--mat-sys-headline-small);
      }
      hc-deal-tag {
        align-self: flex-start;
      }
    }
    .search {
      width: 100%;
      max-width: 420px;
      margin-bottom: 16px;
    }
    .start {
      padding: 32px 16px;
      margin-top: 16px;
      text-align: center;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      mat-icon {
        font-size: 48px;
        width: 48px;
        height: 48px;
        color: var(--mat-sys-primary);
      }
      p {
        max-width: 56ch;
        margin: 0 auto;
      }
    }
    .trade {
      margin-bottom: 16px;
      padding: 12px 16px 16px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      h2 {
        margin: 0;
        font: var(--mat-sys-title-medium);
        overflow-wrap: anywhere;
      }
      h3 {
        margin: 0;
        font: var(--mat-sys-label-large);
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .sides {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(min(100%, 280px), 1fr));
      gap: 12px 32px;
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    li {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 6px 0;
    }
    .link {
      align-self: flex-start;
      margin-left: -12px;
    }
    .cover {
      position: relative;
      flex: none;
      display: grid;
      place-items: center;
      width: 36px;
      height: 48px;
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
      a {
        color: inherit;
        text-decoration: none;
        &:hover {
          text-decoration: underline;
        }
      }
    }
    .price,
    .total {
      display: flex;
      flex-direction: column;
      align-items: flex-end;
      font-variant-numeric: tabular-nums;
    }
    .total {
      margin: 4px 0 0;
      padding-top: 6px;
      border-top: 1px solid var(--mat-sys-outline-variant);
      font: var(--mat-sys-title-medium);
    }
    .note {
      margin: 8px 0 0;
      font-style: italic;
      overflow-wrap: anywhere;
    }
    hc-trade-scale {
      margin-top: 12px;
    }
    footer {
      gap: 4px 20px;
      margin-top: 12px;
    }
    .evolution {
      margin-left: auto;
    }
    .more {
      display: block;
      margin: 16px auto;
    }
  `,
})
export class TradesBook {
  /** Tienda de la que son; sin ella, los míos. */
  readonly slug = input<string>();
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly dialogs = inject(Dialogs);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly navigation = inject(NavigationService);
  private readonly mine = inject(MyItems);
  private readonly preferences = inject(RecordPreferences);
  protected readonly language = inject(LanguageService);

  /** Cuántos hay de cada hobby; siempre se mira uno (ADR-297). */
  private readonly counts = signal<HobbyTally[] | null>(null);
  protected readonly filter = hobbyFilter({
    remember: 'mine',
    counts: this.counts,
    all: true,
    general: 'if-any',
  });
  private readonly chosen = computed(() => this.filter.hobby() ?? undefined);
  protected readonly hobby = computed(() => {
    const hobby = this.filter.hobby();
    return hobby && hobby !== GENERAL ? hobby : '';
  });
  private readonly hobbies = this.navigation.hobbies;
  /** El hobby del modo feria (ADR-300): el que se está mirando o, sin él, el de cartas. */
  protected readonly fair = computed(
    () => this.hobby() || this.hobbies().find((h) => h.sections?.length)?.slug,
  );
  protected readonly stats = signal<LedgerTradeStatsView | null>(null);
  protected readonly trades = signal<LedgerTradeView[]>([]);
  protected readonly total = signal(0);
  protected readonly q = signal('');
  protected readonly loading = signal(false);
  protected readonly failed = signal<string | null>(null);
  /** Aquel cuya evolución se está viendo. */
  protected readonly shown = signal<string | null>(null);
  protected readonly history = signal<LedgerTradePointView[] | null>(null);
  private store: LedgerStore | null = null;
  private asked = 0;
  private typing: ReturnType<typeof setTimeout> | null = null;

  constructor() {
    keepSignals('ledger-trades', { q: this.q });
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
      if (this.filter.ready()) untracked(() => void this.load());
    });
    // Desde «Añadir» o desde una tarjeta: directo a apuntarlo
    const params = this.route.snapshot.queryParamMap;
    const give = params.get('give');
    if (give || params.has('new')) {
      void this.router.navigate([], {
        relativeTo: this.route,
        queryParams: { give: null, new: null },
        queryParamsHandling: 'merge',
        replaceUrl: true,
      });
      void this.start(give);
    }
  }

  protected readonly percentOf = percentOf;

  /** A qué porcentaje salió (ADR-295). */
  protected percent(x: LedgerTradeView): number | null {
    return x.unpriced
      ? null
      : tradePercent({
          given: x.givenCents - x.givenCashCents,
          received: x.receivedCents - x.receivedCashCents,
          cashGiven: x.givenCashCents,
          cashReceived: x.receivedCashCents,
        });
  }

  protected known(cents: number | null | undefined): boolean {
    return cents !== null && cents !== undefined;
  }

  protected fmt(cents: number, currency: string): string {
    return money(cents, currency, this.language.current());
  }

  protected signed(cents: number, currency: string): string {
    return (cents > 0 ? '+' : '') + this.fmt(cents, currency);
  }

  protected about(l: LedgerTradeLineView): string {
    const lang = this.language.current();
    return [
      l.detail,
      l.language ? cardLanguageName(l.language, lang) : null,
      l.quantity > 1 ? `×${l.quantity}` : null,
    ]
      .filter(Boolean)
      .join(' · ');
  }

  /** Con un lado solo de dinero, una venta o una compra (ADR-276). */
  protected kind(x: LedgerTradeView): 'sale' | 'purchase' | null {
    const kind = tradeKind(x.given, x.received, x.givenCashCents, x.receivedCashCents);
    return kind === 'trade' ? null : kind;
  }

  protected sides(x: LedgerTradeView) {
    return [
      {
        key: 'give',
        lines: x.given,
        cash: x.givenCashCents,
        then: x.givenCents,
        now: x.givenNowCents,
      },
      {
        key: 'get',
        lines: x.received,
        cash: x.receivedCashCents,
        then: x.receivedCents,
        now: x.receivedNowCents,
      },
    ];
  }

  /** Alguna de sus cosas tiene precio que seguir. */
  /** Lo dado y lo recibido, para la gráfica. */
  protected points(history: LedgerTradePointView[]): PairPoint[] {
    const day = new Intl.DateTimeFormat(this.language.current(), { dateStyle: 'medium' });
    return history.map((p) => ({
      key: p.day,
      day: p.day,
      label: day.format(new Date(p.day + 'T00:00')),
      out: p.givenCents,
      in: p.receivedCents,
    }));
  }

  protected followed(x: LedgerTradeView): boolean {
    return [...x.given, ...x.received].some((l) => l.followed);
  }

  private async book(): Promise<LedgerStore> {
    const slug = this.slug();
    if (!slug) return (this.store ??= new LedgerStore(this.api, null));
    const shop = await this.api.invoke(getShop, { slug });
    return (this.store = new LedgerStore(this.api, shop.id));
  }

  private async count(): Promise<void> {
    try {
      this.counts.set(await (await this.book()).hobbies(true));
    } catch (e) {
      this.counts.set([]);
      this.failed.set(problemKey(e));
    }
  }

  protected async load(): Promise<void> {
    const n = ++this.asked;
    this.loading.set(true);
    this.failed.set(null);
    try {
      const store = await this.book();
      const [stats, page] = await Promise.all([
        store.tradeStats(this.chosen()),
        store.trades(this.query(0)),
      ]);
      if (n !== this.asked) return;
      this.stats.set(stats);
      this.trades.set(page.content);
      this.total.set(page.totalElements);
      this.shown.set(null);
    } catch (e) {
      if (n === this.asked) this.failed.set(problemKey(e));
    } finally {
      if (n === this.asked) this.loading.set(false);
    }
  }

  private query(page: number) {
    return {
      hobby: this.chosen(),
      q: this.q().trim() || undefined,
      page,
      size: SIZE,
    };
  }

  private async read(page: number): Promise<void> {
    if (!this.store) return;
    const n = ++this.asked;
    this.loading.set(true);
    try {
      const r = await this.store.trades(this.query(page));
      if (n !== this.asked) return;
      this.trades.update((all) => (page ? [...all, ...r.content] : r.content));
      this.total.set(r.totalElements);
    } catch (e) {
      this.say(problemKey(e));
    } finally {
      if (n === this.asked) this.loading.set(false);
    }
  }

  protected more(): void {
    void this.read(Math.floor(this.trades().length / SIZE));
  }

  protected search(value: string): void {
    this.q.set(value);
    if (this.typing) clearTimeout(this.typing);
    this.typing = setTimeout(() => void this.read(0), 300);
  }

  protected async toggle(x: LedgerTradeView): Promise<void> {
    if (this.shown() === x.id) {
      this.shown.set(null);
      return;
    }
    this.shown.set(x.id);
    this.history.set(null);
    try {
      const points = await this.store!.tradeHistory(x.id);
      if (this.shown() === x.id) this.history.set(points);
    } catch (e) {
      this.shown.set(null);
      this.say(problemKey(e));
    }
  }

  /** Con una de mis cartas ya puesta en lo que doy. */
  private async start(itemId: string | null): Promise<void> {
    if (!itemId) return this.open();
    try {
      const was = await this.api.invoke(getMyItem, { itemId });
      const languages = Object.keys(was.languages ?? {});
      await this.open(
        undefined,
        draft({
          itemId,
          hobby: was.item?.hobby,
          title: was.item?.title ?? '',
          coverUrl: was.item?.coverUrl,
          card: was.item?.contentType === 'CARD',
          language: languages.length === 1 ? languages[0] : null,
        }),
      );
    } catch (e) {
      this.say(problemKey(e));
    }
  }

  /** Lo que se apuntó sin estar en el catálogo, con su ficha (ADR-355). */
  protected async link(l: LedgerTradeLineView): Promise<void> {
    const store = this.store ?? (await this.book());
    await this.preferences.load();
    const done = await openLinkDialog(this.dialog, {
      title: l.title,
      hobby: l.hobby,
      collection: false,
      save: (body) => store.link(body),
    });
    if (!done) return;
    this.snack.open(this.i18n.translate('ledger.link.done', { count: done.linked }), undefined, {
      duration: 4000,
    });
    await Promise.all([this.count(), this.load()]);
  }

  protected async open(trade?: LedgerTradeView, give?: DraftLine): Promise<void> {
    const store = this.store ?? (await this.book());
    await this.preferences.load();
    const last = this.trades()[0];
    const saved = await openTradeDialog(this.dialog, {
      personal: !store.shopId,
      trade,
      give,
      place: last?.tradedOn === today() ? last.place : undefined,
      hobby: this.hobby(),
      save: (body) => store.saveTrade(trade?.id ?? null, body),
    });
    if (!saved) return;
    this.say(trade ? 'common.saved' : 'ledger.trades.saved');
    if (!store.shopId) void this.mine.reload();
    await this.count();
    // Se enseña un hobby de lo apuntado, o no se vería
    const of = [...saved.given, ...saved.received].map((l) => l.hobby ?? GENERAL);
    const to = of.find((h) => h !== GENERAL) ?? GENERAL;
    if (of.includes(this.filter.hobby()!)) await this.load();
    else this.filter.pick(to);
  }

  protected async remove(x: LedgerTradeView): Promise<void> {
    const sure = await this.dialogs.confirm(this.i18n.translate('ledger.trades.deleteConfirm'), {
      confirmKey: 'common.delete',
      danger: true,
    });
    if (!sure) return;
    try {
      await this.store!.deleteTrade(x.id);
      this.trades.update((all) => all.filter((y) => y.id !== x.id));
      await Promise.all([this.count(), this.load()]);
    } catch (e) {
      this.say(problemKey(e));
    }
  }

  private say(key: string): void {
    this.snack.open(this.i18n.translate(key), undefined, { duration: 4000 });
  }
}
