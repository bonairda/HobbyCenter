import {
  booleanAttribute,
  Component,
  computed,
  effect,
  inject,
  input,
  model,
  signal,
  untracked,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';
import { LanguageService } from '../../core/i18n/language.service';
import { money } from '../../shared/money';
import { cents } from './day';

/** Los de siempre en una mesa: un toque y el precio queda puesto. */
export const QUICK_PERCENTS = [100, 90, 80, 70];

/**
 * Qué parte de su valor es un precio, en %; null si no se sabe lo que vale o si se va a más de diez
 * veces: una carta de cinco céntimos vendida a 9 € está «al 18000 %», y eso no dice nada.
 */
export function percentOf(price?: number | null, value?: number | null): number | null {
  if (price == null || !value || value < 0) return null;
  const percent = Math.round((price * 100) / value);
  return percent > 1000 ? null : percent;
}

/** Lo que hay en la mesa: las cosas de cada lado y el dinero, en céntimos. */
export interface Table {
  given: number;
  received: number;
  cashGiven: number;
  cashReceived: number;
}

/**
 * A qué porcentaje sale (ADR-295, ADR-323). Quien pone dinero compra: lo que pone (cosas y dinero) entre lo
 * que vale lo que se lleva. A quien le dan dinero vende: lo que se lleva (cosas y dinero) entre lo que vale
 * lo suyo. Sin dinero, como quien compra.
 */
export function tradePercent(t: Table): number | null {
  const cash = t.cashReceived - t.cashGiven;
  return cash > 0 || !t.received
    ? percentOf(t.received + cash, t.given)
    : percentOf(t.given - cash, t.received);
}

/** Cómo se dice ese porcentaje: con dinero para mí, «vendido al». */
export function dealKind(t: { cashGiven: number; cashReceived: number }): 'sold' | 'traded' {
  return t.cashReceived > t.cashGiven ? 'sold' : 'traded';
}

/** El dinero que hace falta para que el intercambio salga a ese porcentaje. */
export function cashFor(
  percent: number,
  given: number,
  received: number,
): { cashGiven: number; cashReceived: number } {
  // Lo mío vale más: me tienen que dar dinero, y el porcentaje es de lo que doy
  if (given > received) {
    const owed = Math.round((given * percent) / 100) - received;
    if (owed > 0) return { cashGiven: 0, cashReceived: owed };
  }
  const missing = Math.round((received * percent) / 100) - given;
  return { cashGiven: Math.max(0, missing), cashReceived: 0 };
}

const KEY = 'hc.deal.';

function last(kind: string): number | null {
  try {
    const n = Number(localStorage.getItem(KEY + kind));
    return n > 0 && n <= 200 ? n : null;
  } catch {
    return null;
  }
}

/**
 * Un precio y su porcentaje sobre lo que vale (ADR-295): se escribe cualquiera de los dos, o se toca uno
 * de los de siempre. Si cambia lo que vale (otra cantidad, otro idioma), el precio sigue al porcentaje.
 */
@Component({
  selector: 'hc-deal-price',
  imports: [FormsModule, MatFormFieldModule, MatInputModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <div class="two">
        <mat-form-field subscriptSizing="dynamic">
          <mat-label>{{ label() }}</mat-label>
          <input
            matInput
            type="number"
            min="0"
            step="0.01"
            inputmode="decimal"
            [placeholder]="placeholder()"
            [ngModelOptions]="{ standalone: true }"
            [ngModel]="price()"
            (ngModelChange)="write($event)"
            [attr.cdkFocusInitial]="focus() ? '' : null"
          />
          <span matTextSuffix>{{ currency() }}</span>
        </mat-form-field>
        @if (worth()) {
          <mat-form-field class="percent" subscriptSizing="dynamic">
            <mat-label>{{ t('deal.of') }}</mat-label>
            <input
              matInput
              type="number"
              min="1"
              max="999"
              step="1"
              inputmode="numeric"
              [ngModelOptions]="{ standalone: true }"
              [ngModel]="percent()"
              (ngModelChange)="ask($event)"
              [attr.aria-label]="t('deal.percentOf')"
            />
            <span matTextSuffix>%</span>
          </mat-form-field>
        } @else if (askValue()) {
          <mat-form-field class="percent" subscriptSizing="dynamic">
            <mat-label>{{ t('deal.value') }}</mat-label>
            <input
              matInput
              type="number"
              min="0"
              step="0.01"
              inputmode="decimal"
              [ngModelOptions]="{ standalone: true, updateOn: 'blur' }"
              [ngModel]="own()"
              (ngModelChange)="own.set($event)"
            />
            <span matTextSuffix>{{ currency() }}</span>
          </mat-form-field>
        }
      </div>
      @if (worth(); as w) {
        <div class="quick" role="group" [attr.aria-label]="t('deal.percentOf')">
          <span>{{ t('deal.worth', { amount: fmt(w) }) }}</span>
          @for (p of percents; track p) {
            <button
              type="button"
              class="hc-pill"
              [attr.aria-pressed]="percent() === p"
              (click)="ask(p)"
            >
              {{ p }} %
            </button>
          }
        </div>
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
    }
    .two {
      display: flex;
      gap: 8px;
      > * {
        flex: 1 1 0;
        min-width: 0;
      }
      > .percent {
        flex: 0 1 124px;
      }
    }
    .quick {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 6px;
      margin-top: 8px;
      > span {
        flex: 1 1 auto;
        color: var(--mat-sys-on-surface-variant);
        font: var(--mat-sys-body-medium);
      }
    }
  `,
})
export class DealPrice {
  private readonly language = inject(LanguageService);
  readonly label = input.required<string>();
  /** Lo que vale todo, en céntimos; null si no se sabe. */
  readonly value = input<number | null>(null);
  readonly currency = input.required<string>();
  /** Vender y comprar recuerdan cada uno su último porcentaje. */
  readonly kind = input<'sell' | 'buy'>('sell');
  /** Sale ya puesto con el último porcentaje. */
  readonly auto = input(false, { transform: booleanAttribute });
  /** Sin precio conocido, se puede escribir lo que vale. */
  readonly askValue = input(false, { transform: booleanAttribute });
  readonly focus = input(false, { transform: booleanAttribute });
  readonly placeholder = input('');
  /** En la moneda, no en céntimos. */
  readonly price = model<number | null>(null);
  /** Lo que vale, escrito a mano. */
  readonly own = model<number | null>(null);

  protected readonly percents = QUICK_PERCENTS;
  protected readonly worth = computed(() => this.value() || cents(this.own()) || null);
  /** El porcentaje elegido: manda sobre el precio hasta que se escribe uno. */
  private readonly asked = signal<number | null>(null);
  protected readonly percent = computed(
    () => this.asked() ?? percentOf(cents(this.price()), this.worth()),
  );

  constructor() {
    effect(() => {
      const worth = this.worth();
      if (!worth) return;
      untracked(() => {
        if (this.asked() === null && this.auto() && this.price() === null) {
          this.asked.set(last(this.kind()) ?? 100);
        }
        this.follow();
      });
    });
  }

  protected fmt(amount: number): string {
    return money(amount, this.currency(), this.language.current());
  }

  protected write(price: number | null): void {
    this.asked.set(null);
    this.price.set(price);
  }

  protected ask(percent: number | null): void {
    if (!percent || percent <= 0) {
      this.asked.set(null);
      return;
    }
    this.asked.set(percent);
    this.follow();
    try {
      localStorage.setItem(KEY + this.kind(), String(percent));
    } catch {
      // Sin almacenamiento, solo esta vez
    }
  }

  private follow(): void {
    const percent = this.asked();
    const worth = this.worth();
    if (percent && worth) this.price.set(Math.round((worth * percent) / 100) / 100);
  }
}

/** «80 %» junto a un precio: a qué parte de su valor se vendió, se compró o se cambió. */
@Component({
  selector: 'hc-deal-tag',
  imports: [TranslocoDirective],
  template: `
    @if (percent() !== null) {
      <ng-container *transloco="let t">{{
        t('deal.at.' + kind(), { percent: percent() })
      }}</ng-container>
    }
  `,
  styles: `
    :host {
      display: inline-block;
      padding: 1px 8px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      font: var(--mat-sys-label-large);
      font-variant-numeric: tabular-nums;
      white-space: nowrap;
      &:empty {
        display: none;
      }
    }
    :host([hidden]) {
      display: none;
    }
  `,
  host: { '[hidden]': 'percent() === null' },
})
export class DealTag {
  readonly percent = input.required<number | null>();
  readonly kind = input<'sold' | 'bought' | 'traded'>('sold');
}

/** Cuadrar un intercambio con dinero para que salga a un porcentaje, de un toque. */
@Component({
  selector: 'hc-deal-balance',
  imports: [TranslocoDirective],
  template: `
    <div role="group" [attr.aria-label]="t('deal.balance')" *transloco="let t">
      <span>{{ t('deal.balance') }}</span>
      @for (p of percents; track p) {
        <button
          type="button"
          class="hc-pill"
          [attr.aria-pressed]="percent() === p"
          (click)="cash.set(ask(p))"
        >
          {{ p }} %
        </button>
      }
    </div>
  `,
  styles: `
    div {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 6px;
      margin: 8px 0;
    }
    span {
      flex: 1 1 auto;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-medium);
    }
    /* En el móvil, el texto arriba y los porcentajes en una sola fila */
    @media (max-width: 599.98px) {
      span {
        flex-basis: 100%;
      }
      button {
        flex: 1 1 0;
        padding: 0 4px;
      }
    }
  `,
})
export class DealBalance {
  readonly given = input.required<number>();
  readonly received = input.required<number>();
  readonly percent = input.required<number | null>();
  readonly cash = model<{ cashGiven: number; cashReceived: number } | null>(null);
  protected readonly percents = QUICK_PERCENTS;

  protected ask(percent: number) {
    return cashFor(percent, this.given(), this.received());
  }
}
