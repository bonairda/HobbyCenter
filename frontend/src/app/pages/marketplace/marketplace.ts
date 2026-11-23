import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { searchListings } from '../../api/functions';
import { PageResponseListingSummaryView } from '../../api/models/page-response-listing-summary-view';
import { AuthService } from '../../core/auth/auth.service';
import { LanguageService } from '../../core/i18n/language.service';
import { money, rating } from './market-utils';

const PAGE = 24;

/**
 * Mercado (/marketplace y /h/:hobby/marketplace, ADR-053): anuncios activos con búsqueda
 * y filtro de venta o intercambio. ?item= y ?seller= filtran por item o vendedor.
 */
@Component({
  selector: 'hc-marketplace',
  imports: [FormsModule, RouterLink, MatButtonModule, MatButtonToggleModule, MatFormFieldModule, MatIconModule, MatInputModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <header class="head">
        <div>
          <h1 class="page-title">{{ t('market.title') }}</h1>
          <p class="muted">{{ t('market.lead') }}</p>
        </div>
        @if (auth.isAuthenticated()) {
          <div class="actions">
            <a mat-stroked-button routerLink="/marketplace/me"><mat-icon>sell</mat-icon>{{ t('market.mine') }}</a>
          </div>
        }
      </header>
      @if (seller()) {
        <p class="notice info">{{ t('market.bySeller', { username: seller() }) }} · <a routerLink="/marketplace">{{ t('market.clearFilter') }}</a></p>
      }
      @if (item()) {
        <p class="notice info">{{ t('market.byItem') }} · <a routerLink="/marketplace">{{ t('market.clearFilter') }}</a></p>
      }
      <form class="filters" (submit)="$event.preventDefault(); load(0)">
        <mat-form-field subscriptSizing="dynamic" class="grow">
          <mat-label>{{ t('market.search') }}</mat-label>
          <input matInput name="q" [(ngModel)]="q" />
          <mat-icon matSuffix>search</mat-icon>
        </mat-form-field>
        <mat-button-toggle-group name="type" [(ngModel)]="type" (change)="load(0)" [attr.aria-label]="t('market.type')">
          <mat-button-toggle value="">{{ t('market.all') }}</mat-button-toggle>
          <mat-button-toggle value="SALE">{{ t('market.types.SALE') }}</mat-button-toggle>
          <mat-button-toggle value="TRADE">{{ t('market.types.TRADE') }}</mat-button-toggle>
        </mat-button-toggle-group>
      </form>

      @if (data(); as d) {
        <div class="grid">
          @for (l of d.content; track l.id) {
            <a class="card" [routerLink]="['/marketplace', l.id]">
              @if (l.photoUrl) {
                <img [src]="l.photoUrl" alt="" loading="lazy" />
              } @else {
                <span class="nophoto"><mat-icon>image</mat-icon></span>
              }
              <div class="body">
                <strong class="title">{{ l.item.title }}</strong>
                <span class="price">
                  @if (l.priceCents !== null && l.priceCents !== undefined) {
                    {{ price(l.priceCents, l.currency) }}
                  }
                  @if (l.type !== 'SALE') {
                    <span class="chip"><mat-icon inline>swap_horiz</mat-icon>{{ t('market.types.TRADE') }}</span>
                  }
                </span>
                <span class="muted small">
                  @if (l.condition) {
                    {{ t('market.conditions.' + l.condition) }} ·
                  }
                  {{ l.location || t('market.noLocation') }}
                </span>
                <span class="muted small">&#64;{{ l.seller.username }} {{ stars(l.seller.rating, l.seller.ratingCount) }}</span>
              </div>
            </a>
          } @empty {
            <p class="muted">{{ t('market.empty') }}</p>
          }
        </div>
        @if (d.totalPages > 1) {
          <div class="pager">
            <button mat-button [disabled]="d.page === 0" (click)="load(d.page - 1)">{{ t('community.previous') }}</button>
            <span>{{ d.page + 1 }} / {{ d.totalPages }}</span>
            <button mat-button [disabled]="d.page + 1 >= d.totalPages" (click)="load(d.page + 1)">{{ t('community.next') }}</button>
          </div>
        }
      }
      <p class="muted small disclaimer"><mat-icon inline>info</mat-icon> {{ t('market.disclaimer') }}</p>
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      gap: 12px;
      flex-wrap: wrap;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .filters {
      display: flex;
      flex-wrap: wrap;
      gap: 12px;
      align-items: center;
      margin: 12px 0 16px;
    }
    .grow {
      flex: 1 1 240px;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
      gap: 16px;
    }
    .card {
      display: flex;
      flex-direction: column;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: 16px;
      overflow: hidden;
      color: inherit;
      text-decoration: none;
      img,
      .nophoto {
        width: 100%;
        aspect-ratio: 4 / 3;
        object-fit: cover;
        background: var(--mat-sys-surface-container);
        display: grid;
        place-items: center;
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .body {
      display: flex;
      flex-direction: column;
      gap: 2px;
      padding: 10px 12px 12px;
    }
    .title {
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .price {
      font: var(--mat-sys-title-medium);
      display: flex;
      gap: 8px;
      align-items: center;
      flex-wrap: wrap;
    }
    .chip {
      font: var(--mat-sys-label-small);
      padding: 2px 8px;
      border-radius: 8px;
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
    .pager {
      display: flex;
      align-items: center;
      gap: 12px;
      margin: 16px 0;
    }
    .disclaimer {
      margin-top: 24px;
    }
  `,
})
export class Marketplace {
  private readonly api = inject(Api);
  protected readonly auth = inject(AuthService);
  private readonly language = inject(LanguageService);
  readonly hobby = input<string>();
  readonly item = input<string>();
  readonly seller = input<string>();
  protected readonly data = signal<PageResponseListingSummaryView | null>(null);
  protected q = '';
  protected type = '';

  constructor() {
    effect(() => {
      this.hobby();
      this.item();
      this.seller();
      untracked(() => this.load(0));
    });
  }

  protected load(page: number): void {
    this.api
      .invoke(searchListings, {
        hobby: this.hobby() || undefined,
        item: this.item() || undefined,
        seller: this.seller() || undefined,
        type: this.type || undefined,
        q: this.q.trim() || undefined,
        page,
        size: PAGE,
      })
      .then((d) => this.data.set(d))
      .catch(() => this.data.set({ content: [], page: 0, size: PAGE, totalElements: 0, totalPages: 0 }));
  }

  protected price(cents: number, currency: string): string {
    return money(cents, currency, this.language.current());
  }

  protected stars(value: number | null | undefined, count: number): string {
    return rating(value, count, this.language.current());
  }
}
