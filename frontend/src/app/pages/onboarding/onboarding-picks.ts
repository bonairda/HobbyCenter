import { Component, effect, inject, input, output, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listPopularItems } from '../../api/fn/collection-controller/list-popular-items';
import { saveMyItem } from '../../api/fn/collection-controller/save-my-item';
import { searchItems } from '../../api/fn/items-controller/search-items';
import { MyItems } from '../../core/collection/my-items.service';
import { problemKey } from '../../core/errors/problem';
import { SkeletonGrid } from '../../shared/states';

interface Pick {
  id: string;
  title: string;
  coverUrl?: string | null;
  contentTypeName?: string | null;
}

/**
 * «¿Tienes alguno de estos?» (onboarding, ADR-081): los items más coleccionados de un hobby
 * (o, si aún no hay datos, los más populares del catálogo) para marcarlos de un toque.
 */
@Component({
  selector: 'hc-onboarding-picks',
  imports: [MatButtonModule, MatIconModule, MatTooltipModule, TranslocoDirective, SkeletonGrid],
  template: `
    <ng-container *transloco="let t">
      <h3>{{ name() }}</h3>
      @if (loading()) {
        <hc-skeleton-grid [count]="6" />
      } @else if (picks().length) {
        <div class="grid">
          @for (p of picks(); track p.id) {
            @let state = marked()[p.id];
            <div class="pick" [class.on]="!!state">
              <span class="cover">
                @if (p.coverUrl) {
                  <img [src]="p.coverUrl" alt="" loading="lazy" />
                } @else {
                  <mat-icon>category</mat-icon>
                }
                @if (state) {
                  <span class="badge"
                    ><mat-icon>{{ state === 'have' ? 'check' : 'favorite' }}</mat-icon></span
                  >
                }
              </span>
              <strong class="title">{{ p.title }}</strong>
              <div class="actions">
                <button
                  mat-icon-button
                  [class.active]="state === 'have'"
                  (click)="mark(p, 'have')"
                  [attr.aria-pressed]="state === 'have'"
                  [attr.aria-label]="t('onboarding.haveItem', { title: p.title })"
                  [matTooltip]="t('onboarding.have')"
                >
                  <mat-icon>inventory_2</mat-icon>
                </button>
                <button
                  mat-icon-button
                  [class.active]="state === 'want'"
                  (click)="mark(p, 'want')"
                  [attr.aria-pressed]="state === 'want'"
                  [attr.aria-label]="t('onboarding.wantItem', { title: p.title })"
                  [matTooltip]="t('onboarding.want')"
                >
                  <mat-icon>{{ state === 'want' ? 'favorite' : 'favorite_border' }}</mat-icon>
                </button>
              </div>
            </div>
          }
        </div>
      } @else {
        <p class="muted">{{ t('onboarding.noPicks') }}</p>
      }
    </ng-container>
  `,
  styles: `
    h3 {
      font: var(--mat-sys-title-medium);
      margin: 16px 0 8px;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(140px, 1fr));
      gap: 12px;
    }
    @media (max-width: 599px) {
      .grid {
        grid-template-columns: repeat(3, 1fr);
        gap: 8px;
      }
    }
    .pick {
      display: flex;
      flex-direction: column;
      gap: 6px;
      padding: 8px;
      border-radius: var(--hc-radius);
      border: 1px solid var(--mat-sys-outline-variant);
      &.on {
        border-color: var(--mat-sys-primary);
        background: var(--mat-sys-surface-container-low);
      }
    }
    .cover {
      position: relative;
      aspect-ratio: 3 / 4;
      border-radius: var(--hc-radius-sm);
      overflow: hidden;
      display: grid;
      place-items: center;
      background: var(--mat-sys-surface-container);
      img {
        width: 100%;
        height: 100%;
        object-fit: contain;
      }
    }
    .badge {
      position: absolute;
      top: 6px;
      right: 6px;
      width: 26px;
      height: 26px;
      border-radius: 50%;
      display: grid;
      place-items: center;
      background: var(--mat-sys-primary);
      color: var(--mat-sys-on-primary);
      mat-icon {
        font-size: 16px;
        width: 16px;
        height: 16px;
      }
    }
    .title {
      font: var(--mat-sys-label-large);
      display: -webkit-box;
      -webkit-line-clamp: 2;
      -webkit-box-orient: vertical;
      overflow: hidden;
    }
    .actions {
      display: flex;
      justify-content: center;
      gap: 8px;
      @media (max-width: 599px) {
        gap: 0;
      }
      .active {
        background: var(--mat-sys-primary-container);
        color: var(--mat-sys-on-primary-container);
      }
    }
  `,
})
export class OnboardingPicks {
  readonly slug = input.required<string>();
  readonly name = input<string>();
  /** Avisa de cada item marcado (para contar cuántos lleva). */
  readonly added = output<void>();
  private readonly api = inject(Api);
  private readonly mine = inject(MyItems);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly picks = signal<Pick[]>([]);
  protected readonly loading = signal(true);
  protected readonly marked = signal<Record<string, 'have' | 'want'>>({});

  constructor() {
    effect(() => {
      const hobby = this.slug();
      untracked(() => this.load(hobby));
    });
  }

  private async load(hobby: string): Promise<void> {
    this.loading.set(true);
    let picks: Pick[] = [];
    try {
      picks = await this.api.invoke(listPopularItems, { hobby, limit: 12 });
    } catch {
      picks = [];
    }
    if (picks.length < 6) {
      // Aún sin datos de uso: se completa con lo más popular del catálogo
      try {
        const page = await this.api.invoke(searchItems, { hobby, size: 12 });
        const seen = new Set(picks.map((p) => p.id));
        picks = [...picks, ...page.content.filter((i) => !seen.has(i.id))].slice(0, 12);
      } catch {
        // se queda con los populares que haya
      }
    }
    this.picks.set(picks);
    this.loading.set(false);
  }

  protected mark(p: Pick, state: 'have' | 'want'): void {
    const current = this.marked()[p.id];
    const next = current === state ? null : state;
    this.api
      .invoke(saveMyItem, {
        itemId: p.id,
        body: { inCollection: next === 'have', inWishlist: next === 'want' },
      })
      .then(() => {
        this.marked.update((m) => {
          const copy = { ...m };
          if (next) copy[p.id] = next;
          else delete copy[p.id];
          return copy;
        });
        if (next && !current) this.added.emit();
        void this.mine.reload();
      })
      .catch((e) =>
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 }),
      );
  }
}
