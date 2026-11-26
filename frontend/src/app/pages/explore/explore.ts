import { Component, effect, inject, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listActiveHobbies } from '../../api/functions';
import { HobbyView } from '../../api/models/hobby-view';
import { LanguageService } from '../../core/i18n/language.service';

/** Explorar hobbies activos (configurados desde administración). */
import { SkeletonGrid, EmptyState } from '../../shared/states';
@Component({
  selector: 'hc-explore',
  imports: [SkeletonGrid, EmptyState, RouterLink, MatCardModule, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('explore.title') }}</h1>
      <p class="lead">{{ t('explore.lead') }}</p>
      @if (!loaded()) {
        <hc-skeleton-grid [count]="6" layout="list" />
      } @else if (hobbies().length === 0) {
        <hc-empty-state icon="interests" [title]="t('explore.empty')" />
      }
      <div class="grid">
        @for (h of hobbies(); track h.slug) {
          <a class="tile" [routerLink]="['/h', h.slug]">
            <mat-card appearance="outlined" [style.border-top-color]="h.color">
              <mat-card-content>
                <mat-icon [style.color]="h.color">{{ h.icon || 'interests' }}</mat-icon>
                <h2>{{ h.name }}</h2>
                @if (h.description) {
                  <p>{{ h.description }}</p>
                }
              </mat-card-content>
            </mat-card>
          </a>
        }
      </div>
    </ng-container>
  `,
  styles: `
    .lead {
      color: var(--mat-sys-on-surface-variant);
      margin: -8px 0 24px;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
      gap: 16px;
    }
    .tile {
      text-decoration: none;
      color: inherit;
    }
    mat-card {
      height: 100%;
      border-top: 4px solid var(--mat-sys-primary);
    }
    mat-icon {
      font-size: 36px;
      width: 36px;
      height: 36px;
    }
    h2 {
      font: var(--mat-sys-title-large);
      margin: 8px 0 4px;
    }
    p {
      color: var(--mat-sys-on-surface-variant);
      margin: 0;
    }
  `,
})
export class Explore {
  private readonly api = inject(Api);
  private readonly language = inject(LanguageService);
  protected readonly hobbies = signal<HobbyView[]>([]);
  protected readonly loaded = signal(false);

  constructor() {
    effect(() => {
      this.language.current();
      untracked(() =>
        this.api
          .invoke(listActiveHobbies)
          .then((h) => this.hobbies.set(h))
          .finally(() => this.loaded.set(true)),
      );
    });
  }
}
