import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { CoverPlaceholder } from '../../shared/cover-placeholder';
import { HobbyDashboard } from './hobby-dashboard';
import { HobbyDiscover } from './hobby-discover';
import { HobbyMine } from './hobby-mine';
import { computed, Component, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { FollowedHobbies } from '../../core/collection/followed-hobbies.service';
import { MyItems } from '../../core/collection/my-items.service';
import { getActiveHobby } from '../../api/fn/public-config-controller/get-active-hobby';
import { listMyRecommendations } from '../../api/fn/collection-controller/list-my-recommendations';
import { CollectionItemRef } from '../../api/models/collection-item-ref';
import { AuthService } from '../../core/auth/auth.service';
import { HobbyDetailView } from '../../api/models/hobby-detail-view';
import { LanguageService } from '../../core/i18n/language.service';
import { ImportPrompt } from './import-prompt';

/**
 * Inicio de un hobby (/h/:hobby). Pantalla genérica: se pinta con la configuración del hobby, así
 * que un hobby nuevo no necesita código. Lo mío, lo que hay en el hobby y sus secciones (ADR-142).
 */
@Component({
  selector: 'hc-hobby-home',
  imports: [
    CoverPlaceholder,
    HobbyDashboard,
    HobbyDiscover,
    HobbyMine,
    ImportPrompt,
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatIconModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (notFound()) {
        <h1>{{ t('notFound.title') }}</h1>
        <p>{{ t('notFound.text') }}</p>
      } @else if (detail(); as d) {
        <div [style.--hobby-color]="d.hobby.color">
          <header class="head">
            @if (covers().length) {
              <div class="backdrop" aria-hidden="true">
                @for (c of covers(); track c) {
                  <img [src]="c" alt="" />
                }
              </div>
            }
            <mat-icon class="icon">{{ d.hobby.icon || 'interests' }}</mat-icon>
            <div>
              <h1>{{ section()?.label ?? d.hobby.name }}</h1>
              @if (d.hobby.description && !section()) {
                <p class="lead">{{ d.hobby.description }}</p>
              }
            </div>
            <div class="actions">
              @if (auth.isAuthenticated() && canImport(d.hobby.modules)) {
                <!-- Traer los datos de otra web, siempre a mano (ADR-167) -->
                <a mat-stroked-button [routerLink]="['/h', d.hobby.slug, 'collection', 'import']">
                  <mat-icon>cloud_download</mat-icon>{{ t('importPrompt.import') }}
                </a>
              }
              @if (auth.isAuthenticated()) {
                <button mat-stroked-button (click)="toggleFollow()">
                  <mat-icon>{{ following() ? 'check' : 'add' }}</mat-icon>
                  {{ following() ? t('hobby.following') : t('hobby.follow') }}
                </button>
              }
            </div>
          </header>

          <!-- Móvil: el lanzador con todas las secciones; en pantallas anchas ya están en las
               pestañas de arriba, así que no se repiten (ADR-172) -->
          @if (sections().length) {
            <nav
              class="sections"
              [attr.aria-label]="t('nav.hobbySections', { name: d.hobby.name })"
            >
              @for (s of sections(); track s.id) {
                <a class="section" [class.primary]="primary().has(s.id)" [routerLink]="s.route">
                  <mat-icon>{{ s.icon || 'chevron_right' }}</mat-icon>
                  <span>{{ s.label }}</span>
                </a>
              }
            </nav>
          }

          @if (auth.isAuthenticated() && canImport(d.hobby.modules)) {
            <hc-import-prompt [hobby]="d.hobby.slug" />
          }

          @if (auth.isAuthenticated()) {
            <hc-hobby-dashboard [hobby]="d.hobby.slug" [name]="d.hobby.name" />
            <hc-hobby-mine [hobby]="d.hobby.slug" [section]="sectionCode()" />
          }

          <hc-hobby-discover
            [hobby]="d.hobby.slug"
            [section]="section()"
            (covers)="covers.set($event)"
          />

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
                    @if (r.coverUrl && !brokenCovers().has(r.id)) {
                      <img [src]="r.coverUrl" alt="" loading="lazy" (error)="coverFailed(r.id)" />
                    } @else {
                      <span class="nocover"
                        ><hc-cover-placeholder
                          [title]="r.title"
                          [icon]="r.contentTypeIcon"
                          [hobby]="r.hobby"
                      /></span>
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
                    <!-- Solo lo que importa al usuario: qué es y que lleva a su catálogo (ADR-113) -->
                    <div class="ct">
                      <mat-icon>{{ ct.icon || 'category' }}</mat-icon>
                      <strong>{{ ct.name }}</strong>
                      <mat-icon class="go" aria-hidden="true">chevron_right</mat-icon>
                    </div>
                  </mat-card-content>
                </mat-card>
              </a>
            }
          </div>
        </div>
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
        position: relative;
        display: block;
        width: 100%;
        aspect-ratio: 3 / 4;
        object-fit: contain;
        background: var(--mat-sys-surface-container);
        border-radius: var(--hc-radius-sm);
        overflow: hidden;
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
      flex-wrap: wrap;
      gap: 12px 16px;
      align-items: center;
      position: relative;
      overflow: hidden;
      isolation: isolate;
      padding: 20px;
      margin-bottom: 20px;
      border-radius: var(--hc-radius);
      background: linear-gradient(
        100deg,
        color-mix(
          in srgb,
          var(--hobby-color, var(--mat-sys-primary)) 24%,
          var(--mat-sys-surface-container-low)
        ),
        var(--mat-sys-surface-container-low)
      );
      > div:not(.actions, .backdrop) {
        flex: 1 1 240px;
        min-width: 0;
      }
    }
    /* Portadas de lo más popular, detrás y a la derecha, apagadas para que se lea el texto */
    .backdrop {
      position: absolute;
      inset: 0 0 0 auto;
      z-index: -1;
      display: flex;
      justify-content: flex-end;
      width: 60%;
      opacity: 0.3;
      mask-image: linear-gradient(to right, transparent, #000 80%);
      img {
        height: 100%;
        aspect-ratio: 3 / 4;
        object-fit: cover;
      }
    }
    .icon {
      flex: none;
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
      .go {
        margin-left: auto;
        color: var(--mat-sys-on-surface-variant);
      }
    }
    /* Sobre las portadas del fondo, el botón lleva el suyo */
    .actions :is(a, button) {
      background: var(--mat-sys-surface);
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
    .sections {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin-bottom: 24px;
    }
    .section {
      display: flex;
      flex: none;
      gap: 8px;
      align-items: center;
      min-height: 44px;
      padding: 0 14px 0 10px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-control-radius);
      color: inherit;
      text-decoration: none;
      font: var(--mat-sys-label-large);
      mat-icon {
        flex: none;
        color: var(--hc-hobby-text, var(--mat-sys-primary));
      }
      &:hover,
      &:focus-visible {
        background: color-mix(in srgb, var(--mat-sys-primary) 8%, transparent);
      }
      &.primary {
        border-color: transparent;
        background: var(--mat-sys-primary-container);
        color: var(--mat-sys-on-primary-container);
        mat-icon {
          color: inherit;
        }
      }
    }
    @media (min-width: 768px) {
      .sections {
        display: none;
      }
    }
    @media (max-width: 599px) {
      /* En el móvil, un lanzador de cuatro en fila (ADR-170): todas las secciones del hobby a
         la vista y a un toque, como los accesos de un móvil. Antes iban en una tira escondida. */
      .sections {
        display: grid;
        grid-template-columns: repeat(4, minmax(0, 1fr));
        gap: 12px 6px;
        margin-bottom: 20px;
      }
      .section {
        flex-direction: column;
        justify-content: flex-start;
        gap: 6px;
        min-height: 0;
        padding: 4px 2px;
        border: 0;
        text-align: center;
        font: var(--mat-sys-label-medium);
        span {
          display: -webkit-box;
          -webkit-line-clamp: 2;
          -webkit-box-orient: vertical;
          overflow: hidden;
        }
        mat-icon {
          box-sizing: content-box;
          padding: 12px;
          border-radius: var(--hc-radius);
          background: color-mix(
            in srgb,
            var(--hobby-color, var(--mat-sys-primary)) 18%,
            var(--mat-sys-surface-container)
          );
          transition: transform 120ms ease;
        }
        &:active mat-icon {
          transform: scale(0.92);
        }
        &:hover,
        &:focus-visible {
          background: none;
        }
      }
      .lead {
        display: -webkit-box;
        -webkit-line-clamp: 2;
        -webkit-box-orient: vertical;
        overflow: hidden;
      }
      .icon {
        font-size: 36px;
        width: 36px;
        height: 36px;
      }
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
  /** Fondo de la cabecera. */
  protected readonly covers = signal<string[]>([]);
  protected readonly auth = inject(AuthService);
  private readonly followed = inject(FollowedHobbies);
  private readonly navigation = inject(NavigationService);
  private readonly hobbySections = inject(HobbySections);
  /** Sección elegida (p. ej. un juego de cartas, ADR-124). */
  protected readonly section = computed(() => this.hobbySections.current(this.hobby()));
  protected readonly sectionCode = computed(() => this.section()?.code);
  /** Recomendaciones cuya imagen no cargó: llevan el marcador con las iniciales. */
  protected readonly brokenCovers = signal(new Set<string>());
  /** Se importa a la colección o al seguimiento: hace falta uno de los dos. */
  protected canImport(modules: string[]): boolean {
    return modules.includes('COLLECTION') || modules.includes('TRACKING');
  }

  protected coverFailed(id: string): void {
    this.brokenCovers.update((s) => new Set(s).add(id));
  }

  private readonly hobbyNav = computed(() =>
    this.navigation.nav().hobbies.find((h) => h.slug === this.hobby()),
  );
  /** Las principales que eligió la administración (ADR-164): primero y destacadas. */
  protected readonly primary = computed(() => new Set(this.hobbyNav()?.primary ?? []));
  /** Las secciones del menú de este hobby, menos su inicio (esta misma página). */
  protected readonly sections = computed(() => {
    const all = this.hobbyNav()?.items.filter((i) => i.route !== '/h/' + this.hobby()) ?? [];
    const primary = this.primary();
    return [...all.filter((i) => primary.has(i.id)), ...all.filter((i) => !primary.has(i.id))];
  });
  protected readonly following = computed(() => this.followed.has(this.hobby()));
  /** «Te puede interesar» (ADR-064): items de colecciones parecidas. */
  protected readonly recommendations = signal<CollectionItemRef[]>([]);

  constructor() {
    effect(() => {
      const slug = this.hobby();
      this.language.current();
      const section = this.sectionCode();
      untracked(() => {
        this.notFound.set(false);
        this.covers.set([]);
        this.api
          .invoke(getActiveHobby, { slug })
          .then((d) => this.detail.set(d))
          .catch(() => this.notFound.set(true));
        this.recommendations.set([]);
        if (this.auth.isAuthenticated() && this.auth.hasFeature('recommendations')) {
          this.api
            .invoke(listMyRecommendations, { hobby: slug, section, limit: 8 })
            .then((list) => this.recommendations.set(list))
            .catch(() => this.recommendations.set([]));
        }
      });
    });
  }

  protected toggleFollow(): void {
    void this.followed.toggle(this.hobby()).catch(() => undefined);
  }
}
