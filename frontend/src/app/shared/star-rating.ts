import { NgTemplateOutlet } from '@angular/common';
import {
  Component,
  computed,
  ElementRef,
  inject,
  input,
  model,
  output,
  Pipe,
  signal,
  PipeTransform,
  viewChild,
} from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { LanguageService } from '../core/i18n/language.service';

/** Una nota guardada (de 1 a 10) como estrellas: «4,5». */
@Pipe({ name: 'outOf5' })
export class OutOf5 implements PipeTransform {
  transform(value: number | null | undefined, lang: string, digits = 0): string {
    return ((value ?? 0) / 2).toLocaleString(lang, {
      minimumFractionDigits: digits,
      maximumFractionDigits: 1,
    });
  }
}

/** Cuántas notas hay de una a cinco estrellas; las medias cuentan en la de arriba. */
export function byStar(distribution: number[]): number[] {
  return [0, 1, 2, 3, 4].map((i) => (distribution[i * 2] ?? 0) + (distribution[i * 2 + 1] ?? 0));
}

/** La nota (de 1 a 10) de un punto de la fila de estrellas: la mitad izquierda es media. */
export function ratingAt(x: number, width: number): number {
  return Math.min(10, Math.max(1, Math.ceil((x / width) * 10)));
}

/**
 * Las notas de toda la web (ADR-302): cinco estrellas con medias. Se guardan de 1 a 10. Con
 * «pickable» se tocan o se desliza el dedo por encima, y con el teclado funcionan como una barra.
 */
@Component({
  selector: 'hc-rating',
  imports: [MatIconModule, NgTemplateOutlet, OutOf5, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @if (pickable()) {
        <span
          class="stars pick"
          #row
          (pointerdown)="start($event)"
          (pointermove)="move($event)"
          (pointerup)="end()"
          (pointercancel)="dragged.set(null)"
        >
          <ng-container [ngTemplateOutlet]="stars" />
          <input
            #slider
            type="range"
            min="0"
            max="10"
            [value]="value() ?? 0"
            [attr.aria-label]="label()"
            [attr.aria-valuetext]="
              value()
                ? t('stars.value', { value: value() | outOf5: language.current() })
                : t('stars.none')
            "
            (input)="value.set(+slider.value || null)"
          />
        </span>
      } @else {
        <span
          class="stars"
          role="img"
          [attr.aria-label]="t('stars.value', { value: value() | outOf5: language.current() })"
        >
          <ng-container [ngTemplateOutlet]="stars" />
        </span>
      }
    </ng-container>
    <ng-template #stars>
      <span class="empty" aria-hidden="true">
        @for (n of five; track n) {
          <mat-icon>star_border</mat-icon>
        }
      </span>
      <span class="full" aria-hidden="true" [style.width.%]="(shown() ?? 0) * 10">
        @for (n of five; track n) {
          <mat-icon>star</mat-icon>
        }
      </span>
    </ng-template>
  `,
  styles: `
    :host {
      display: inline-flex;
      --star: 18px;
      &.big {
        --star: 48px;
      }
      &.medium {
        --star: 32px;
      }
    }
    .stars {
      position: relative;
      display: inline-flex;
      flex: none;
      line-height: 0;
    }
    .empty,
    .full {
      display: flex;
    }
    .full {
      position: absolute;
      inset: 0 auto 0 0;
      overflow: hidden;
    }
    .stars .mat-icon {
      flex: none;
      width: var(--star);
      height: var(--star);
      margin: 0;
      color: var(--mat-sys-outline);
      font-size: var(--star);
    }
    .stars .full .mat-icon {
      color: var(--hc-star);
      font-variation-settings: 'FILL' 1;
    }
    /* De lado se elige la nota; de arriba abajo sigue moviendo la página */
    .pick {
      cursor: pointer;
      touch-action: pan-y;
      user-select: none;
      &:has(input:focus-visible) {
        outline: 2px solid var(--mat-sys-primary);
        outline-offset: 2px;
        border-radius: var(--hc-radius-sm);
      }
    }
    /* Para el teclado y el lector de pantalla */
    input {
      position: absolute;
      inset: 0;
      width: 100%;
      height: 100%;
      margin: 0;
      opacity: 0;
      pointer-events: none;
    }
  `,
})
export class StarRating {
  protected readonly language = inject(LanguageService);
  /** De 1 a 10; null si no hay. */
  readonly value = model<number | null | undefined>(null);
  readonly pickable = input(false);
  /** De qué es la nota, para quien no ve la pantalla. */
  readonly label = input('');
  /** Elegida con el dedo o el ratón; con el teclado se va pasando de una a otra. */
  readonly picked = output<number>();

  protected readonly five = [1, 2, 3, 4, 5];
  protected readonly dragged = signal<number | null>(null);
  protected readonly shown = computed(() => this.dragged() ?? this.value());
  private readonly row = viewChild<ElementRef<HTMLElement>>('row');

  protected start(e: PointerEvent): void {
    if (e.button) return;
    this.row()?.nativeElement.setPointerCapture(e.pointerId);
    this.dragged.set(this.at(e));
  }

  protected move(e: PointerEvent): void {
    if (this.dragged() !== null) this.dragged.set(this.at(e));
  }

  protected end(): void {
    const picked = this.dragged();
    if (picked === null) return;
    this.dragged.set(null);
    this.value.set(picked);
    this.picked.emit(picked);
  }

  private at(e: PointerEvent): number {
    const box = this.row()!.nativeElement.getBoundingClientRect();
    return ratingAt(e.clientX - box.left, box.width);
  }
}
