import { afterRenderEffect, Component, input, output, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { TranslocoDirective } from '@jsverse/transloco';
import { pageTop } from './page-top';

/**
 * «Anterior 2 / 5 Siguiente» (ADR-344). Al llegar la página pedida sube al principio; las que
 * llegan por otra cosa (filtros, volver atrás) no mueven nada.
 */
@Component({
  selector: 'hc-pager',
  imports: [MatButtonModule, TranslocoDirective],
  template: `
    @if (pages() > 1) {
      <ng-container *transloco="let t">
        <button mat-button type="button" [disabled]="page() === 0" (click)="go(page() - 1)">
          {{ t('community.previous') }}
        </button>
        <span>{{ page() + 1 }} / {{ pages() }}</span>
        <button
          mat-button
          type="button"
          [disabled]="page() + 1 >= pages()"
          (click)="go(page() + 1)"
        >
          {{ t('community.next') }}
        </button>
      </ng-container>
    }
  `,
  styles: `
    :host {
      display: flex;
      align-items: center;
      gap: 12px;
      margin: 16px 0;
    }
  `,
})
export class Pager {
  /** La que se está viendo, desde 0. */
  readonly page = input.required<number>();
  readonly pages = input.required<number>();
  /** Dónde empieza la lista, si no es lo principal de la página. */
  readonly section = input<HTMLElement>();
  readonly pageChange = output<number>();

  private asked: number | null = null;

  constructor() {
    afterRenderEffect(() => {
      const page = this.page();
      if (page !== this.asked) return;
      this.asked = null;
      pageTop(untracked(this.section));
    });
  }

  protected go(page: number): void {
    this.asked = page;
    this.pageChange.emit(page);
  }
}
