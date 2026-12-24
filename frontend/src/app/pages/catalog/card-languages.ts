import { Component, computed, inject, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { LanguageService } from '../../core/i18n/language.service';
import { cardLanguageName } from '../../shared/card-language';
import { LanguageChips } from '../../shared/language-chips';

/**
 * En qué idioma están mis copias de una carta (ADR-189): con una sola se elige y ya está; con
 * varias, cuántas hay de cada idioma. Todos a la vista, y se guarda al tocarlo (ADR-296).
 */
@Component({
  selector: 'hc-card-languages',
  imports: [LanguageChips, MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <span class="label">{{
        t(quantity() > 1 ? 'cardLanguage.copies' : 'cardLanguage.label')
      }}</span>
      @if (quantity() <= 1) {
        <hc-language-chips
          [options]="options()"
          [value]="used()[0]?.code ?? null"
          [disabled]="disabled()"
          (changed)="choose($event)"
        />
      } @else {
        <div class="rows">
          @for (l of used(); track l.code) {
            <span class="row">
              <button
                mat-icon-button
                [disabled]="disabled()"
                (click)="set(l.code, l.count - 1)"
                [attr.aria-label]="t('cardLanguage.less', { name: l.name })"
              >
                <mat-icon>remove</mat-icon>
              </button>
              {{ l.code }} <strong>{{ l.count }}</strong>
              <button
                mat-icon-button
                [disabled]="disabled()"
                (click)="set(l.code, l.count + 1)"
                [attr.aria-label]="t('cardLanguage.more', { name: l.name })"
              >
                <mat-icon>add</mat-icon>
              </button>
            </span>
          }
          @for (l of rest(); track l.code) {
            <button
              type="button"
              class="hc-pill"
              [disabled]="disabled()"
              [attr.aria-label]="t('cardLanguage.more', { name: l.name })"
              [title]="l.name"
              (click)="set(l.code, 1)"
            >
              + {{ l.code }}
            </button>
          }
          @if (unset() > 0) {
            <span class="unset">{{ t('cardLanguage.unset', { count: unset() }) }}</span>
          }
        </div>
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
      margin: 12px 0 4px;
    }
    .label {
      display: block;
      font: var(--mat-sys-label-large);
      margin-bottom: 6px;
    }
    .rows {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;
    }
    .row {
      display: inline-flex;
      align-items: center;
      gap: 2px;
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      border-radius: var(--hc-control-radius);
      font: var(--mat-sys-label-large);
    }
    .unset {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class CardLanguages {
  private readonly language = inject(LanguageService);
  readonly quantity = input.required<number>();
  readonly value = input.required<{ [code: string]: number }>();
  readonly options = input.required<string[]>();
  readonly disabled = input(false);
  readonly changed = output<{ [code: string]: number }>();

  protected readonly all = computed(() =>
    this.options().map((code) => ({
      code,
      name: cardLanguageName(code, this.language.current()),
      count: this.value()[code] ?? 0,
    })),
  );
  protected readonly used = computed(() => this.all().filter((l) => l.count > 0));
  protected readonly rest = computed(() => this.all().filter((l) => l.count === 0));
  protected readonly unset = computed(
    () => this.quantity() - this.used().reduce((sum, l) => sum + l.count, 0),
  );

  protected choose(code: string | null): void {
    this.changed.emit(code ? { [code]: 1 } : {});
  }

  protected set(code: string, count: number): void {
    this.changed.emit({ ...this.value(), [code]: count });
  }
}
