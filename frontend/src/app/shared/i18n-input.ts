import { Component, input, model } from '@angular/core';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';

export type I18nText = { [lang: string]: string };

/**
 * Texto configurable en varios idiomas ({"es": "...", "en": "..."}, ADR-007).
 * El español es obligatorio; el resto opcional (fallback a español).
 */
@Component({
  selector: 'hc-i18n-input',
  imports: [MatFormFieldModule, MatInputModule, TranslocoDirective],
  template: `
    <div class="i18n" *transloco="let t">
      @for (lang of langs; track lang) {
        <mat-form-field class="field">
          <mat-label>{{ label() }} ({{ lang }})</mat-label>
          @if (multiline()) {
            <textarea
              matInput
              rows="2"
              [value]="value()[lang] ?? ''"
              (input)="set(lang, $any($event.target).value)"
              [required]="lang === 'es' && required()"
            ></textarea>
          } @else {
            <input
              matInput
              [value]="value()[lang] ?? ''"
              (input)="set(lang, $any($event.target).value)"
              [required]="lang === 'es' && required()"
            />
          }
          @if (lang !== 'es') {
            <mat-hint>{{ t('admin.common.fallbackHint') }}</mat-hint>
          }
        </mat-form-field>
      }
    </div>
  `,
  styles: `
    .i18n {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
      gap: 0 12px;
    }
  `,
})
export class I18nInput {
  readonly label = input.required<string>();
  readonly required = input(true);
  readonly multiline = input(false);
  readonly value = model<I18nText>({});
  protected readonly langs = ['es', 'en'];

  set(lang: string, text: string): void {
    this.value.set({ ...this.value(), [lang]: text });
  }
}

/** Texto en el idioma actual con fallback a español (para vistas de admin). */
export function i18nText(texts: I18nText | undefined | null, lang: string): string {
  if (!texts) return '';
  return texts[lang] || texts['es'] || Object.values(texts).find((v) => !!v) || '';
}
