import { Component, computed, inject, model } from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { AppearanceService } from '../../core/theme/appearance.service';
import { PickOne } from '../../shared/pick-one';

/** De qué hobby (y de qué juego, en las cartas) es lo que se busca al registrar algo. */
export interface LedgerScope {
  hobby: string;
  section: string;
}

const KEY = 'hc.ledger.scope';

/** Lo que falta por elegir antes de buscar; null si ya se puede (ADR-277). */
export function scopeMissing(
  scope: LedgerScope,
  sections: HobbySections,
): 'hobby' | 'section' | null {
  if (!scope.hobby) return 'hobby';
  return sections.of(scope.hobby).length && !scope.section ? 'section' : null;
}

/** El de la pantalla de la que se viene o, si no, el último que se usó. Se llama al crear la ventana. */
export function startScope(hobby?: string): LedgerScope {
  const hobbies = inject(NavigationService).hobbies();
  const sections = inject(HobbySections);
  const last = read();
  const slug =
    hobby ||
    hobbies.find((h) => h.slug === last?.hobby)?.slug ||
    (hobbies.length === 1 ? hobbies[0].slug : '');
  const before = slug === last?.hobby ? last.section : '';
  const section =
    sections.current(slug)?.code ?? sections.of(slug).find((s) => s.code === before)?.code ?? '';
  return { hobby: slug, section };
}

/**
 * Antes de buscar, de qué hobby y de qué juego (ADR-277): el catálogo entero mezcla cartas, juegos y
 * series con el mismo nombre. Se recuerda para la siguiente vez en ese dispositivo.
 */
@Component({
  selector: 'hc-ledger-scope',
  imports: [PickOne, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <hc-pick-one
        [label]="t('hobbyFilter.hobby')"
        [emptyLabel]="t('ledger.scope.choose')"
        [choices]="hobbies()"
        [value]="scope().hobby"
        (picked)="pick($event)"
      />
      @if (sections().length) {
        <hc-pick-one
          [label]="t('hobbyFilter.section')"
          [emptyLabel]="t('ledger.scope.choose')"
          [choices]="sections()"
          [value]="scope().section"
          (picked)="set({ hobby: scope().hobby, section: $event })"
        />
      }
      @if (missing(); as m) {
        <p role="status">{{ t('ledger.scope.' + m) }}</p>
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: grid;
      gap: 8px;
      margin-bottom: 12px;
    }
    p {
      margin: 0;
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class LedgerScopePicker {
  private readonly navigation = inject(NavigationService);
  private readonly places = inject(HobbySections);
  private readonly appearance = inject(AppearanceService);
  readonly scope = model.required<LedgerScope>();
  protected readonly hobbies = computed(() =>
    this.navigation.hobbies().map((h) => ({
      code: h.slug,
      label: h.name,
      icon: h.icon,
      color: this.appearance.hobbyColor(h.slug, h.color) ?? undefined,
    })),
  );
  protected readonly sections = computed(() => this.places.of(this.scope().hobby));
  protected readonly missing = computed(() => scopeMissing(this.scope(), this.places));

  protected pick(hobby: string): void {
    this.set({ hobby, section: this.places.current(hobby)?.code ?? '' });
  }

  protected set(scope: LedgerScope): void {
    this.scope.set(scope);
    try {
      localStorage.setItem(KEY, JSON.stringify(scope));
    } catch {
      // Sin almacenamiento, solo para esta ventana
    }
  }
}

function read(): LedgerScope | null {
  try {
    return JSON.parse(localStorage.getItem(KEY) ?? 'null') as LedgerScope | null;
  } catch {
    return null;
  }
}
