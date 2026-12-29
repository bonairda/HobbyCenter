import { Component, inject, input, output } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { LanguageService } from '../../core/i18n/language.service';
import { ImageViewerService } from '../image-viewer';
import { money } from '../money';
import { ScanCard } from './card-scans.service';

/** Las cartas que puede ser una escaneada, con lo que las distingue: se toca la buena (ADR-361). */
@Component({
  selector: 'hc-card-options',
  imports: [MatIconModule, TranslocoDirective],
  template: `
    <ul *transloco="let t">
      @for (c of cards(); track c.id) {
        <li [class.on]="c.id === picked()">
          <button
            type="button"
            class="card"
            [disabled]="disabled()"
            [attr.aria-pressed]="picked() === undefined ? null : c.id === picked()"
            (click)="choose.emit(c)"
          >
            @if (c.coverUrl) {
              <img [src]="c.coverUrl" alt="" loading="lazy" />
            } @else {
              <span class="nocover"><mat-icon>style</mat-icon></span>
            }
            <strong>{{ c.title }}</strong>
            <span>{{ c.detail }}</span>
            @if (c.rarity) {
              <span>{{ c.rarity }}</span>
            }
            @if (c.cardType) {
              <span>{{ c.cardType }}</span>
            }
            @if (c.artist) {
              <span class="artist"><mat-icon inline>brush</mat-icon>{{ c.artist }}</span>
            }
            @if (c.market?.amountCents; as cents) {
              <b>{{ price(cents, c.market?.currency) }}</b>
            }
          </button>
          @if (c.coverUrl; as url) {
            <button
              type="button"
              class="zoom"
              [attr.aria-label]="t('scan.zoom', { title: c.title })"
              (click)="viewer.open([url], url, c.title)"
            >
              <mat-icon>zoom_in</mat-icon>
            </button>
          }
        </li>
      }
    </ul>
  `,
  styles: `
    ul {
      list-style: none;
      margin: 0;
      padding: 4px 0;
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(132px, 45%), 1fr));
      gap: 12px;
    }
    li {
      position: relative;
      max-width: 200px;
    }
    .card {
      display: flex;
      flex-direction: column;
      gap: 2px;
      box-sizing: border-box;
      width: 100%;
      height: 100%;
      padding: 8px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      color: inherit;
      font: var(--mat-sys-body-small);
      text-align: start;
      overflow-wrap: anywhere;
      cursor: pointer;
      &:hover,
      &:focus-visible {
        border-color: var(--mat-sys-primary);
      }
      span {
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .on .card {
      border-color: var(--mat-sys-primary);
      box-shadow: inset 0 0 0 1px var(--mat-sys-primary);
    }
    img,
    .nocover {
      width: 100%;
      aspect-ratio: 63 / 88;
      margin-bottom: 4px;
      object-fit: contain;
      border-radius: var(--hc-radius-sm);
    }
    .nocover {
      display: grid;
      place-items: center;
      background: var(--mat-sys-surface-container-high);
    }
    strong {
      font: var(--mat-sys-title-small);
    }
    b {
      margin-top: auto;
      font: var(--mat-sys-title-small);
    }
    .zoom {
      position: absolute;
      top: 12px;
      right: 12px;
      display: grid;
      place-items: center;
      width: 36px;
      height: 36px;
      padding: 0;
      border: 0;
      border-radius: 50%;
      background: rgb(0 0 0 / 65%);
      color: #fff;
      cursor: pointer;
    }
  `,
})
export class CardOptions {
  readonly cards = input.required<ScanCard[]>();
  /** La elegida, donde se puede cambiar de una a otra. */
  readonly picked = input<string | null>();
  readonly disabled = input(false);
  readonly choose = output<ScanCard>();
  protected readonly viewer = inject(ImageViewerService);
  private readonly lang = inject(LanguageService).current;

  protected price(cents: number, currency = 'EUR'): string {
    return money(cents, currency, this.lang());
  }
}
