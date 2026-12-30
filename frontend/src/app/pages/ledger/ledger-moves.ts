import { Component, computed, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { LedgerStatsView } from '../../api/models/ledger-stats-view';
import { CoverPlaceholder } from '../../shared/cover-placeholder';
import { MoneyMove } from '../../shared/money-move';
import { SmallImage } from '../../shared/small-image';

const FEW = 6;

type Side = 'open' | 'sold';

/** Lo que más ha cambiado desde que se compró (ADR-380): de lo que queda por vender o de lo vendido. */
@Component({
  selector: 'hc-ledger-moves',
  imports: [
    CoverPlaceholder,
    MatButtonModule,
    MatChipsModule,
    MoneyMove,
    RouterLink,
    SmallImage,
    TranslocoDirective,
  ],
  template: `
    @if (sides().length) {
      <section *transloco="let t" [attr.aria-label]="t('ledger.worth.moves')">
        <div class="top">
          <h2>{{ t('ledger.worth.moves') }}</h2>
          @if (sides().length > 1) {
            <mat-chip-listbox
              class="hc-scroll-chips"
              [attr.aria-label]="t('ledger.show')"
              [value]="side()"
              hideSingleSelectionIndicator
            >
              @for (s of sides(); track s) {
                <mat-chip-option
                  [value]="s"
                  [selectable]="side() !== s"
                  (click)="picked.set(s); all.set(false)"
                  >{{ t('ledger.shows.' + s) }}</mat-chip-option
                >
              }
            </mat-chip-listbox>
          }
        </div>
        <ul>
          @for (m of moves(); track m.id) {
            <li>
              <span class="cover">
                @if (m.coverUrl) {
                  <img [src]="m.coverUrl | smallImage" alt="" loading="lazy" />
                } @else {
                  <hc-cover-placeholder icon="sell" />
                }
              </span>
              <span class="name">
                @if (m.itemId && m.hobby) {
                  <a [routerLink]="['/h', m.hobby, 'items', m.itemId]">{{ m.title }}</a>
                } @else {
                  {{ m.title }}
                }
                <small
                  >{{ m.detail }}
                  @if (m.quantity > 1) {
                    ×{{ m.quantity }}
                  }
                </small>
              </span>
              <hc-money-move
                [was]="m.was"
                [now]="m.now"
                [currency]="m.currency"
                [scale]="scale()"
              />
            </li>
          }
        </ul>
        @if (list().length > few) {
          <button mat-button type="button" (click)="all.set(!all())">
            {{ t(all() ? 'ledger.worth.less' : 'ledger.worth.more', { count: list().length }) }}
          </button>
        }
      </section>
    }
  `,
  styles: `
    section {
      margin-bottom: 16px;
      padding: 16px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
    }
    .top {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 8px 16px;
      margin-bottom: 8px;
    }
    h2 {
      margin: 0;
      font: var(--mat-sys-title-medium);
    }
    ul {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(100%, 300px), 1fr));
      gap: 8px 32px;
      margin: 0;
      padding: 0;
      list-style: none;
    }
    li {
      display: grid;
      grid-template-columns: 40px minmax(0, 1fr);
      align-items: center;
      gap: 4px 12px;
      padding: 8px 0;
      hc-money-move {
        grid-column: 1 / -1;
      }
    }
    .cover {
      position: relative;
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
    .name {
      display: flex;
      flex-direction: column;
      overflow-wrap: anywhere;
      font: var(--mat-sys-title-small);
      a {
        color: inherit;
        text-decoration: none;
        &:hover {
          text-decoration: underline;
        }
      }
      small {
        color: var(--mat-sys-on-surface-variant);
        font: var(--mat-sys-body-small);
      }
    }
  `,
})
export class LedgerMoves {
  readonly stats = input.required<LedgerStatsView>();
  protected readonly few = FEW;
  protected readonly picked = signal<Side>('open');
  protected readonly all = signal(false);
  protected readonly sides = computed<Side[]>(() => {
    const s = this.stats();
    return [
      ...(s.openMoves.length ? (['open'] as const) : []),
      ...(s.soldMoves.length ? (['sold'] as const) : []),
    ];
  });
  protected readonly side = computed<Side>(() =>
    this.sides().includes(this.picked()) ? this.picked() : (this.sides()[0] ?? 'open'),
  );
  protected readonly list = computed(() => {
    const s = this.stats();
    return this.side() === 'open'
      ? s.openMoves.map((l) => ({ ...l, was: l.buyCents!, now: l.valueCents! }))
      : s.soldMoves.map((l) => ({ ...l, was: l.buyCents!, now: l.sellCents! - l.costsCents }));
  });
  protected readonly moves = computed(() => (this.all() ? this.list() : this.list().slice(0, FEW)));
  protected readonly scale = computed(() =>
    Math.max(1, ...this.moves().flatMap((m) => [m.was, m.now])),
  );
}
