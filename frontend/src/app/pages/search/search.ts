import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { searchItems } from '../../api/functions';
import { ItemCardView } from '../../api/models/item-card-view';
import { LanguageService } from '../../core/i18n/language.service';
import { ItemCard } from '../../shared/item-card';

/** Búsqueda global de items de todos los hobbies (/search?q=). */
import { SkeletonGrid, EmptyState } from '../../shared/states';
@Component({
  selector: 'hc-search',
  imports: [
    SkeletonGrid,
    EmptyState,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
    ItemCard,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('search.title') }}</h1>
      <form (submit)="$event.preventDefault(); submit(box.value)">
        <mat-form-field class="hc-search box">
          <mat-label>{{ t('search.placeholder') }}</mat-label>
          <mat-icon matPrefix>search</mat-icon>
          <input #box matInput [value]="q() ?? ''" autofocus />
        </mat-form-field>
      </form>
      @if (loading() && items().length === 0) {
        <hc-skeleton-grid [count]="8" />
      }
      @if (q() && !loading()) {
        @if (total() === 0) {
          <hc-empty-state
            icon="search_off"
            [title]="t('search.emptyTitle', { q: q() })"
            [text]="t('search.emptyText')"
          />
        } @else {
          <p class="count">{{ t('catalog.count', { count: total() }) }}</p>
        }
      }
      <div class="grid">
        @for (item of items(); track item.id) {
          <hc-item-card [item]="item" />
        }
      </div>
      @if (items().length < total()) {
        <div class="more">
          <button mat-stroked-button (click)="fetch(true)" [disabled]="loading()">
            {{ t('catalog.more') }}
          </button>
        </div>
      }
    </ng-container>
  `,
  styles: `
    .box {
      width: 100%;
      max-width: 560px;
    }
    .count {
      color: var(--mat-sys-on-surface-variant);
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(180px, 1fr));
      gap: 16px;
    }
    .more {
      display: flex;
      justify-content: center;
      margin: 24px 0;
    }
  `,
})
export class Search {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly language = inject(LanguageService);
  readonly q = input<string | undefined>();
  protected readonly items = signal<ItemCardView[]>([]);
  protected readonly total = signal(0);
  protected readonly loading = signal(false);
  private page = 0;

  constructor() {
    effect(() => {
      this.q();
      this.language.current();
      untracked(() => this.fetch(false));
    });
  }

  protected submit(value: string): void {
    this.router.navigate(['/search'], { queryParams: { q: value.trim() || null } });
  }

  protected fetch(append: boolean): void {
    const q = this.q()?.trim();
    if (!q) {
      this.items.set([]);
      this.total.set(0);
      return;
    }
    this.page = append ? this.page + 1 : 0;
    this.loading.set(true);
    this.api
      .invoke(searchItems, { q, page: this.page, size: 24 })
      .then((page) => {
        this.items.set(append ? [...this.items(), ...page.content] : page.content);
        this.total.set(page.totalElements);
      })
      .catch(() => this.items.set([]))
      .finally(() => this.loading.set(false));
  }
}
