import { Component, effect, inject, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listActiveHobbies } from '../../api/fn/public-config-controller/list-active-hobbies';
import { HobbyView } from '../../api/models/hobby-view';
import { FollowedHobbies } from '../../core/collection/followed-hobbies.service';
import { AuthService } from '../../core/auth/auth.service';
import { MatButtonModule } from '@angular/material/button';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoService } from '@jsverse/transloco';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';

/** Explorar hobbies activos (configurados desde administración). */
import { SkeletonGrid, EmptyState } from '../../shared/states';
@Component({
  selector: 'hc-explore',
  imports: [
    SkeletonGrid,
    EmptyState,
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatIconModule,
    TranslocoDirective,
  ],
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
          <div class="tile-wrap">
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
            @if (auth.isAuthenticated()) {
              @let on = followed.has(h.slug);
              <button
                mat-icon-button
                class="star"
                [class.on]="on"
                (click)="toggle(h.slug, h.name)"
                [attr.aria-pressed]="on"
                [attr.aria-label]="t(on ? 'explore.unfollow' : 'explore.follow', { name: h.name })"
              >
                <mat-icon>{{ on ? 'star' : 'star_outline' }}</mat-icon>
              </button>
            }
          </div>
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
    .tile-wrap {
      position: relative;
    }
    .star {
      position: absolute;
      top: 12px;
      right: 8px;
      color: var(--mat-sys-on-surface-variant);
      &.on {
        color: #f5b301;
        mat-icon {
          font-variation-settings: 'FILL' 1;
        }
      }
    }
    .tile {
      display: block;
      height: 100%;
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
  protected readonly auth = inject(AuthService);
  protected readonly followed = inject(FollowedHobbies);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);

  protected toggle(slug: string, name: string): void {
    this.followed
      .toggle(slug)
      .then((on) =>
        this.snack.open(
          this.i18n.translate(on ? 'explore.followed' : 'explore.unfollowed', { name }),
          undefined,
          { duration: 2500 },
        ),
      )
      .catch((e) =>
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 }),
      );
  }
  protected readonly loaded = signal(false);

  constructor() {
    effect(() => {
      this.language.current();
      untracked(() =>
        this.api
          .invoke(listActiveHobbies)
          .then((h) => this.hobbies.set(h.filter((x) => !x.hidden)))
          .finally(() => this.loaded.set(true)),
      );
    });
  }
}
