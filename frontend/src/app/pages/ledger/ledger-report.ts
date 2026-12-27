import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { LedgerReportView } from '../../api/models/ledger-report-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { saveFile } from '../../shared/files';
import { money } from '../../shared/money';
import { DealTag, percentOf } from './deal';
import { LedgerStore } from './ledger-store';
import { Loading } from '../../shared/loading';

const SPANS = ['today', 'yesterday', 'week', 'month'] as const;
type Span = (typeof SPANS)[number];

/** aaaa-mm-dd del calendario de quien mira, no de UTC. */
export function isoDay(d: Date): string {
  const two = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${two(d.getMonth() + 1)}-${two(d.getDate())}`;
}

/** Los días de cada atajo; la semana empieza en lunes. */
export function spanDays(span: Span, now = new Date()): { from: string; to: string } {
  const day = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  const from = new Date(day);
  if (span === 'yesterday') {
    from.setDate(day.getDate() - 1);
    return { from: isoDay(from), to: isoDay(from) };
  }
  if (span === 'week') from.setDate(day.getDate() - ((day.getDay() + 6) % 7));
  if (span === 'month') from.setDate(1);
  return { from: isoDay(from), to: isoDay(day) };
}

/** Una celda de CSV: entre comillas, y sin que la hoja de cálculo la tome por una fórmula. */
export function csvCell(value: string | number): string {
  const text = String(value);
  const safe = typeof value === 'string' && /^[=+\-@\t\r]/.test(text) ? "'" + text : text;
  return `"${safe.replaceAll('"', '""')}"`;
}

/** Balance de un día o de varios en «Compras y ventas» (ADR-199): lo que entró, lo que salió y qué fue. */
@Component({
  selector: 'hc-ledger-report',
  imports: [
    Loading,
    DatePipe,
    DealTag,
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <section *transloco="let t" aria-labelledby="report-title">
      <div class="head">
        <h2 id="report-title">{{ t('ledger.report.title') }}</h2>
        <button mat-stroked-button [disabled]="!report()?.moves?.length" (click)="download()">
          <mat-icon>download</mat-icon>{{ t('ledger.report.download') }}
        </button>
      </div>
      <div class="filters">
        <mat-chip-listbox
          class="hc-scroll-chips"
          [attr.aria-label]="t('ledger.report.days')"
          [value]="span()"
          hideSingleSelectionIndicator
        >
          @for (s of spans; track s) {
            <mat-chip-option [value]="s" [selectable]="span() !== s" (click)="pick(s)">{{
              t('ledger.report.spans.' + s)
            }}</mat-chip-option>
          }
        </mat-chip-listbox>
        <mat-form-field subscriptSizing="dynamic">
          <mat-label>{{ t('ledger.report.from') }}</mat-label>
          <input
            matInput
            type="date"
            #a
            [value]="days().from"
            (change)="between(a.value, days().to)"
          />
        </mat-form-field>
        <mat-form-field subscriptSizing="dynamic">
          <mat-label>{{ t('ledger.report.to') }}</mat-label>
          <input
            matInput
            type="date"
            #b
            [value]="days().to"
            (change)="between(days().from, b.value)"
          />
        </mat-form-field>
      </div>
      @if (failed(); as key) {
        <p class="notice error"><mat-icon>error</mat-icon> {{ t(key) }}</p>
      }
      @if (report(); as r) {
        <dl class="sums" aria-live="polite">
          <div>
            <dt>{{ t('ledger.report.sold') }}</dt>
            <dd>{{ fmt(r.soldCents) }}</dd>
            <dd class="hint">{{ t('ledger.report.units', { count: r.soldUnits }) }}</dd>
            <dd class="hint">
              <hc-deal-tag kind="sold" [percent]="percentOf(r.soldPricedCents, r.soldValueCents)" />
            </dd>
          </div>
          <div>
            <dt>{{ t('ledger.report.bought') }}</dt>
            <dd>{{ fmt(r.boughtCents) }}</dd>
            <dd class="hint">{{ t('ledger.report.units', { count: r.boughtUnits }) }}</dd>
            <dd class="hint">
              <hc-deal-tag
                kind="bought"
                [percent]="percentOf(r.boughtPricedCents, r.boughtValueCents)"
              />
            </dd>
          </div>
          @if (r.costsCents) {
            <div>
              <dt>{{ t('ledger.report.costs') }}</dt>
              <dd>{{ fmt(r.costsCents) }}</dd>
            </div>
          }
          <div>
            <dt>{{ t('ledger.report.balance') }}</dt>
            <dd [class.up]="r.balanceCents > 0" [class.down]="r.balanceCents < 0">
              {{ signed(r.balanceCents) }}
            </dd>
            <dd class="hint">{{ t('ledger.report.profit', { amount: signed(r.profitCents) }) }}</dd>
          </div>
        </dl>
        @if (r.moves.length) {
          <ul>
            @for (m of shown(); track $index) {
              <li>
                <mat-icon [class.up]="m.kind === 'SELL'" aria-hidden="true">{{
                  m.kind === 'SELL' ? 'north_east' : 'south_west'
                }}</mat-icon>
                <span class="what">
                  {{ m.title }} ×{{ m.quantity }}
                  <small
                    >{{ t('ledger.report.kinds.' + m.kind) }} ·
                    {{ m.day | date: 'mediumDate' : undefined : language.current() }}</small
                  >
                </span>
                <strong>{{
                  m.cents === undefined || m.cents === null
                    ? '—'
                    : signed(m.kind === 'SELL' ? m.cents : -m.cents)
                }}</strong>
              </li>
            }
          </ul>
          @if (r.moves.length > shown().length) {
            <button mat-button (click)="all.set(true)">
              {{ t('ledger.report.showAll', { count: r.moves.length }) }}
            </button>
          }
        } @else {
          <p class="muted">{{ t('ledger.report.nothing') }}</p>
        }
      } @else if (!failed()) {
        <hc-loading />
      }
    </section>
  `,
  styles: `
    section {
      margin-bottom: 16px;
      padding: 16px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
    }
    .head,
    .filters {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 12px;
      margin-bottom: 12px;
    }
    .head {
      justify-content: space-between;
    }
    h2 {
      margin: 0;
      font: var(--mat-sys-title-medium);
    }
    mat-form-field {
      width: 170px;
    }
    .sums {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(130px, 1fr));
      gap: 12px;
      margin: 0 0 8px;
    }
    dt,
    small,
    .hint,
    .muted {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    dd {
      margin: 0;
    }
    dd:not(.hint) {
      font: var(--mat-sys-title-large);
      font-variant-numeric: tabular-nums;
    }
    .up {
      color: light-dark(#0b6b2b, #7ddc95);
    }
    .down {
      color: light-dark(#b3261e, #ffb4ab);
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
      padding: 8px 0;
      border-top: 1px solid var(--mat-sys-outline-variant);
      strong {
        font-variant-numeric: tabular-nums;
        white-space: nowrap;
      }
    }
    .what {
      flex: 1;
      min-width: 0;
      overflow-wrap: anywhere;
      small {
        display: block;
      }
    }
  `,
})
export class LedgerReport {
  readonly store = input.required<LedgerStore>();
  readonly hobby = input('');
  readonly currency = input<string>();
  /** Cambia cuando se apunta o se borra algo. */
  readonly version = input(0);
  protected readonly language = inject(LanguageService);
  private readonly i18n = inject(TranslocoService);

  protected readonly percentOf = percentOf;
  protected readonly spans = SPANS;
  protected readonly days = signal(spanDays('today'));
  protected readonly span = computed(
    () =>
      SPANS.find((s) => {
        const d = spanDays(s);
        return d.from === this.days().from && d.to === this.days().to;
      }) ?? null,
  );
  protected readonly report = signal<LedgerReportView | null>(null);
  protected readonly failed = signal<string | null>(null);
  protected readonly all = signal(false);
  protected readonly shown = computed(() => {
    const moves = this.report()?.moves ?? [];
    return this.all() ? moves : moves.slice(0, 8);
  });
  private asked = 0;

  constructor() {
    effect(() => {
      const store = this.store();
      const q = {
        ...this.days(),
        hobby: this.hobby() || undefined,
        currency: this.currency(),
      };
      this.version();
      untracked(() => void this.load(store, q));
    });
  }

  private async load(store: LedgerStore, q: Parameters<LedgerStore['report']>[0]): Promise<void> {
    const n = ++this.asked;
    try {
      const r = await store.report(q);
      if (n !== this.asked) return;
      this.failed.set(null);
      this.report.set(r);
    } catch (e) {
      if (n === this.asked) this.failed.set(problemKey(e));
    }
  }

  protected pick(span: Span): void {
    this.all.set(false);
    this.days.set(spanDays(span));
  }

  /** Si se cruzan, vale el que se acaba de cambiar. */
  protected between(from: string, to: string): void {
    if (!from || !to) return;
    this.all.set(false);
    const moved = from !== this.days().from ? from : to;
    this.days.set(from <= to ? { from, to } : { from: moved, to: moved });
  }

  protected fmt(cents: number): string {
    return money(cents, this.report()?.currency ?? 'EUR', this.language.current());
  }

  protected signed(cents: number): string {
    return (cents > 0 ? '+' : '') + this.fmt(cents);
  }

  /** CSV con punto y coma y coma decimal en español: así lo abre Excel sin preguntar. */
  protected async download(): Promise<void> {
    const r = this.report()!;
    const es = this.language.current() === 'es';
    // Los importes van tal cual: un negativo es un número nuestro, no una fórmula
    const amount = (c?: number | null) =>
      `"${c === undefined || c === null ? '' : (c / 100).toFixed(2).replace('.', es ? ',' : '.')}"`;
    const t = (k: string) => csvCell(this.i18n.translate<string>('ledger.report.' + k));
    const columns = ['day', 'kind', 'what', 'quantity', 'amount', 'costs', 'gain', 'currency'];
    const text = [
      columns.map((c) => t('columns.' + c)),
      ...r.moves.map((m) => [
        csvCell(m.day),
        t('kinds.' + m.kind),
        csvCell(m.title),
        csvCell(m.quantity),
        amount(m.cents),
        amount(m.costsCents),
        amount(m.profitCents),
        csvCell(r.currency),
      ]),
      [],
      [t('sold'), amount(r.soldCents)],
      [t('bought'), amount(r.boughtCents)],
      [t('costs'), amount(r.costsCents)],
      [t('balance'), amount(r.balanceCents)],
    ]
      .map((row) => row.join(es ? ';' : ','))
      .join('\r\n');
    const name = r.from === r.to ? r.from : `${r.from}_${r.to}`;
    await saveFile(
      new Blob(['\ufeff' + text], { type: 'text/csv;charset=utf-8' }),
      `balance-${name}.csv`,
    );
  }
}
