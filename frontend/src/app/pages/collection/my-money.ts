import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatChipsModule } from '@angular/material/chips';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getMyMoney } from '../../api/fn/money-controller/get-my-money';
import { CollectionItemRef } from '../../api/models/collection-item-ref';
import { CollectionMoneyView } from '../../api/models/collection-money-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { AppearanceService } from '../../core/theme/appearance.service';
import { CoverPlaceholder } from '../../shared/cover-placeholder';
import { MoneyChart, MoneyPoint } from '../../shared/money-chart';
import { PartChips } from '../../shared/part-chips';
import { MoneyDelta } from '../../shared/money-delta';
import { MONEY_PERIODS, MoneyPeriod, periodLabel, periodShort } from '../../shared/money-period';
import { AuthService } from '../../core/auth/auth.service';
import { money } from '../../shared/money';

/** Una fila con portada: una compra (con su día) o un item cuyo precio ha cambiado (antes y ahora). */
interface Row {
  key: string;
  item: CollectionItemRef;
  quantity: number;
  day?: string;
  cents: number;
  before?: number;
}

/**
 * Gastos y valor (/money, ADR-194): lo gastado por semanas, meses o años comparado con antes, lo que
 * vale la colección y qué ha subido o bajado. Lo elegido va en la dirección.
 */
@Component({
  selector: 'hc-my-money',
  imports: [
    CoverPlaceholder,
    DatePipe,
    MatButtonModule,
    MatButtonToggleModule,
    MatChipsModule,
    MatIconModule,
    MatProgressBarModule,
    MoneyChart,
    MoneyDelta,
    PartChips,
    RouterLink,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('money.title') }}</h1>
      <p class="lead">{{ t('money.lead') }}</p>
      @if (locked()) {
        <a class="panel locked" routerLink="/premium">
          <mat-icon>workspace_premium</mat-icon><span>{{ t('money.locked') }}</span>
        </a>
      } @else if (failed(); as key) {
        <p class="notice error">
          <mat-icon>error</mat-icon> {{ t(key) }}
          <button mat-button (click)="load()">{{ t('common.retry') }}</button>
        </p>
      } @else if (!data()) {
        <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
      }
      @if (data(); as d) {
        @if (hobbies().length > 1) {
          <mat-chip-listbox
            class="hc-scroll-chips"
            [attr.aria-label]="t('hobbyFilter.hobby')"
            [value]="hobby()"
            hideSingleSelectionIndicator
          >
            <mat-chip-option
              value=""
              [selectable]="!!hobby()"
              (click)="go({ hobby: null, part: null })"
              >{{ t('money.everything') }}</mat-chip-option
            >
            @for (h of hobbies(); track h.slug) {
              <mat-chip-option
                [value]="h.slug"
                [selectable]="hobby() !== h.slug"
                (click)="go({ hobby: h.slug, part: null })"
              >
                <mat-icon matChipAvatar [style.color]="h.color">{{
                  h.icon || 'interests'
                }}</mat-icon>
                {{ h.name }}
              </mat-chip-option>
            }
          </mat-chip-listbox>
        }
        @if (hobby()) {
          <hc-part-chips
            [hobby]="hobby()"
            [part]="part()"
            (picked)="go({ part: $event || null })"
          />
        }
        <div class="when">
          <mat-button-toggle-group
            [value]="period()"
            (change)="go({ period: $event.value, at: null })"
            [attr.aria-label]="t('money.period')"
            hideSingleSelectionIndicator
          >
            @for (p of periods; track p) {
              <mat-button-toggle [value]="p">{{ t('money.periods.' + p) }}</mat-button-toggle>
            }
          </mat-button-toggle-group>
          <div class="pick">
            <button
              mat-icon-button
              [disabled]="!neighbour(-1)"
              (click)="go({ at: neighbour(-1) })"
              [attr.aria-label]="t('money.before')"
            >
              <mat-icon>chevron_left</mat-icon>
            </button>
            <strong aria-live="polite">{{ label() }}</strong>
            <button
              mat-icon-button
              [disabled]="!neighbour(1)"
              (click)="go({ at: neighbour(1) })"
              [attr.aria-label]="t('money.after')"
            >
              <mat-icon>chevron_right</mat-icon>
            </button>
          </div>
        </div>

        <div class="body" [class.busy]="loading()" [style.--hc-accent]="accent()">
          <section class="tiles">
            <div class="tile main">
              <span>{{ t('money.spent') }}</span>
              <strong>{{ fmt(d.spentCents) }}</strong>
              <hc-money-delta
                [now]="d.spentCents"
                [before]="d.previousCents"
                [currency]="d.currency"
              >
                {{ t('money.vs.' + d.period + (d.current ? '.same' : '.whole')) }}
              </hc-money-delta>
            </div>
            @if (d.yearAgoCents !== undefined && d.yearAgoCents !== null) {
              <div class="tile">
                <span>{{ t('money.yearAgo') }}</span>
                <strong>{{ fmt(d.yearAgoCents) }}</strong>
                <hc-money-delta
                  [now]="d.spentCents"
                  [before]="d.yearAgoCents"
                  [currency]="d.currency"
                  >{{ t('money.sinceThen') }}</hc-money-delta
                >
              </div>
            }
            <div class="tile">
              <span>{{ t('money.average.' + d.period) }}</span>
              <strong>{{
                d.averageCents === undefined || d.averageCents === null ? '—' : fmt(d.averageCents)
              }}</strong>
              <small>{{ t('money.paidTotal', { total: fmt(d.totalPaidCents) }) }}</small>
            </div>
            <div class="tile">
              <span>{{ t(d.current ? 'money.worth' : 'money.worthThen') }}</span>
              <strong>{{ worth() ? fmt(worth()!) : '—' }}</strong>
              @if (d.valueChangeCents !== undefined && d.valueChangeCents !== null) {
                <hc-money-delta
                  gain
                  [now]="worth()!"
                  [before]="worth()! - d.valueChangeCents"
                  [currency]="d.currency"
                  >{{ t('money.inPeriod') }}</hc-money-delta
                >
              } @else {
                <small>{{ t('money.noChange') }}</small>
              }
            </div>
            @if (d.comparedPaidCents) {
              <div class="tile">
                <span>{{ t('money.gain') }}</span>
                <strong>{{ fmt(d.comparedValueCents) }}</strong>
                <hc-money-delta
                  gain
                  [now]="d.comparedValueCents"
                  [before]="d.comparedPaidCents"
                  [currency]="d.currency"
                  >{{ t('money.gainHint', { paid: fmt(d.comparedPaidCents) }) }}</hc-money-delta
                >
              </div>
            }
          </section>

          <section class="panel">
            <h2>{{ t('money.spentBy.' + d.period) }}</h2>
            <hc-money-chart
              [points]="spentPoints()"
              [currency]="d.currency"
              [selected]="d.start"
              [reference]="average()"
              [pickable]="true"
              (picked)="go({ at: $event })"
            />
          </section>
          <section class="panel">
            <h2>{{ t('money.worthBy') }}</h2>
            @if (knownWorth() > 1) {
              <hc-money-chart
                kind="line"
                [points]="worthPoints()"
                [currency]="d.currency"
                [selected]="d.start"
              />
            } @else {
              <p class="muted">{{ t(knownWorth() ? 'money.worthSoon' : 'money.noWorth') }}</p>
            }
          </section>

          <div class="two">
            @if (d.hobbies.length) {
              <section class="panel">
                <h2>{{ t('money.byHobby') }}</h2>
                <ul class="hobbies">
                  @for (h of d.hobbies; track h.slug) {
                    <li>
                      <button type="button" (click)="go({ hobby: h.slug, part: null })">
                        <span class="name">{{ h.name }}</span>
                        <strong>{{ fmt(h.spentCents) }}</strong>
                        <span class="track"
                          ><i
                            [style.width.%]="(h.spentCents * 100) / hobbyMax()"
                            [style.background]="color(h.slug, h.color)"
                          ></i
                        ></span>
                        <hc-money-delta
                          [now]="h.spentCents"
                          [before]="h.previousCents"
                          [currency]="d.currency"
                        />
                      </button>
                    </li>
                  }
                </ul>
              </section>
            }
            @for (list of lists(); track list.key) {
              <section class="panel">
                <h2>{{ t('money.' + list.key) }}</h2>
                <ul class="rows">
                  @for (r of list.rows; track r.key) {
                    <li>
                      <a [routerLink]="['/h', r.item.hobby, 'items', r.item.id]">
                        <span class="cover">
                          @if (r.item.coverUrl) {
                            <img [src]="r.item.coverUrl" alt="" loading="lazy" />
                          } @else {
                            <hc-cover-placeholder [icon]="r.item.contentTypeIcon" />
                          }
                        </span>
                        <span class="what">
                          <span class="name">{{ r.item.title }}</span>
                          <small>
                            @if (r.day) {
                              {{ r.day | date: 'mediumDate' : undefined : language.current() }}
                            } @else {
                              {{ fmt(r.before!) }} → {{ fmt(r.cents) }}
                            }
                            @if (r.quantity > 1) {
                              · ×{{ r.quantity }}
                            }
                          </small>
                        </span>
                        @if (r.before === undefined) {
                          <strong>{{ fmt(r.cents) }}</strong>
                        } @else {
                          <hc-money-delta
                            gain
                            [now]="r.cents"
                            [before]="r.before"
                            [currency]="d.currency"
                          />
                        }
                      </a>
                    </li>
                  } @empty {
                    <li class="muted">
                      @if (list.key === 'purchases') {
                        {{ t('money.noPurchases') }}
                      } @else if (d.pricesSince) {
                        {{
                          t('money.noMovers', {
                            since:
                              (d.pricesSince | date: 'mediumDate' : undefined : language.current()),
                          })
                        }}
                      } @else {
                        {{ t('money.noPricesYet') }}
                      }
                    </li>
                  }
                </ul>
              </section>
            }
          </div>

          <details class="panel">
            <summary>{{ t('money.table') }}</summary>
            <div class="table-wrap" tabindex="0" role="region" [attr.aria-label]="t('money.table')">
              <table>
                <thead>
                  <tr>
                    <th>{{ t('money.periods.' + d.period) }}</th>
                    <th>{{ t('money.spent') }}</th>
                    <th>{{ t('money.difference') }}</th>
                    <th>{{ t('money.units') }}</th>
                    <th>{{ t('money.worthThen') }}</th>
                  </tr>
                </thead>
                <tbody>
                  @for (r of rows(); track r.start) {
                    <tr [class.on]="r.start === d.start">
                      <td>{{ r.label }}</td>
                      <td>{{ fmt(r.spentCents) }}</td>
                      <td>
                        @if (r.before !== null) {
                          <hc-money-delta
                            [now]="r.spentCents"
                            [before]="r.before"
                            [currency]="d.currency"
                          />
                        } @else {
                          —
                        }
                      </td>
                      <td>{{ r.items }}</td>
                      <td>
                        {{
                          r.valueCents === undefined || r.valueCents === null
                            ? '—'
                            : fmt(r.valueCents)
                        }}
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          </details>
          <p class="muted small">
            {{ t('money.how') }}
            @if (d.unpriced) {
              {{ t('money.unpriced', { count: d.unpriced }) }}
            }
            @if (d.otherCurrencies) {
              {{ t('money.otherCurrencies', { count: d.otherCurrencies, currency: d.currency }) }}
            }
          </p>
        </div>
      }
    </ng-container>
  `,
  styles: `
    .lead,
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .when {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 8px 16px;
      margin: 16px 0;
    }
    .pick {
      display: flex;
      align-items: center;
      strong {
        min-width: 150px;
        text-align: center;
      }
    }
    .body {
      transition: opacity 0.15s;
    }
    .busy {
      opacity: 0.55;
    }
    .tiles {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
      gap: 12px;
      margin-bottom: 16px;
    }
    .tile {
      display: flex;
      flex-direction: column;
      gap: 2px;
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
    .locked {
      display: flex;
      align-items: center;
      gap: 12px;
      color: inherit;
      text-decoration: none;
    }
    .two {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(min(100%, 420px), 1fr));
      gap: 0 16px;
      align-items: start;
    }
    .hobbies,
    .rows {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    .hobbies button {
      width: 100%;
      display: grid;
      grid-template-columns: 1fr auto;
      gap: 4px 12px;
      padding: 8px;
      border: 0;
      border-radius: var(--hc-radius-sm);
      background: none;
      color: inherit;
      font: inherit;
      text-align: left;
      cursor: pointer;
      &:hover {
        background: var(--mat-sys-surface-container);
      }
      .track,
      hc-money-delta {
        grid-column: 1 / -1;
      }
      .track {
        height: 8px;
        i {
          display: block;
          height: 100%;
          border-radius: 0 var(--hc-radius-sm) var(--hc-radius-sm) 0;
        }
      }
    }
    .rows a {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 6px 8px;
      border-radius: var(--hc-radius-sm);
      color: inherit;
      text-decoration: none;
      &:hover {
        background: var(--mat-sys-surface-container);
      }
      strong {
        font-variant-numeric: tabular-nums;
      }
    }
    .what {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
      small {
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .rows .name {
      overflow: hidden;
      display: -webkit-box;
      -webkit-line-clamp: 2;
      -webkit-box-orient: vertical;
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
    summary {
      cursor: pointer;
      font: var(--mat-sys-title-small);
    }
    .table-wrap {
      overflow-x: auto;
      margin-top: 8px;
    }
    table {
      width: 100%;
      border-collapse: collapse;
      font-variant-numeric: tabular-nums;
      th,
      td {
        padding: 8px 12px;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
        text-align: right;
        white-space: nowrap;
        &:first-child {
          text-align: left;
        }
      }
      th {
        font: var(--mat-sys-label-medium);
        color: var(--mat-sys-on-surface-variant);
      }
      .on {
        background: var(--mat-sys-surface-container);
      }
    }
    @media (max-width: 599px) {
      .tiles {
        grid-template-columns: 1fr 1fr;
      }
      .tile.main {
        grid-column: 1 / -1;
      }
      .when {
        flex-direction: column;
        align-items: stretch;
      }
      mat-button-toggle {
        flex: 1;
      }
      .pick {
        justify-content: space-between;
      }
    }
  `,
})
export class MyMoney {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly navigation = inject(NavigationService);
  private readonly appearance = inject(AppearanceService);
  private readonly transloco = inject(TranslocoService);
  protected readonly language = inject(LanguageService);
  protected readonly periods = MONEY_PERIODS;

  private readonly params = toSignal(this.route.queryParamMap, {
    initialValue: this.route.snapshot.queryParamMap,
  });
  protected readonly hobby = computed(() => this.params().get('hobby') ?? '');
  protected readonly part = computed(() => this.params().get('part') ?? '');
  protected readonly period = computed<MoneyPeriod>(
    () => MONEY_PERIODS.find((p) => p === this.params().get('period')) ?? 'MONTH',
  );
  private readonly at = computed(() => this.params().get('at'));

  protected readonly data = signal<CollectionMoneyView | null>(null);
  protected readonly loading = signal(false);
  protected readonly locked = signal(false);
  protected readonly failed = signal<string | null>(null);
  private asked = 0;

  protected readonly hobbies = computed(() => {
    const owned = this.data()?.owned ?? [];
    return this.navigation
      .nav()
      .hobbies.filter((h) => owned.includes(h.slug))
      .map((h) => ({ ...h, color: this.color(h.slug, h.color) }));
  });
  protected readonly accent = computed(
    () => this.hobbies().find((h) => h.slug === this.hobby())?.color ?? null,
  );
  protected readonly label = computed(() => {
    const d = this.data();
    return d ? periodLabel(d.start, d.period, this.language.current()) : '';
  });
  private readonly all = computed(() => {
    const d = this.data();
    const lang = this.language.current();
    return (d?.periods ?? []).map((p) => ({
      ...p,
      label: periodLabel(p.start, d!.period, lang),
      short: periodShort(p.start, d!.period, lang),
    }));
  });
  protected readonly spentPoints = computed<MoneyPoint[]>(() =>
    this.all().map((p) => ({
      key: p.start,
      short: p.short,
      label: p.label,
      cents: p.spentCents,
      note: p.items ? this.transloco.translate('money.unitsBought', { count: p.items }) : undefined,
    })),
  );
  protected readonly worthPoints = computed<MoneyPoint[]>(() =>
    this.all().map((p) => ({
      key: p.start,
      short: p.short,
      label: p.label,
      cents: p.valueCents ?? null,
    })),
  );
  protected readonly knownWorth = computed(
    () => this.worthPoints().filter((p) => p.cents !== null).length,
  );
  /** Lo que valía al acabar el periodo que se mira (o ahora). */
  protected readonly worth = computed(() => {
    const d = this.data();
    return d?.periods.find((p) => p.start === d.start)?.valueCents ?? null;
  });
  protected readonly average = computed(() => {
    const cents = this.data()?.averageCents;
    return cents ? { label: this.transloco.translate('money.averageShort'), cents } : null;
  });
  /** De lo más nuevo a lo más viejo, con lo del anterior para la diferencia. */
  protected readonly rows = computed(() =>
    this.all()
      .map((p, i, list) => ({ ...p, before: i ? list[i - 1].spentCents : null }))
      .reverse(),
  );
  protected readonly hobbyMax = computed(() =>
    Math.max(1, ...(this.data()?.hobbies ?? []).map((h) => h.spentCents)),
  );
  protected readonly lists = computed<{ key: string; rows: Row[] }[]>(() => {
    const d = this.data();
    if (!d) return [];
    const moved = (list: CollectionMoneyView['up']) =>
      list.map<Row>((m) => ({
        key: m.item.id,
        item: m.item,
        quantity: m.quantity,
        cents: m.nowCents,
        before: m.beforeCents,
      }));
    const purchases = d.purchases.map<Row>((p) => ({ ...p, key: p.item.id + p.day }));
    return [
      { key: 'purchases', rows: purchases },
      // Sin nada que haya cambiado, basta con decirlo una vez
      ...(d.up.length || d.down.length
        ? [
            { key: 'up', rows: moved(d.up) },
            { key: 'down', rows: moved(d.down) },
          ].filter((l) => l.rows.length)
        : [{ key: 'changes', rows: [] }]),
    ];
  });

  constructor() {
    effect(() => {
      this.hobby();
      this.part();
      this.period();
      this.at();
      this.language.current();
      untracked(() => void this.load());
    });
  }

  protected async load(): Promise<void> {
    // Sin la función no hay nada que pedir
    const locked = !this.auth.hasFeature('stats.advanced');
    this.locked.set(locked);
    if (locked) return;
    const turn = ++this.asked;
    this.loading.set(true);
    this.failed.set(null);
    try {
      const d = await this.api.invoke(getMyMoney, {
        hobby: this.hobby() || undefined,
        part: this.part() || undefined,
        period: this.period(),
        at: this.at() ?? undefined,
      });
      if (turn === this.asked) this.data.set(d);
    } catch (e) {
      if (turn !== this.asked) return;
      this.failed.set(problemKey(e));
    } finally {
      if (turn === this.asked) this.loading.set(false);
    }
  }

  /** El periodo de al lado del que se mira, si está en la gráfica. */
  protected neighbour(step: 1 | -1): string | null {
    const d = this.data();
    const i = d?.periods.findIndex((p) => p.start === d.start) ?? -1;
    return d?.periods[i + step]?.start ?? null;
  }

  protected go(queryParams: Record<string, string | null>): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams,
      queryParamsHandling: 'merge',
      replaceUrl: true,
    });
  }

  protected color(slug: string, color?: string | null): string | undefined {
    return this.appearance.hobbyColor(slug, color) ?? undefined;
  }

  protected fmt(cents: number): string {
    return money(cents, this.data()?.currency ?? 'EUR', this.language.current());
  }
}
