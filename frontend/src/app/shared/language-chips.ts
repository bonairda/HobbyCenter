import { Component, computed, inject, input, output } from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';
import { LanguageService } from '../core/i18n/language.service';
import { cardLanguageName } from './card-language';

/** El idioma de una carta, de un toque (ADR-296). Tocar el elegido lo quita. */
@Component({
  selector: 'hc-language-chips',
  imports: [TranslocoDirective],
  template: `
    <div role="group" [attr.aria-label]="t('cardLanguage.label')" *transloco="let t">
      @for (l of all(); track l.code) {
        <button
          type="button"
          class="hc-pill"
          [disabled]="disabled()"
          [attr.aria-pressed]="value() === l.code"
          [attr.aria-label]="l.name"
          [title]="l.name"
          (click)="changed.emit(value() === l.code ? null : l.code)"
        >
          {{ l.code }}
        </button>
      }
    </div>
  `,
  styles: `
    div {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
    }
  `,
})
export class LanguageChips {
  private readonly language = inject(LanguageService);
  readonly options = input.required<string[]>();
  readonly value = input<string | null>(null);
  readonly disabled = input(false);
  readonly changed = output<string | null>();
  protected readonly all = computed(() =>
    this.options().map((code) => ({ code, name: cardLanguageName(code, this.language.current()) })),
  );
}
