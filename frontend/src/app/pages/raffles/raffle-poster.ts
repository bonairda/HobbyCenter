import { Component, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';

/** Un sorteo como se enseña: imagen, título y texto. Lo usan la ventana, la página y la vista previa. */
@Component({
  selector: 'hc-raffle-poster',
  imports: [MatIconModule],
  template: `
    @if (image(); as url) {
      <img [src]="url" alt="" />
    } @else {
      <div class="none"><mat-icon aria-hidden="true">redeem</mat-icon></div>
    }
    <h2 [id]="titleId()">{{ title() }}</h2>
    @if (text()) {
      <p>{{ text() }}</p>
    }
  `,
  styles: `
    :host {
      display: block;
    }
    img {
      display: block;
      width: 100%;
      max-height: min(46vh, 420px);
      object-fit: contain;
      background: var(--mat-sys-surface-container-high);
    }
    .none {
      display: grid;
      place-items: center;
      height: 140px;
      background: linear-gradient(
        135deg,
        var(--mat-sys-primary-container),
        var(--mat-sys-tertiary-container)
      );
      color: var(--mat-sys-on-primary-container);
      mat-icon {
        width: 56px;
        height: 56px;
        font-size: 56px;
      }
    }
    h2 {
      margin: 16px 20px 0;
      font: var(--mat-sys-headline-small);
      overflow-wrap: anywhere;
    }
    p {
      margin: 8px 20px 0;
      white-space: pre-line;
      overflow-wrap: anywhere;
    }
  `,
})
export class RafflePoster {
  readonly title = input.required<string>();
  readonly text = input('');
  readonly image = input<string | null | undefined>();
  readonly titleId = input<string | null>(null);
}
