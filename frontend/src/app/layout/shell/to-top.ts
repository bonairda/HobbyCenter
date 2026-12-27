import { Component, DestroyRef, effect, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';

/** «Subir arriba»: aparece en las pantallas largas, tras bajar un par de pantallas (ADR-192). */
@Component({
  selector: 'hc-to-top',
  imports: [MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    @if (shown()) {
      <button
        *transloco="let t"
        mat-mini-fab
        type="button"
        (click)="up()"
        [attr.aria-label]="t('common.toTop')"
      >
        <mat-icon>arrow_upward</mat-icon>
      </button>
    }
  `,
  styles: `
    button {
      position: fixed;
      right: 16px;
      /* Por encima de la barra de abajo y de las de guardar o seleccionar */
      bottom: calc(var(--hc-bottom-dock, 0px) + 76px);
      z-index: 2;
    }
  `,
})
export class ToTop {
  readonly scroller = input.required<HTMLElement>();
  protected readonly shown = signal(false);

  constructor() {
    const check = () => {
      const e = this.scroller();
      this.shown.set(e.scrollTop > e.clientHeight * 2);
    };
    let current: HTMLElement | undefined;
    const stop = () => current?.removeEventListener('scroll', check);
    effect(() => {
      const next = this.scroller();
      stop();
      current = next;
      next.addEventListener('scroll', check, { passive: true });
      // Se carga tarde: puede que ya se haya bajado
      check();
    });
    inject(DestroyRef).onDestroy(stop);
  }

  protected up(): void {
    const calm = matchMedia('(prefers-reduced-motion: reduce)').matches;
    this.scroller().scrollTo({ top: 0, behavior: calm ? 'auto' : 'smooth' });
  }
}
