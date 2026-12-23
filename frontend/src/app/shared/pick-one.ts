import {
  afterNextRender,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  Injector,
  input,
  output,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatChipListbox, MatChipListboxChange, MatChipsModule } from '@angular/material/chips';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { onPhone } from './screen';

export interface Choice {
  code: string;
  label: string;
  icon?: string;
  color?: string;
  /** Cuántos hay; null o nada, no se cuenta. */
  count?: number | null;
}

/** Ancho aproximado de los chips: si caben en una fila del móvil, no se recogen. */
function rowWidth(choices: Choice[]): number {
  return choices.reduce(
    (w, c) => w + 34 + (c.icon ? 24 : 0) + (c.label.length + (c.count != null ? 4 : 0)) * 7.5,
    0,
  );
}

/**
 * Elegir uno de varios (un hobby, un juego, un tipo): chips en el ordenador y, en el móvil, si no
 * caben en una fila, un solo botón que abre la lista (ADR-257). Siempre hay uno elegido: volver a
 * pulsarlo no lo quita.
 */
@Component({
  selector: 'hc-pick-one',
  imports: [MatButtonModule, MatChipsModule, MatIconModule, MatMenuModule],
  template: `
    @if (folded()) {
      <button
        mat-stroked-button
        type="button"
        class="picker"
        [matMenuTriggerFor]="menu"
        [attr.aria-label]="label() + ': ' + (current()?.label || emptyLabel())"
      >
        @if (current()?.icon; as icon) {
          <mat-icon [style.color]="current()?.color">{{ icon }}</mat-icon>
        }
        <span class="now">
          @if (!current()?.icon) {
            <small>{{ label() }}:</small>
          }
          {{ current()?.label || emptyLabel() }}
        </span>
        <mat-icon iconPositionEnd aria-hidden="true">expand_more</mat-icon>
      </button>
      <mat-menu #menu="matMenu">
        @for (c of choices(); track c.code) {
          <button
            mat-menu-item
            role="menuitemradio"
            [attr.aria-checked]="c.code === value()"
            (click)="c.code !== value() && picked.emit(c.code)"
          >
            <mat-icon [style.color]="c.code === value() ? null : c.color">{{
              c.code === value() ? 'check' : c.icon || ''
            }}</mat-icon>
            <span
              >{{ c.label || emptyLabel() }}
              @if (c.count != null) {
                <span class="n">{{ c.count }}</span>
              }
            </span>
          </button>
        }
      </mat-menu>
    } @else {
      <mat-chip-listbox
        #box
        class="hc-scroll-chips"
        [attr.aria-label]="label()"
        [value]="value()"
        (change)="choose($event, box)"
        hideSingleSelectionIndicator
      >
        @for (c of choices(); track c.code) {
          <mat-chip-option [value]="c.code">
            @if (c.icon) {
              <mat-icon matChipAvatar [style.color]="c.color">{{ c.icon }}</mat-icon>
            }
            {{ c.label || emptyLabel() }}
            @if (c.count != null) {
              <span class="n">{{ c.count }}</span>
            }
          </mat-chip-option>
        }
      </mat-chip-listbox>
    }
  `,
  styles: `
    :host {
      display: block;
      min-width: 0;
      max-width: 100%;
    }
    .picker {
      max-width: 100%;
    }
    .now {
      min-width: 0;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
      small {
        font: inherit;
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .n {
      margin-left: 4px;
      font-variant-numeric: tabular-nums;
    }
  `,
})
export class PickOne {
  readonly label = input.required<string>();
  readonly choices = input.required<Choice[]>();
  readonly value = input<string | null>();
  /** Nombre de la opción que no trae el suyo. */
  readonly emptyLabel = input('');
  readonly picked = output<string>();
  private readonly phone = onPhone();
  protected readonly folded = computed(() => this.phone() && rowWidth(this.choices()) > 340);
  protected readonly current = computed(() => this.choices().find((c) => c.code === this.value()));

  constructor() {
    const host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
    const injector = inject(Injector);
    // Con muchas opciones la caja de chips se desplaza hacia abajo: la elegida, a la vista
    effect(() => {
      this.value();
      this.choices();
      afterNextRender(
        () =>
          host.querySelectorAll<HTMLElement>('.mat-mdc-chip-selected').forEach((chip) => {
            const row = chip.parentElement!;
            const y = chip.offsetTop - row.offsetTop;
            if (y < row.scrollTop || y + chip.offsetHeight > row.scrollTop + row.clientHeight)
              row.scrollTop = y - 8;
          }),
        { injector },
      );
    });
  }

  protected choose(e: MatChipListboxChange, box: MatChipListbox): void {
    const now = this.value() ?? '';
    // Volver a pulsar el elegido lo quita: se vuelve a poner
    if (e.value == null) queueMicrotask(() => (box.value = now));
    else if (e.value !== now) this.picked.emit(e.value);
  }
}
