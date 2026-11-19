import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
/** Lo mínimo para pintar la tarjeta (ItemCardView, CollectionItemRef…). */
export interface ItemCardData {
  id: string;
  title: string;
  hobby: string;
  contentTypeName?: string | null;
  contentTypeIcon?: string | null;
  coverUrl?: string | null;
  releaseDate?: string | null;
  status?: string;
}

/** Tarjeta de un item en rejillas de catálogo y búsqueda. */
@Component({
  selector: 'hc-item-card',
  imports: [RouterLink, MatCardModule, MatIconModule, TranslocoDirective],
  template: `
    @let i = item();
    <a class="link" [routerLink]="['/h', i.hobby, 'items', i.id]" *transloco="let t">
      <mat-card appearance="outlined">
        <div class="cover">
          @if (i.coverUrl) {
            <img [src]="i.coverUrl" [alt]="i.title" loading="lazy" />
          } @else {
            <mat-icon>{{ i.contentTypeIcon || 'category' }}</mat-icon>
          }
        </div>
        <mat-card-content>
          <strong class="title">{{ i.title }}</strong>
          <span class="meta">
            {{ i.contentTypeName }}
            @if (i.releaseDate) {
              · {{ i.releaseDate.substring(0, 4) }}
            }
          </span>
          @if (showStatus() && i.status && i.status !== 'PUBLISHED') {
            <span class="status" [class]="i.status">{{ t('items.status.' + i.status) }}</span>
          }
          <ng-content />
        </mat-card-content>
      </mat-card>
    </a>
  `,
  styles: `
    .link {
      text-decoration: none;
      color: inherit;
      display: block;
      height: 100%;
    }
    mat-card {
      height: 100%;
      overflow: hidden;
    }
    .cover {
      aspect-ratio: 4 / 3;
      background: var(--mat-sys-surface-container);
      display: flex;
      align-items: center;
      justify-content: center;
      img {
        width: 100%;
        height: 100%;
        object-fit: cover;
      }
      mat-icon {
        font-size: 48px;
        width: 48px;
        height: 48px;
        color: var(--mat-sys-outline);
      }
    }
    mat-card-content {
      display: flex;
      flex-direction: column;
      gap: 2px;
      padding-top: 12px;
    }
    .title {
      font: var(--mat-sys-title-small);
    }
    .meta {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .status {
      font: var(--mat-sys-label-small);
      margin-top: 4px;
      align-self: flex-start;
      padding: 2px 8px;
      border-radius: 8px;
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
    .status.REJECTED {
      background: var(--mat-sys-error-container);
      color: var(--mat-sys-on-error-container);
    }
  `,
})
export class ItemCard {
  readonly item = input.required<ItemCardData>();
  readonly showStatus = input(false);
}
