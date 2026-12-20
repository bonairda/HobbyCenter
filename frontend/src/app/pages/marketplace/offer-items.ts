import { Component, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { MarketItemView } from '../../api/models/market-item-view';
import { LanguageService } from '../../core/i18n/language.service';
import { money } from './market-utils';

/**
 * Lo que entra en un trato, con su portada, qué edición es y lo que vale: con el título solo, dos
 * cartas del mismo nombre no se distinguen (ADR-193).
 */
@Component({
  selector: 'hc-offer-items',
  imports: [MatIconModule, RouterLink, TranslocoDirective],
  template: `
    <ul *transloco="let t">
      @for (i of items(); track i.id) {
        <li>
          <a [routerLink]="['/h', i.hobby, 'items', i.id]">
            @if (i.coverUrl) {
              <img [src]="i.coverUrl" alt="" loading="lazy" />
            } @else {
              <span class="none"><mat-icon aria-hidden="true">image</mat-icon></span>
            }
            <span class="text">
              <strong>{{ i.title }}</strong>
              @if (i.detail) {
                <small>{{ i.detail }}</small>
              }
              @if (i.valueCents) {
                <small>{{
                  t('market.itemWorth', { price: price(i.valueCents, i.valueCurrency ?? 'EUR') })
                }}</small>
              }
            </span>
          </a>
        </li>
      }
    </ul>
  `,
  styles: `
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
    a {
      display: flex;
      align-items: center;
      gap: 10px;
      padding: 6px 12px 6px 6px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      color: inherit;
      text-decoration: none;
      &:hover {
        background: var(--mat-sys-surface-container-low);
      }
    }
    img,
    .none {
      width: 42px;
      height: 58px;
      object-fit: contain;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface-container);
      display: grid;
      place-items: center;
    }
    .text {
      display: flex;
      flex-direction: column;
      min-width: 0;
    }
    strong {
      font: var(--mat-sys-label-large);
    }
    small {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class OfferItems {
  readonly items = input.required<MarketItemView[]>();
  private readonly language = inject(LanguageService);

  protected price(cents: number, currency: string): string {
    return money(cents, currency, this.language.current());
  }
}
