import { Component, computed, inject, input, output } from '@angular/core';
import { MatChipsModule } from '@angular/material/chips';
import { TranslocoDirective } from '@jsverse/transloco';
import { NavigationService } from '../core/navigation/navigation.service';

/**
 * Juego o categoría de un hobby para lo que mezcla los suyos (ADR-256): Pokémon, Magic… o anime y
 * manga. No sale si el hobby no se divide.
 */
@Component({
  selector: 'hc-part-chips',
  imports: [MatChipsModule, TranslocoDirective],
  template: `
    @if (parts().length > 1) {
      <mat-chip-listbox
        *transloco="let t"
        class="hc-scroll-chips"
        [attr.aria-label]="t('dashboard.category')"
        [value]="part()"
        hideSingleSelectionIndicator
      >
        <mat-chip-option value="" [selectable]="!!part()" (click)="picked.emit('')">{{
          t('dashboard.allCategories')
        }}</mat-chip-option>
        @for (p of parts(); track p.code) {
          <mat-chip-option
            [value]="p.code"
            [selectable]="part() !== p.code"
            (click)="picked.emit(p.code)"
            >{{ p.label }}</mat-chip-option
          >
        }
      </mat-chip-listbox>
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
}
