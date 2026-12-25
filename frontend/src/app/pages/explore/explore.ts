import { Component, effect, inject, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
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
    MatIconModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('explore.title') }}</h1>
      @if (!loaded()) {
        <hc-skeleton-grid [count]="6" layout="list" />
      } @else if (hobbies().length === 0) {
        <hc-empty-state icon="interests" [title]="t('explore.empty')" />
      }
      <div class="grid">
        @for (h of hobbies(); track h.slug) {
          <div class="tile-wrap">
            <a class="tile" [routerLink]="['/h', h.slug]" [style.--tint]="h.color || null">
              <mat-icon aria-hidden="true">{{ h.icon || 'interests' }}</mat-icon>
              <span class="what">
                <strong>{{ h.name }}</strong>
                @if (h.description) {
                  <span class="about">{{ h.description }}</span>
                }
              </span>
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
                <mat-icon>{{ on ? 'star' : 'star_border' }}</mat-icon>
              </button>
            }
          </div>
        }
      </div>
    </ng-container>
  `,
  styles: `
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(300px, 100%), 1fr));
      gap: 10px;
    }
    .tile-wrap {
      position: relative;
    }
    .star {
      position: absolute;
      top: 50%;
      right: 4px;
      transform: translateY(-50%);
      color: var(--mat-sys-on-surface-variant);
      &.on {
        color: #f5b301;
        mat-icon {
          font-variation-settings: 'FILL' 1;
        }
      }
    }
    .tile {
      box-sizing: border-box;
      display: flex;
      align-items: center;
      gap: 12px;
      height: 100%;
      min-height: 72px;
      padding: 10px 56px 10px 10px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      text-decoration: none;
      color: inherit;
      background: linear-gradient(
        100deg,
        color-mix(in srgb, var(--tint, var(--mat-sys-primary)) 12%, transparent),
        transparent 60%
      );
      &:hover {
        border-color: var(--tint, var(--mat-sys-primary));
      }
      > mat-icon {
        flex: none;
        width: 48px;
        height: 48px;
        font-size: 28px;
        display: grid;
        place-items: center;
        border-radius: var(--hc-radius-sm);
        background: color-mix(in srgb, var(--tint, var(--mat-sys-primary)) 18%, transparent);
        color: var(--tint, var(--mat-sys-primary));
      }
    }
    .what {
      min-width: 0;
    }
    strong {
      display: block;
      font: var(--mat-sys-title-medium);
    }
    .about {
      display: -webkit-box;
      -webkit-line-clamp: 2;
      -webkit-box-orient: vertical;
      overflow: hidden;
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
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
