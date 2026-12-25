import { Component, computed, inject, input } from '@angular/core';
import { CurrencyPipe } from '@angular/common';
import { Router, RouterLink } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { LinkCardView } from '../api/models/link-card-view';
import { LanguageService } from '../core/i18n/language.service';
import { LINK_ICONS } from '../core/links/link-cards.service';
import { SmallImage } from './small-image';

/** Un enlace a algo de la app, con su imagen y su título (ADR-315). */
@Component({
  selector: 'hc-link-card',
  imports: [CurrencyPipe, RouterLink, MatIconModule, TranslocoDirective, SmallImage],
  template: `
    <a [routerLink]="tree()" *transloco="let t">
      <span class="pic" [class.round]="link().card.kind === 'PERSON'" aria-hidden="true">
        @if (link().card.imageUrl; as url) {
          <img [src]="url | smallImage" alt="" />
        } @else {
          <mat-icon>{{ icon() }}</mat-icon>
        }
      </span>
      <span class="what">
        <small>{{ t('links.kinds.' + link().card.kind) }}</small>
        <strong>{{ link().card.title }}</strong>
        @if (link().card.priceCents; as cents) {
          <span>{{
            cents / 100 | currency: link().card.currency : 'symbol' : undefined : lang.current()
          }}</span>
        } @else if (link().card.subtitle; as text) {
          <span>{{ text }}</span>
        }
      </span>
    </a>
  `,
  styles: `
    :host {
      display: block;
    }
    a {
      display: flex;
      align-items: center;
      gap: 12px;
      width: 260px;
      max-width: 100%;
      box-sizing: border-box;
      padding: 8px;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface);
      color: var(--mat-sys-on-surface);
      text-decoration: none;
    }
    a:hover strong {
      text-decoration: underline;
    }
    .pic {
      flex: none;
      width: 48px;
      height: 56px;
      display: grid;
      place-items: center;
      overflow: hidden;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface-container-high);
    }
    .pic.round {
      height: 48px;
      border-radius: 50%;
    }
    img {
      width: 100%;
      height: 100%;
      object-fit: contain;
    }
    .round img {
      object-fit: cover;
    }
    .what {
      min-width: 0;
      display: flex;
      flex-direction: column;
      font-size: 0.88rem;
      line-height: 1.35;
    }
    small {
      color: var(--mat-sys-on-surface-variant);
    }
    strong {
      display: -webkit-box;
      -webkit-box-orient: vertical;
      -webkit-line-clamp: 2;
      overflow: hidden;
      overflow-wrap: anywhere;
    }
  `,
})
export class LinkCard {
  private readonly router = inject(Router);
  protected readonly lang = inject(LanguageService);
  readonly link = input.required<LinkCardView>();
  protected readonly icon = computed(() => LINK_ICONS[this.link().card.kind] ?? 'link');
  protected readonly tree = computed(() => this.router.parseUrl(this.link().route));
}
