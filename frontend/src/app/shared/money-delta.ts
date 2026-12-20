import { booleanAttribute, Component, computed, inject, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { LanguageService } from '../core/i18n/language.service';
import { money } from './money';

/**
 * Diferencia entre dos importes: flecha, cantidad con signo y tanto por ciento. Gastar más o menos no
 * es bueno ni malo y va sin color; lo que se gana o se pierde (`gain`), con él.
 */
@Component({
  selector: 'hc-money-delta',
  imports: [MatIconModule],
  template: `
    <span class="d" [class.up]="gain() && diff() > 0" [class.down]="gain() && diff() < 0">
      <mat-icon inline aria-hidden="true">{{
        diff() > 0 ? 'arrow_upward' : diff() < 0 ? 'arrow_downward' : 'drag_handle'
      }}</mat-icon>
      {{ text() }}
    </span>
    <ng-content />
  `,
  styles: `
    :host {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .d {
      color: var(--mat-sys-on-surface);
      font-weight: 600;
      white-space: nowrap;
      mat-icon {
        vertical-align: -2px;
      }
    }
    .up {
      color: light-dark(#0b6b2b, #7ddc95);
    }
    .down {
      color: light-dark(#b3261e, #ffb4ab);
    }
  `,
})
export class MoneyDelta {
  private readonly language = inject(LanguageService);
  readonly now = input.required<number>();
  readonly before = input.required<number>();
  readonly currency = input.required<string>();
  readonly gain = input(false, { transform: booleanAttribute });
  protected readonly diff = computed(() => this.now() - this.before());
  protected readonly text = computed(() => {
    const lang = this.language.current();
    const diff = this.diff();
    const amount = (diff > 0 ? '+' : '') + money(diff, this.currency(), lang);
    const before = this.before();
    if (!before || !diff) return amount;
    const percent = new Intl.NumberFormat(lang, {
      style: 'percent',
      maximumFractionDigits: Math.abs(diff / before) < 0.1 ? 1 : 0,
      signDisplay: 'exceptZero',
    }).format(diff / before);
    return `${amount} (${percent})`;
  });
}
