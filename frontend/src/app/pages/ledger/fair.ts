import {
  Component,
  computed,
  effect,
  inject,
  input,
  linkedSignal,
  signal,
  untracked,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { AuthService } from '../../core/auth/auth.service';
import { MyItems } from '../../core/collection/my-items.service';
import { RecordPreferences } from '../../core/collection/record-preferences.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { Dialogs } from '../../shared/dialogs';
import { money } from '../../shared/money';
import { CardCamera, TakeCard } from '../../shared/scan/card-camera';
import { CardScans, ScanEntry, TradeSide } from '../../shared/scan/card-scans.service';
import { openCardSearch } from '../scan/card-result';
import { openFairMine } from './fair-mine';
import { emptyDraft, keepDraft, lineOf, restoreDraft } from './fair-draft';
import { cents, today } from './day';
import { DealBalance, DealPrice, DealTag, dealKind, tradePercent } from './deal';
import { DraftLine, LedgerLines, LineNote } from './ledger-lines';
import { LedgerStore } from './ledger-store';
import {
  allPriced,
  countsByDefault,
  sideTotal,
  tableOf,
  tradeKind,
  tradeLines,
  unit,
} from './trade-dialog';
import { pageTop } from '../../shared/page-top';

/**
 * Modo feria (/h/:hobby/fair, ADR-227): una mesa para cambiar, vender o comprar cara a cara (ADR-300).
 * Se pone lo que doy, lo que recibo o las dos cosas; con un lado vacío, lo que falta es dinero. Se ve al
 * momento quién sale ganando y si lo que me ofrecen ya lo tengo o lo busco, y se apunta como cualquier
 * intercambio, venta o compra (ADR-203). Hasta registrarlo no toca la colección.
 */
@Component({
  selector: 'hc-fair',
  imports: [
    DealBalance,
    DealPrice,
    DealTag,
    CardCamera,
    FormsModule,
    LedgerLines,
    MatButtonModule,
    MatButtonToggleModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressSpinnerModule,
    MatSlideToggleModule,
    RouterLink,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('fair.title') }} · {{ name() }}</h1>
      @if (day(); as d) {
        <a class="day" routerLink="/ledger/trades">
          <mat-icon aria-hidden="true">today</mat-icon>
          {{ t('fair.today', { count: d.count }) }}
          @if (d.cents) {
            <strong [class.up]="d.cents > 0" [class.down]="d.cents < 0">{{
              t('fair.inHand', { amount: signed(d.cents) })
            }}</strong>
          }
        </a>
      } @else if (!given().length && !received().length) {
        <p class="lead">{{ t('fair.lead') }}</p>
      }

      <div class="hc-scan-stage" [class.full]="camera.full()">
        <mat-button-toggle-group
          class="side"
          hideSingleSelectionIndicator
          [value]="side()"
          (change)="side.set($event.value)"
          [attr.aria-label]="t('fair.side')"
        >
          <mat-button-toggle value="GIVEN"
            >{{ t('ledger.trades.give') }} <b>{{ fmt(sums().given) }}</b></mat-button-toggle
          >
          <mat-button-toggle value="RECEIVED"
            >{{ t('ledger.trades.get') }} <b>{{ fmt(sums().received) }}</b></mat-button-toggle
          >
        </mat-button-toggle-group>

        <hc-card-camera
          #camera
          [hobby]="hobby()"
          [section]="place()?.code"
          [auto]="auto()"
          [autoOpen]="false"
          [take]="take"
        >
          @if (entries()[0]; as last) {
            <button
              type="button"
              class="last"
              [class.ok]="last.state === 'found'"
              [disabled]="last.state === 'waiting' || last.state === 'reading'"
              (click)="which(last)"
            >
              @if (last.state === 'waiting' || last.state === 'reading') {
                <mat-spinner diameter="20" />
              } @else {
                <mat-icon>{{ last.state === 'found' ? 'check_circle' : 'help' }}</mat-icon>
              }
              <span class="name">{{ last.card?.title ?? t('fair.state.' + last.state) }}</span>
              @if (lastLine(); as l) {
                <strong>{{ priceOf(l) ?? t('ledger.lines.noPrice') }}</strong>
                @if (tagOf(last.side!)(l); as n) {
                  <small [class.good]="n.good"
                    ><mat-icon inline>{{ n.icon }}</mat-icon
                    >{{ t(n.key, n.params) }}</small
                  >
                }
              } @else if (last.state === 'repeated') {
                <small>{{ t('fair.state.repeated') }}</small>
              }
            </button>
          }
        </hc-card-camera>

        @if (camera.on() || (!kind() && (given().length || received().length))) {
          <p class="verdict" role="status">
            @if (verdict(); as v) {
              <strong [class.up]="v.cents > 0" [class.down]="v.cents < 0">{{
                t(v.key, { amount: v.amount })
              }}</strong>
              <hc-deal-tag [kind]="dealKind(table())" [percent]="percent()" />
            } @else {
              {{ t(hint()) }}
            }
          </p>
        }

        <div [class]="camera.on() ? 'save-bar' : 'buttons'">
          @if (camera.on()) {
            <button mat-button (click)="camera.stop()">
              <mat-icon>receipt_long</mat-icon>{{ t('fair.see') }}
            </button>
            <button
              mat-flat-button
              class="shoot"
              (click)="camera.shoot()"
              [disabled]="scans.full()"
            >
              <mat-icon>photo_camera</mat-icon>{{ t('scan.cards.shoot') }}
            </button>
            <button mat-icon-button (click)="byHand()" [attr.aria-label]="t('scan.popup.byHand')">
              <mat-icon>search</mat-icon>
            </button>
          } @else {
            @if (cards()) {
              <button mat-stroked-button (click)="camera.start()">
                <mat-icon>photo_camera</mat-icon>{{ t('fair.scan') }}
              </button>
            }
            @if (side() === 'GIVEN') {
              <button mat-stroked-button (click)="fromMine()">
                <mat-icon>inventory_2</mat-icon>{{ t('fair.mine.open') }}
              </button>
            }
            @if (given().length || received().length || pending().length) {
              <button
                mat-icon-button
                class="clear"
                (click)="clear()"
                [attr.aria-label]="t('fair.clear')"
              >
                <mat-icon>delete_sweep</mat-icon>
              </button>
            }
          }
        </div>
        @if (camera.on()) {
          <div class="modes">
            <mat-slide-toggle [checked]="auto()" (change)="auto.set($event.checked)">{{
              t('scan.cards.auto')
            }}</mat-slide-toggle>
          </div>
        }
      </div>

      @if (pending().length) {
        <section class="box pending" aria-live="polite">
          <h2>{{ t('fair.pending', { count: pending().length }) }}</h2>
          <ul>
            @for (e of pending(); track e.id) {
              <li animate.leave="hc-leave-row">
                <span
                  >{{ t(e.side === 'GIVEN' ? 'ledger.trades.give' : 'ledger.trades.get') }} ·
                  {{ e.card?.title ?? t('fair.state.' + e.state) }}</span
                >
                @if (e.state === 'waiting' || e.state === 'reading') {
                  <mat-spinner diameter="20" />
                } @else {
                  <button mat-stroked-button (click)="which(e)">
                    {{ t('fair.solve.' + e.state) }}
                  </button>
                }
                <button
                  mat-icon-button
                  (click)="scans.remove(e.id)"
                  [attr.aria-label]="t('scan.cards.dismiss')"
                >
                  <mat-icon>close</mat-icon>
                </button>
              </li>
            }
          </ul>
        </section>
      }

      <form (ngSubmit)="save()">
        <!-- En el móvil, un lado cada vez: el que se ha elegido arriba (ADR-300) -->
        <div class="table" [class.receiving]="side() === 'RECEIVED'">
          <section class="box giving">
            <h2>
              {{ t('ledger.trades.give') }} <span>{{ fmt(sums().given) }}</span>
            </h2>
            <hc-ledger-lines
              [label]="t('ledger.trades.addGiven')"
              [(lines)]="given"
              [currency]="currency()"
              [hobby]="hobby()"
              [section]="place()?.code ?? ''"
              [tag]="tagGiven"
            />
          </section>
          <section class="box getting">
            <h2>
              {{ t('ledger.trades.get') }} <span>{{ fmt(sums().received) }}</span>
            </h2>
            <hc-ledger-lines
              [label]="t('ledger.trades.addReceived')"
              [(lines)]="received"
              [currency]="currency()"
              [hobby]="hobby()"
              [section]="place()?.code ?? ''"
              [tag]="tagReceived"
            />
          </section>
        </div>

        @if (given().length && received().length) {
          <section class="box money">
            @if (priced()) {
              <hc-deal-balance
                [given]="table().given"
                [received]="table().received"
                [percent]="percent()"
                (cashChange)="balance($event)"
              />
            }
            <div class="two">
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('ledger.trades.cashGiven') }}</mat-label>
                <input
                  matInput
                  type="number"
                  name="cashGiven"
                  min="0"
                  step="0.01"
                  inputmode="decimal"
                  [ngModel]="cashGiven()"
                  (ngModelChange)="cashGiven.set($event)"
                />
              </mat-form-field>
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('ledger.trades.cashReceived') }}</mat-label>
                <input
                  matInput
                  type="number"
                  name="cashReceived"
                  min="0"
                  step="0.01"
                  inputmode="decimal"
                  [ngModel]="cashReceived()"
                  (ngModelChange)="cashReceived.set($event)"
                />
              </mat-form-field>
            </div>
          </section>
        } @else if (given().length) {
          <section class="box money">
            <hc-deal-price
              [label]="t('fair.charge')"
              [value]="priced() ? table().given : null"
              [currency]="currency()"
              [(price)]="cashReceived"
            />
          </section>
        } @else if (received().length) {
          <section class="box money">
            <hc-deal-price
              kind="buy"
              [label]="t('fair.pay')"
              [value]="priced() ? table().received : null"
              [currency]="currency()"
              [(price)]="cashGiven"
            />
          </section>
        }

        @if (given().length || received().length) {
          <button
            mat-button
            type="button"
            [attr.aria-expanded]="more()"
            (click)="more.set(!more())"
          >
            <mat-icon>{{ more() ? 'expand_less' : 'expand_more' }}</mat-icon>{{ t('deal.more')
            }}{{ !more() && where() ? ' · ' + where() : '' }}
          </button>
          @if (more()) {
            <div class="grid">
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('ledger.trades.place') }}</mat-label>
                <input
                  matInput
                  name="place"
                  maxlength="120"
                  [ngModel]="where()"
                  (ngModelChange)="where.set($event)"
                />
              </mat-form-field>
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('ledger.trades.person') }}</mat-label>
                <input
                  matInput
                  name="person"
                  maxlength="120"
                  [ngModel]="person()"
                  (ngModelChange)="person.set($event)"
                />
              </mat-form-field>
            </div>
            <mat-checkbox
              name="collection"
              [ngModel]="collection()"
              (ngModelChange)="collection.set($event)"
              >{{ t('ledger.trades.updateCollection') }}</mat-checkbox
            >
            <mat-checkbox
              name="accounts"
              [disabled]="!countable()"
              [ngModel]="counted()"
              (ngModelChange)="accounts.set($event)"
              >{{ t('ledger.trades.inAccounts') }}</mat-checkbox
            >
          }
          @if (error(); as e) {
            <p class="down" role="alert">{{ t(e) }}</p>
          }
          <div class="save-bar">
            @if (verdict(); as v) {
              <strong class="verdict" [class.up]="v.cents > 0" [class.down]="v.cents < 0">{{
                t(v.key, { amount: v.amount })
              }}</strong>
              <hc-deal-tag [kind]="dealKind(table())" [percent]="percent()" />
            }
            <button mat-flat-button type="submit" [disabled]="!kind() || busy() || !!reading()">
              <mat-icon>handshake</mat-icon>{{ t(saveKey()) }}
            </button>
          </div>
        }
      </form>
    </ng-container>
  `,
  styles: `
    :host {
      --hc-scan-rest: 270px;
    }
    .lead {
      color: var(--mat-sys-on-surface-variant);
    }
    .day {
      display: flex;
      align-items: center;
      gap: 8px;
      width: fit-content;
      margin: 4px 0 12px;
      color: inherit;
    }
    .up {
      color: light-dark(#0b6b2b, #7ddc95);
    }
    .down {
      color: light-dark(#b3261e, #ffb4ab);
    }
    .side {
      display: flex;
      flex: none;
      box-sizing: border-box;
      width: min(440px, 100%);
      margin: 0 auto 8px 0;
      mat-button-toggle {
        flex: 1 1 0;
      }
      b {
        margin-left: 4px;
        font-variant-numeric: tabular-nums;
      }
    }
    .side .mat-button-toggle-checked {
      background: var(--mat-sys-primary);
      color: var(--mat-sys-on-primary);
      font-weight: 700;
    }
    .full .side {
      width: min(440px, 100% - 32px);
      margin: 8px auto 0;
    }
    .last {
      position: absolute;
      left: 8px;
      right: 8px;
      bottom: 8px;
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 2px 8px;
      padding: 8px 12px;
      border: 0;
      border-radius: var(--hc-control-radius);
      background: rgb(0 0 0 / 76%);
      color: #fff;
      font: var(--mat-sys-label-large);
      text-align: start;
      cursor: pointer;
      &:disabled {
        cursor: default;
      }
      .name {
        flex: 1 1 0;
        min-width: 0;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
      }
      small {
        flex: 1 0 100%;
        display: flex;
        align-items: center;
        gap: 4px;
        &.good {
          color: #ffd666;
          font-weight: 700;
        }
      }
      &.ok > mat-icon {
        color: #45e07f;
      }
      mat-spinner {
        --mat-progress-spinner-active-indicator-color: #fff;
      }
    }
    .hc-scan-stage .verdict {
      flex: none;
      min-height: 24px;
      margin: 8px 0;
    }
    .full .verdict {
      margin: 0 16px;
      text-align: center;
    }
    .buttons {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin: 0 0 16px;
    }
    .hc-scan-stage .save-bar {
      max-width: 440px;
      justify-content: space-between;
      flex-wrap: nowrap;
      .shoot {
        flex: 1 1 0;
        min-width: 0;
        max-width: 200px;
        height: 48px;
      }
    }
    .box {
      min-width: 0;
      padding: 12px 16px 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      h2 {
        display: flex;
        justify-content: space-between;
        margin: 0 0 8px;
        font: var(--mat-sys-title-medium);
        span {
          font-variant-numeric: tabular-nums;
        }
      }
    }
    .pending {
      margin-bottom: 12px;
      ul {
        list-style: none;
        margin: 0;
        padding: 0;
      }
      li {
        display: flex;
        align-items: center;
        gap: 8px;
        min-height: 48px;
        > span {
          flex: 1;
          min-width: 0;
          overflow-wrap: anywhere;
        }
      }
    }
    .table {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(min(100%, 340px), 1fr));
      gap: 12px;
    }
    /* En un móvil, solo el lado elegido: el otro está a un toque, con lo que suma */
    @media (max-width: 599.98px) {
      .table:not(.receiving) > .getting,
      .table.receiving > .giving {
        display: none;
      }
      .side {
        width: 100%;
      }
      .buttons > :not(.clear) {
        flex: 1 1 auto;
      }
    }
    .money {
      margin-top: 12px;
    }
    .two {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 12px;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
      gap: 16px 12px;
      margin: 8px 0;
    }
    mat-checkbox {
      display: block;
    }
    form .save-bar {
      .verdict {
        flex: 1 1 auto;
      }
      button {
        flex: 1 1 200px;
      }
    }
  `,
})
export class Fair {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly mine = inject(MyItems);
  private readonly preferences = inject(RecordPreferences);
  private readonly sections = inject(HobbySections);
  private readonly language = inject(LanguageService);
  private readonly dialog = inject(MatDialog);
  private readonly dialogs = inject(Dialogs);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly store = new LedgerStore(this.api, null);
  protected readonly scans = inject(CardScans);

  private readonly navigation = inject(NavigationService);
  readonly hobby = input.required<string>();
  protected readonly place = computed(() => this.sections.current(this.hobby()));
  private readonly key = computed(
    () => `hc.fair.${this.auth.me()?.id}.${this.hobby()}.${this.place()?.code ?? ''}`,
  );

  // Cada hobby y cada juego, con lo suyo
  private readonly start = computed(() => restoreDraft(this.key(), today()));
  protected readonly given = linkedSignal(() => this.start().given);
  protected readonly received = linkedSignal(() => this.start().received);
  protected readonly cashGiven = linkedSignal(() => this.start().cashGiven);
  protected readonly cashReceived = linkedSignal(() => this.start().cashReceived);
  protected readonly where = linkedSignal(() => this.start().place);
  protected readonly person = linkedSignal(() => this.start().person);
  protected readonly side = linkedSignal<TradeSide>(() => this.start().side);
  protected readonly auto = linkedSignal(() => this.start().auto);

  protected readonly currency = computed(() => this.preferences.value().currency);
  protected readonly collection = linkedSignal(() => this.preferences.value().updateCollection);
  protected readonly accounts = signal<boolean | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly more = signal(false);
  /** Lo que se puede escanear son cartas: los hobbies que se dividen en juegos. */
  protected readonly cards = computed(() => this.sections.of(this.hobby()).length > 0);
  protected readonly name = computed(
    () =>
      this.place()?.label ??
      this.navigation.hobbies().find((h) => h.slug === this.hobby())?.name ??
      '',
  );
  /** Lo apuntado hoy en este hobby y el dinero que ha dejado; null si aún no hay nada. */
  protected readonly day = signal<{ count: number; cents: number } | null>(null);

  protected readonly entries = computed(() =>
    this.scans
      .entries()
      .filter(
        (e) =>
          e.side && e.hobby === this.hobby() && (e.section ?? '') === (this.place()?.code ?? ''),
      ),
  );
  /** Las que aún no están en ningún lado: leyéndose o por decir cuáles son. */
  protected readonly pending = computed(() => this.entries().filter((e) => e.state !== 'found'));
  protected readonly reading = computed(
    () => this.pending().filter((e) => e.state === 'waiting' || e.state === 'reading').length,
  );
  protected readonly lastLine = computed(() => {
    const last = this.entries()[0];
    return last && [...this.given(), ...this.received()].find((l) => l.scan === last.id);
  });

  /** Con un lado vacío solo cuenta el dinero que viene por él: el otro no se ve ni se escribe. */
  private readonly cash = computed(() => ({
    given: this.received().length ? this.cashGiven() : null,
    received: this.given().length ? this.cashReceived() : null,
  }));
  protected readonly sums = computed(() => ({
    given: sideTotal(this.given(), this.cash().given),
    received: sideTotal(this.received(), this.cash().received),
  }));
  /** Se sabe lo que vale todo. */
  protected readonly priced = computed(() => allPriced([...this.given(), ...this.received()]));
  protected readonly kind = computed(() =>
    tradeKind(this.given(), this.received(), this.cash().given, this.cash().received),
  );
  protected readonly table = computed(() =>
    tableOf(this.given(), this.received(), this.cash().given, this.cash().received),
  );
  /** A qué porcentaje sale (ADR-295). */
  protected readonly percent = computed(() =>
    this.kind() && this.priced() ? tradePercent(this.table()) : null,
  );
  protected readonly saveKey = computed(() => {
    const kind = this.kind();
    return kind === 'sale' ? 'fair.saveSale' : kind === 'purchase' ? 'fair.saveBuy' : 'fair.save';
  });
  protected readonly hint = computed(() =>
    this.given().length
      ? 'fair.needPay'
      : this.received().length
        ? 'fair.needGive'
        : this.side() === 'GIVEN'
          ? 'fair.scanGiven'
          : 'fair.scanReceived',
  );
  protected readonly countable = computed(() => this.kind() !== 'trade' || this.priced());
  protected readonly counted = computed(
    () => this.countable() && countsByDefault(this.kind(), this.accounts(), this.preferences),
  );
  protected readonly verdict = computed(() => {
    if (!this.kind()) return null;
    if (!this.priced()) return { key: 'ledger.trades.missing', cents: 0, amount: '' };
    const diff = this.sums().received - this.sums().given;
    const key = diff > 0 ? 'ahead' : diff < 0 ? 'behind' : 'even';
    return { key: 'ledger.trades.' + key, cents: diff, amount: this.fmt(Math.abs(diff)) };
  });

  /** Idioma que se le puso a cada foto: si la persona lo cambia, el leído después ya no manda. */
  private readonly put = new Map<string, string | null>();

  constructor() {
    void this.preferences.load();
    effect(() => {
      keepDraft(this.key(), {
        ...emptyDraft(today()),
        given: this.given(),
        received: this.received(),
        cashGiven: this.cashGiven(),
        cashReceived: this.cashReceived(),
        person: this.person(),
        place: this.where(),
        side: this.side(),
        auto: this.auto(),
      });
    });
    effect(() => {
      const entries = this.entries();
      untracked(() => entries.filter((e) => e.state === 'found').forEach((e) => this.lay(e)));
    });
    // Quitar la línea quita también su foto
    effect(() => {
      const lines = new Set([...this.given(), ...this.received()].map((l) => l.scan));
      untracked(() => {
        for (const id of [...this.put.keys()]) {
          if (lines.has(id)) continue;
          this.put.delete(id);
          void this.scans.remove(id);
        }
      });
    });
    effect(() => {
      const hobby = this.hobby();
      const currency = this.currency();
      untracked(() => void this.countDay(hobby, currency));
    });
  }

  protected readonly dealKind = dealKind;

  protected balance(cash: { cashGiven: number; cashReceived: number } | null): void {
    this.cashGiven.set(cash?.cashGiven ? cash.cashGiven / 100 : null);
    this.cashReceived.set(cash?.cashReceived ? cash.cashReceived / 100 : null);
  }

  /** Una carta reconocida, encima de la mesa; o su idioma, que se lee después. */
  private lay(e: ScanEntry): void {
    const lines = e.side === 'GIVEN' ? this.given : this.received;
    const line = lines().find((l) => l.scan === e.id);
    if (!line) {
      const added = lineOf(e, this.preferences.value().cardLanguage ?? null);
      if (!added) return;
      this.put.set(e.id, added.language);
      lines.update((all) => [...all, added]);
      return;
    }
    const before = this.put.has(e.id) ? this.put.get(e.id) : line.language;
    if (!e.language) this.put.set(e.id, before ?? null);
    else {
      this.put.set(e.id, e.language);
      if (line.language === before && line.language !== e.language) {
        lines.update((all) => all.map((l) => (l === line ? { ...l, language: e.language } : l)));
      }
    }
  }

  protected readonly take: TakeCard = (shot, auto, known) =>
    !!this.scans.push(shot, { ...this.options(), auto, language: null }, known);

  private options() {
    return { hobby: this.hobby(), section: this.place()?.code, side: this.side() };
  }

  /** Cuál es, o qué hacer con ella. */
  protected which(e: ScanEntry): void {
    if (e.state === 'failed') return this.scans.retry(e.id);
    if (e.state === 'repeated') return void this.scans.another(e);
    this.search(e);
  }

  protected fromMine(): void {
    openFairMine(this.dialog, {
      hobby: this.hobby(),
      section: this.place()?.code,
      lines: this.given,
    });
  }

  protected byHand(): void {
    this.search(null);
  }

  private search(e: ScanEntry | null): void {
    const options = { ...this.options(), auto: false, language: null };
    openCardSearch(
      this.dialog,
      this.api,
      { hobby: options.hobby, section: options.section },
      e,
      (c) => {
        if (!e) return this.scans.add(c, options);
        // Ya estaba en la mesa: se cambia por la buena
        const change = (l: DraftLine): DraftLine =>
          l.scan === e.id
            ? {
                ...l,
                itemId: c.id,
                title: c.title,
                detail: c.detail,
                coverUrl: c.coverUrl,
                price: null,
                quote: null,
                languages: {},
              }
            : l;
        this.given.update((all) => all.map(change));
        this.received.update((all) => all.map(change));
        return this.scans.choose(e.id, c);
      },
    );
  }

  protected fmt(amount: number): string {
    return money(amount, this.currency(), this.language.current());
  }

  protected signed(amount: number): string {
    return (amount > 0 ? '+' : '') + this.fmt(amount);
  }

  protected priceOf(l: DraftLine): string | null {
    const value = unit(l);
    return value === null ? null : this.fmt(value);
  }

  protected readonly tagGiven = (l: DraftLine): LineNote | null => {
    if (!l.itemId) return null;
    const copies = this.mine.quantity(l.itemId);
    if (!copies) return { key: 'fair.notMine', icon: 'info' };
    return copies <= l.quantity ? { key: 'fair.last', icon: 'priority_high' } : null;
  };

  protected readonly tagReceived = (l: DraftLine): LineNote | null => {
    if (!l.itemId) return null;
    if (this.mine.wishlist().has(l.itemId)) {
      return { key: 'fair.wished', icon: 'favorite', good: true };
    }
    const count = this.mine.quantity(l.itemId);
    return count ? { key: 'fair.owned', params: { count }, icon: 'inventory_2' } : null;
  };

  protected tagOf(side: TradeSide): (l: DraftLine) => LineNote | null {
    return side === 'GIVEN' ? this.tagGiven : this.tagReceived;
  }

  protected async clear(): Promise<void> {
    if (
      await this.dialogs.confirm(this.i18n.translate('fair.clearConfirm'), {
        confirmKey: 'fair.clear',
      })
    ) {
      this.empty();
    }
  }

  /** Mesa limpia para el siguiente; el sitio se queda. */
  private empty(): void {
    this.entries().forEach((e) => void this.scans.remove(e.id));
    this.put.clear();
    this.given.set([]);
    this.received.set([]);
    this.cashGiven.set(null);
    this.cashReceived.set(null);
    this.person.set('');
    this.accounts.set(null);
    this.side.set('GIVEN');
  }

  protected async save(): Promise<void> {
    if (!this.kind() || this.busy() || this.reading()) return;
    if (this.pending().length) {
      const sure = await this.dialogs.confirm(
        this.i18n.translate('fair.pendingConfirm', { count: this.pending().length }),
        { confirmKey: this.saveKey() },
      );
      if (!sure) return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      await this.store.saveTrade(null, {
        tradedOn: today(),
        currency: this.currency(),
        place: this.where().trim() || undefined,
        person: this.person().trim() || undefined,
        givenCashCents: cents(this.cash().given) ?? 0,
        receivedCashCents: cents(this.cash().received) ?? 0,
        inAccounts: this.counted(),
        updateCollection: this.collection(),
        lines: tradeLines(this.given(), this.received(), this.hobby()),
      });
      this.empty();
      this.snack.open(this.i18n.translate('ledger.trades.saved'), undefined, { duration: 3500 });
      pageTop();
      void this.mine.reload();
      void this.countDay(this.hobby(), this.currency());
    } catch (e) {
      this.error.set(problemKey(e));
    } finally {
      this.busy.set(false);
    }
  }

  private async countDay(hobby: string, currency: string): Promise<void> {
    try {
      const { content } = await this.store.trades({ hobby, page: 0, size: 50 });
      const now = content.filter((x) => x.tradedOn === today());
      this.day.set(
        now.length
          ? {
              count: now.length,
              cents: now
                .filter((x) => x.currency === currency)
                .reduce((sum, x) => sum + x.receivedCashCents - x.givenCashCents, 0),
            }
          : null,
      );
    } catch {
      // Sin el resumen del día se puede cambiar igual
    }
  }
}
