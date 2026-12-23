import { Component, computed, inject, input, output } from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';
import { NavigationService } from '../core/navigation/navigation.service';
import { PickOne } from './pick-one';

/**
 * Juego o categoría de un hobby para lo que mezcla los suyos (ADR-256): Pokémon, Magic… o anime y
 * manga. No sale si el hobby no se divide.
 */
@Component({
  selector: 'hc-part-chips',
  imports: [PickOne, TranslocoDirective],
  template: `
    @if (parts().length > 1) {
      <hc-pick-one
        *transloco="let t"
        [label]="t('dashboard.category')"
        [choices]="choices()"
        [value]="part()"
        [emptyLabel]="t('dashboard.allCategories')"
        (picked)="picked.emit($event)"
      />
    }
  `,
  styles: `
    :host:has(hc-pick-one) {
      display: block;
      margin-bottom: 12px;
    }
  `,
})
export class PartChips {
  private readonly navigation = inject(NavigationService);
  readonly hobby = input.required<string>();
  readonly part = input('');
  readonly picked = output<string>();
  protected readonly parts = computed(
    () => this.navigation.nav().hobbies.find((h) => h.slug === this.hobby())?.parts ?? [],
  );
  protected readonly choices = computed(() => [{ code: '', label: '' }, ...this.parts()]);
}
