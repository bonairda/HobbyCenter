import { SmallImage } from './small-image';
import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { SearchHit } from '../api/models/search-hit';

/** Tipos de la búsqueda global y su icono (ADR-081). */
export const SEARCH_TYPES = ['ITEM', 'PERSON', 'SHOP', 'COMMUNITY', 'TOPIC'] as const;
export type SearchType = (typeof SEARCH_TYPES)[number];

export const SEARCH_ICONS: Record<SearchType, string> = {
  ITEM: 'category',
  PERSON: 'person',
  SHOP: 'storefront',
  COMMUNITY: 'groups',
  TOPIC: 'forum',
};

/** Un resultado de la búsqueda global: imagen o icono, título y detalle. */
@Component({
  selector: 'hc-search-hit',
  imports: [SmallImage, RouterLink, MatIconModule],
  template: `
    @let h = hit();
    <a class="hit" [routerLink]="h.route">
      <span class="thumb" [class.round]="type() === 'PERSON'" aria-hidden="true">
        @if (h.imageUrl) {
          <img [src]="h.imageUrl | smallImage" alt="" loading="lazy" />
          @if (type() === 'ITEM' && h.icon) {
            <!-- El tipo (juego, anime, película…) también con portada: mismo título, otra obra -->
            <mat-icon class="kind">{{ h.icon }}</mat-icon>
          }
        } @else {
          <mat-icon>{{ h.icon || 'search' }}</mat-icon>
        }
      </span>
      <span class="text">
        <strong>{{ h.title }}</strong>
        @if (h.subtitle) {
          <small>{{ h.subtitle }}</small>
        }
      </span>
    </a>
  `,
  styles: `
    .hit {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 8px 10px;
      border-radius: var(--hc-radius);
      color: inherit;
      text-decoration: none;
      &:hover,
      &:focus-visible {
        background: var(--mat-sys-surface-container-high);
      }
    }
    .thumb {
      position: relative;
      width: 40px;
      height: 40px;
      flex: none;
      border-radius: var(--hc-radius-sm);
      overflow: hidden;
      display: grid;
      place-items: center;
      background: var(--mat-sys-surface-container);
      color: var(--mat-sys-on-surface-variant);
      &.round {
        border-radius: 50%;
      }
      img {
        width: 100%;
        height: 100%;
        object-fit: contain;
      }
      &.round img {
        object-fit: cover;
      }
      .kind {
        position: absolute;
        right: 0;
        bottom: 0;
        width: 18px;
        height: 18px;
        font-size: 14px;
        display: grid;
        place-items: center;
        border-radius: var(--hc-radius-sm);
        background: var(--mat-sys-surface);
        color: var(--mat-sys-on-surface);
      }
    }
    .text {
      display: flex;
      flex-direction: column;
      min-width: 0;
      strong,
      small {
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
      }
      small {
        color: var(--mat-sys-on-surface-variant);
      }
    }
  `,
})
export class SearchHitRow {
  readonly hit = input.required<SearchHit>();
  readonly type = input<string>();
}
