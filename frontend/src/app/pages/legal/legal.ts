import { Component, computed, input } from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';

const DOCS = ['privacy', 'terms', 'cookies'] as const;

/**
 * Textos legales. Borradores pendientes de revisión legal antes de la beta (Fase 7).
 */
@Component({
  selector: 'hc-legal',
  imports: [TranslocoDirective],
  template: `
    <article class="legal" *transloco="let t">
      <h1>{{ t('legal.' + key() + '.title') }}</h1>
      <p class="notice info">{{ t('legal.draft') }}</p>
      <p>{{ t('legal.' + key() + '.body') }}</p>
    </article>
  `,
  styles: `
    .legal {
      max-width: 720px;
      white-space: pre-line;
    }
  `,
})
export class Legal {
  readonly doc = input<string>();
  protected readonly key = computed(() =>
    (DOCS as readonly string[]).includes(this.doc() ?? '') ? this.doc()! : 'terms',
  );
}
