import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listMyItems } from '../../api/fn/collection-controller/list-my-items';
import { getActiveHobby } from '../../api/fn/public-config-controller/get-active-hobby';
import { CollectionItemRef } from '../../api/models/collection-item-ref';
import { NavigationService } from '../../core/navigation/navigation.service';
import { HobbyChips, hobbyFilter, HobbyTally } from '../../shared/hobby-filter';
import { CoverPlaceholder } from '../../shared/cover-placeholder';
import { EmptyState, SkeletonGrid } from '../../shared/states';

const SIZE = 48;

/** Qué vender (ADR-180): lo que hay en mi colección y se puede anunciar, con un buscador. */
@Component({
  selector: 'hc-sell-pick',
  imports: [
    CoverPlaceholder,
    HobbyChips,
    EmptyState,
    SkeletonGrid,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (!limit()) {
        <p class="lead">{{ t('market.pickItem') }}</p>
        <hc-hobby-chips [filter]="filter" />
        <mat-form-field subscriptSizing="dynamic" class="hc-search">
          <mat-label>{{ t('market.pickSearch') }}</mat-label>
          <mat-icon matPrefix>search</mat-icon>
          <input matInput name="q" [ngModel]="q()" (ngModelChange)="search($event)" />
        </mat-form-field>
      } @else if (items()?.length) {
        <h2>{{ t('market.couldSell') }}</h2>
      }
      @if (items(); as list) {
        <ul class="grid">
          @for (i of list; track i.id) {
            <li>
              <a
                class="hc-rise"
                routerLink="/marketplace/sell"
                [queryParams]="{ item: i.id }"
                queryParamsHandling="merge"
              >
                <span class="cover">
                  @if (i.coverUrl) {
                    <img [src]="i.coverUrl" alt="" loading="lazy" />
                  } @else {
                    <hc-cover-placeholder [title]="i.title" [hobby]="i.hobby" />
                  }
                </span>
                <span class="title">{{ i.title }}</span>
              </a>
            </li>
          }
        </ul>
        @if (limit()) {
          @if (list.length) {
            <a mat-button routerLink="/marketplace/sell" [queryParams]="{ hobby: hobby() }">{{
              t('market.couldSellAll')
            }}</a>
          }
        } @else if (!list.length) {
          <hc-empty-state
            icon="inventory_2"
            [title]="t(q() ? 'community.noResults' : 'market.pickEmpty')"
          >
            @if (!q()) {
              <a mat-flat-button routerLink="/explore">{{ t('dashboard.widget.explore') }}</a>
            }
          </hc-empty-state>
        } @else if (more()) {
          <p class="more">{{ t('market.pickMore') }}</p>
        }
      } @else if (!limit()) {
        <hc-skeleton-grid [count]="8" />
      }
    </ng-container>
  `,
  styles: `
    .lead,
    .more {
      color: var(--mat-sys-on-surface-variant);
    }
    mat-form-field {
      width: min(480px, 100%);
    }
    h2 {
      font: var(--mat-sys-title-large);
      margin: 8px 0 0;
    }
    .grid {
      list-style: none;
      margin: 16px 0;
      padding: 0;
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(140px, 44%), 1fr));
      gap: 16px;
    }
    a[routerLink].hc-rise,
    li a {
      display: flex;
      flex-direction: column;
      gap: 8px;
      color: inherit;
      text-decoration: none;
    }
    .cover {
      position: relative;
      display: block;
      aspect-ratio: 3 / 4;
      overflow: hidden;
      border-radius: var(--hc-radius);
      border: 1px solid var(--mat-sys-outline-variant);
      background: var(--mat-sys-surface-container);
      img {
        width: 100%;
        height: 100%;
        object-fit: contain;
      }
    }
    li a:hover .cover {
      box-shadow: var(--mat-sys-level2);
    }
    .title {
      font: var(--mat-sys-title-small);
      overflow: hidden;
      display: -webkit-box;
      -webkit-line-clamp: 2;
      -webkit-box-orient: vertical;
    }
  `,
})
export class SellPick {
  private readonly api = inject(Api);
  protected readonly q = signal('');
  protected readonly items = signal<CollectionItemRef[] | null>(null);
  protected readonly more = signal(false);
  private readonly sellable = new Map<string, Promise<Set<string>>>();
  private timer: ReturnType<typeof setTimeout> | undefined;

  /** Unas pocas sugerencias de un hobby, sin buscador (el mercado vacío, ADR-257). */
  readonly limit = input<number>();
  readonly hobby = input<string>();
  private readonly navigation = inject(NavigationService);
  private readonly counts = signal<HobbyTally[] | null>(null);
  /** Un hobby cada vez, como en el resto (ADR-192). */
  protected readonly filter = hobbyFilter({ remember: 'mine', counts: this.counts });

  constructor() {
    effect(() => {
      if (this.navigation.loaded() && !untracked(this.limit)) untracked(() => void this.tally());
    });
    effect(() => {
      const ready = this.limit() ? !!this.hobby() : this.filter.ready();
      this.filter.hobby();
      if (ready) untracked(() => void this.load());
    });
  }

  /** Cuánto tengo de cada hobby con mercado. */
  private async tally(): Promise<void> {
    const hobbies = this.navigation
      .nav()
      .hobbies.map((h) => h.slug)
      .filter((h) => this.navigation.hobbyHas(h, '/marketplace'));
    this.counts.set(
      await Promise.all(
        hobbies.map((hobby) =>
          this.api
            .invoke(listMyItems, { hobby, inCollection: true, size: 1 })
            .then((p) => ({ hobby, count: p.totalElements }))
            .catch(() => ({ hobby, count: 0 })),
        ),
      ),
    );
  }

  protected search(value: string): void {
    this.q.set(value);
    clearTimeout(this.timer);
    this.timer = setTimeout(() => void this.load(), 250);
  }

  private async load(): Promise<void> {
    const q = this.q().trim();
    const hobby = (this.limit() ? this.hobby() : this.filter.hobby()) ?? undefined;
    const fresh = () =>
      q === this.q().trim() &&
      hobby === ((this.limit() ? this.hobby() : this.filter.hobby()) ?? undefined);
    if (!hobby) return this.items.set([]);
    try {
      const page = await this.api.invoke(listMyItems, {
        hobby,
        inCollection: true,
        q: q || undefined,
        size: SIZE,
      });
      const refs = page.content.map((u) => u.item).filter((i) => !!i);
      const ok = await Promise.all(
        refs.map(async (i) => (await this.types(i.hobby)).has(i.contentType)),
      );
      if (!fresh()) return;
      this.items.set(refs.filter((_, n) => ok[n]).slice(0, this.limit() ?? SIZE));
      this.more.set(page.totalElements > page.content.length);
    } catch {
      this.items.set([]);
    }
  }

  /** Tipos de ese hobby que se pueden anunciar (ADR-069); ninguno si no tiene mercado. */
  private types(hobby: string): Promise<Set<string>> {
    let types = this.sellable.get(hobby);
    if (!types) {
      types = this.api
        .invoke(getActiveHobby, { slug: hobby })
        .then((h) =>
          h.hobby.modules.includes('MARKETPLACE')
            ? new Set(h.contentTypes.filter((c) => c.sellable).map((c) => c.code))
            : new Set<string>(),
        )
        .catch(() => new Set<string>());
      this.sellable.set(hobby, types);
    }
    return types;
  }
}
