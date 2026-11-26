import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatChipsModule } from '@angular/material/chips';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { MyItems } from '../../core/collection/my-items.service';
import {
  followHobby,
  getActiveHobby,
  listFollowedHobbies,
  listMyRecommendations,
  unfollowHobby,
} from '../../api/functions';
import { CollectionItemRef } from '../../api/models/collection-item-ref';
import { AuthService } from '../../core/auth/auth.service';
import { HobbyDetailView } from '../../api/models/hobby-detail-view';
import { LanguageService } from '../../core/i18n/language.service';

/**
 * Inicio de un hobby (/h/:hobby). Pantalla genérica: se pinta con la configuración
 * del hobby, así que un hobby nuevo no necesita código. La colección llega en la Fase 5.
 */
@Component({
  selector: 'hc-hobby-home',
  imports: [
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatChipsModule,
    MatIconModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (notFound()) {
        <h1>{{ t('notFound.title') }}</h1>
        <p>{{ t('notFound.text') }}</p>
      } @else if (detail(); as d) {
        <header class="head" [style.--hobby-color]="d.hobby.color">
          <mat-icon class="icon">{{ d.hobby.icon || 'interests' }}</mat-icon>
          <div>
            <h1>{{ d.hobby.name }}</h1>
            @if (d.hobby.description) {
              <p class="lead">{{ d.hobby.description }}</p>
            }
          </div>
          <div class="actions">
            @if (auth.isAuthenticated()) {
              <button mat-stroked-button (click)="toggleFollow()">
                <mat-icon>{{ following() ? 'check' : 'add' }}</mat-icon>
                {{ following() ? t('hobby.following') : t('hobby.follow') }}
              </button>
            }
            <a mat-flat-button [routerLink]="['/h', d.hobby.slug, 'catalog']">
              <mat-icon>grid_view</mat-icon>{{ t('hobby.openCatalog') }}
            </a>
          </div>
        </header>

        @if (recommendations().length) {
          <section class="recs" aria-labelledby="recs-title">
            <h2 id="recs-title">{{ t('hobby.recommendations') }}</h2>
            <p class="meta">{{ t('hobby.recommendationsLead') }}</p>
            <div class="rec-list">
              @for (r of recommendations(); track r.id) {
                <a class="rec" [routerLink]="['/h', r.hobby, 'items', r.id]">
                  @if (mine.collection().has(r.id)) {
                    <span class="hc-mark owned" [attr.aria-label]="t('items.inCollection')"
                      ><mat-icon>check</mat-icon></span
                    >
                  } @else if (mine.wishlist().has(r.id)) {
                    <span class="hc-mark wished" [attr.aria-label]="t('items.inWishlist')"
                      ><mat-icon>favorite</mat-icon></span
                    >
                  }
                  @if (r.coverUrl) {
                    <img [src]="r.coverUrl" alt="" loading="lazy" />
                  } @else {
                    <span class="nocover"
                      ><mat-icon>{{ r.contentTypeIcon || 'category' }}</mat-icon></span
                    >
                  }
                  <span class="rec-title">{{ r.title }}</span>
                </a>
              }
            </div>
          </section>
        }

        <h2>{{ t('hobby.contentTypes') }}</h2>
        <div class="grid">
          @for (ct of d.contentTypes; track ct.code) {
            <a class="tile" [routerLink]="['/h', d.hobby.slug, 'catalog', ct.code]">
              <mat-card appearance="outlined">
                <mat-card-content>
                  <div class="ct">
                    <mat-icon>{{ ct.icon || 'category' }}</mat-icon>
                    <strong>{{ ct.name }}</strong>
                  </div>
                  <p class="meta">{{ t('hobby.attributes', { count: ct.attributeCount }) }}</p>
                  <mat-chip-set>
                    @if (ct.collectible) {
                      <mat-chip disabled>{{ t('hobby.collectible') }}</mat-chip>
                    }
                    @if (ct.trackable) {
                      <mat-chip disabled>{{ t('hobby.trackable') }}</mat-chip>
                    }
                  </mat-chip-set>
                </mat-card-content>
              </mat-card>
            </a>
          }
        </div>

        @if (d.hobby.modules.length) {
          <h2>{{ t('hobby.modules') }}</h2>
          <mat-chip-set>
            @for (m of d.hobby.modules; track m) {
              <mat-chip>{{ m }}</mat-chip>
            }
          </mat-chip-set>
        }
      }
    </ng-container>
  `,
  styles: `
    .rec-list {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(120px, 1fr));
      gap: 12px;
      margin-bottom: 24px;
    }
    .rec {
      position: relative;
      display: flex;
      flex-direction: column;
      gap: 4px;
      text-decoration: none;
      color: inherit;
      img,
      .nocover {
        width: 100%;
        aspect-ratio: 3 / 4;
        object-fit: cover;
        border-radius: 8px;
        background: var(--mat-sys-surface-container);
        display: grid;
        place-items: center;
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .rec-title {
      font: var(--mat-sys-body-medium);
      overflow: hidden;
      text-overflow: ellipsis;
      display: -webkit-box;
      -webkit-line-clamp: 2;
      -webkit-box-orient: vertical;
    }
    .head {
      display: flex;
      gap: 16px;
      align-items: center;
      padding-bottom: 16px;
      border-bottom: 4px solid var(--hobby-color, var(--mat-sys-primary));
      margin-bottom: 24px;
    }
    .icon {
      font-size: 48px;
      width: 48px;
      height: 48px;
      color: var(--hc-hobby-text, var(--hobby-color, var(--mat-sys-primary)));
    }
    h1 {
      font: var(--mat-sys-headline-medium);
      margin: 0;
    }
    h2 {
      font: var(--mat-sys-title-large);
      margin: 24px 0 12px;
    }
    .lead,
    .meta {
      color: var(--mat-sys-on-surface-variant);
      margin: 4px 0;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
      gap: 12px;
    }
    .ct {
      display: flex;
      gap: 8px;
      align-items: center;
    }
    .actions {
      margin-left: auto;
      display: flex;
      gap: 8px;
      flex-wrap: wrap;
    }
    .tile {
      text-decoration: none;
      color: inherit;
    }
  `,
})
export class HobbyHome {
  private readonly api = inject(Api);
  protected readonly mine = inject(MyItems);
  private readonly language = inject(LanguageService);
  readonly hobby = input.required<string>();
  protected readonly detail = signal<HobbyDetailView | null>(null);
  protected readonly notFound = signal(false);
  protected readonly auth = inject(AuthService);
  protected readonly following = signal(false);
  /** «Te puede interesar» (ADR-064): items de colecciones parecidas. */
  protected readonly recommendations = signal<CollectionItemRef[]>([]);

  constructor() {
    effect(() => {
      const slug = this.hobby();
      this.language.current();
      untracked(() => {
        this.notFound.set(false);
        this.api
          .invoke(getActiveHobby, { slug })
          .then((d) => this.detail.set(d))
          .catch(() => this.notFound.set(true));
        if (this.auth.isAuthenticated()) {
          this.api
            .invoke(listFollowedHobbies)
            .then((f) => this.following.set(f.some((h) => h.slug === slug)));
        }
        this.recommendations.set([]);
        if (this.auth.isAuthenticated() && this.auth.hasFeature('recommendations')) {
          this.api
            .invoke(listMyRecommendations, { hobby: slug, limit: 8 })
            .then((list) => this.recommendations.set(list))
            .catch(() => this.recommendations.set([]));
        }
      });
    });
  }

  protected toggleFollow(): void {
    const slug = this.hobby();
    const next = !this.following();
    (next ? this.api.invoke(followHobby, { slug }) : this.api.invoke(unfollowHobby, { slug })).then(
      () => this.following.set(next),
    );
  }
}
