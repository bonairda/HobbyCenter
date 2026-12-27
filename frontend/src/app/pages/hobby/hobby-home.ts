import { MatMenuModule } from '@angular/material/menu';
import { SavedCopies } from '../../core/network/saved-copies';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { HobbyDashboard } from './hobby-dashboard';
import { HobbyDiscover } from './hobby-discover';
import { HobbyMine } from './hobby-mine';
import { computed, Component, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { FollowedHobbies } from '../../core/collection/followed-hobbies.service';
import { ItemCard } from '../../shared/item-card';
import { getActiveHobby } from '../../api/fn/public-config-controller/get-active-hobby';
import { listMyRecommendations } from '../../api/fn/collection-controller/list-my-recommendations';
import { dismissRecommendation } from '../../api/fn/collection-controller/dismiss-recommendation';
import { restoreRecommendation } from '../../api/fn/collection-controller/restore-recommendation';
import { problemKey } from '../../core/errors/problem';
import { CollectionItemRef } from '../../api/models/collection-item-ref';
import { AuthService } from '../../core/auth/auth.service';
import { HobbyDetailView } from '../../api/models/hobby-detail-view';
import { AppearanceService } from '../../core/theme/appearance.service';
import { LanguageService } from '../../core/i18n/language.service';
import { ImportPrompt } from './import-prompt';
import { Loading } from '../../shared/loading';

/**
 * Inicio de un hobby (/h/:hobby). Pantalla genérica: se pinta con la configuración del hobby, así
 * que un hobby nuevo no necesita código. Lo mío, lo que hay en el hobby y sus secciones (ADR-142).
 */
@Component({
  selector: 'hc-hobby-home',
  imports: [
    Loading,
    MatMenuModule,
    ItemCard,
    HobbyDashboard,
    HobbyDiscover,
    HobbyMine,
    ImportPrompt,
    RouterLink,
    MatButtonModule,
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
              @if (auth.isAuthenticated()) {
                <button mat-stroked-button (click)="toggleFollow()">
                  <mat-icon>{{ following() ? 'check' : 'add' }}</mat-icon>
                  {{ following() ? t('hobby.following') : t('hobby.follow') }}
                </button>
                <!-- Lo que se usa de tarde en tarde, con su nombre y no con un dibujo suelto (ADR-306) -->
                <button
                  mat-icon-button
                  type="button"
                  [matMenuTriggerFor]="options"
                  [attr.aria-label]="t('hobby.options')"
                >
                  <mat-icon>more_vert</mat-icon>
                </button>
                <mat-menu #options="matMenu">
                  @if (canImport(d.hobby.modules)) {
                    <a mat-menu-item [routerLink]="['/h', d.hobby.slug, 'collection', 'import']">
                      <mat-icon>cloud_download</mat-icon>{{ t('importPrompt.import') }}
                    </a>
                  }
                  <button mat-menu-item type="button" (click)="customize()">
                    <mat-icon>tune</mat-icon>{{ t('customize.action') }}
                  </button>
                </mat-menu>
              }
            </div>
          </header>

          @if (auth.isAuthenticated()) {
            <!-- Primero lo mío; las invitaciones a importar o a poner un panel, después (ADR-209) -->
            @if (look.shows('DASHBOARD') && hasDashboard()) {
              <hc-hobby-dashboard
                [hobby]="d.hobby.slug"
                [name]="d.hobby.name"
                [section]="section()"
              />
            }
            <hc-hobby-mine
              [hobby]="d.hobby.slug"
              [section]="sectionCode()"
              (started)="started.set($event)"
            />
            <!-- Quien empieza ya tiene ahí «Importar»: una cosa cada vez -->
            @if (canImport(d.hobby.modules) && started()) {
              <hc-import-prompt [hobby]="d.hobby.slug" />
            }
            @if (look.shows('DASHBOARD') && !hasDashboard() && started()) {
              <hc-hobby-dashboard
                [hobby]="d.hobby.slug"
                [name]="d.hobby.name"
                [section]="section()"
              />
            }
          }

          <hc-hobby-discover
            [hobby]="d.hobby.slug"
            [section]="section()"
            [types]="typesOf(d.contentTypes)"
            (covers)="covers.set($event)"
            (bottom)="recommend()"
          />

          @if (recommendations().length && look.shows('RECOMMENDATIONS')) {
            <section class="recs" aria-labelledby="recs-title">
              <h2 id="recs-title">{{ t('hobby.recommendations') }}</h2>
              <div class="rec-list">
                @for (r of recommendations(); track r.id) {
                  <div class="rec" animate.leave="hc-leave-row">
                    <hc-item-card [item]="r" />
                    <button
                      mat-icon-button
                      type="button"
                      class="dismiss"
                      [title]="t('hobby.notInterested')"
                      [attr.aria-label]="t('hobby.notInterestedNamed', { title: r.title })"
                      (click)="dismiss(r)"
                    >
                      <mat-icon>close</mat-icon>
                    </button>
                  </div>
                }
              </div>
            </section>
          }
        </div>
      } @else {
        <hc-loading />
      }
    </ng-container>
  `,
  styles: `
    .rec-list {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(var(--hc-card-min, 150px), 1fr));
      gap: 12px;
      margin-bottom: 24px;
    }
    .rec {
      position: relative;
      min-width: 0;
    }
    .dismiss {
      position: absolute;
      top: 4px;
      left: 4px;
      z-index: 2;
      background: var(--mat-sys-surface-container-highest);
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
    @media (max-width: 599px) {
      /* En una fila (ADR-222) */
      .head {
        padding: 16px;
        > div:not(.actions, .backdrop) {
          flex: 1 1 140px;
        }
      }
      .actions {
        margin-left: 0;
        flex-wrap: nowrap;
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
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  private readonly saved = inject(SavedCopies);
  private readonly language = inject(LanguageService);
  readonly hobby = input.required<string>();
  protected readonly detail = signal<HobbyDetailView | null>(null);
  protected readonly notFound = signal(false);
  /** Ya tiene algo apuntado en este hobby. */
  protected readonly started = signal(false);
  /** Fondo de la cabecera. */
  protected readonly covers = signal<string[]>([]);
  protected readonly auth = inject(AuthService);
  protected readonly look = inject(AppearanceService);
  private readonly dialog = inject(MatDialog);
  private readonly followed = inject(FollowedHobbies);
  private readonly navigation = inject(NavigationService);
  private readonly hobbySections = inject(HobbySections);
  /** Sección elegida (p. ej. un juego de cartas, ADR-124). */
  protected readonly section = computed(() => this.hobbySections.current(this.hobby()));
  /** Con sección, solo su tipo: en Anime no hace falta llevar a Manga (ADR-195). */
  protected typesOf<T extends { code: string }>(types: T[]): T[] {
    const s = this.section();
    return s ? types.filter((t) => t.code === s.contentType) : types;
  }
  /** Ya eligió un panel para este hobby. */
  protected readonly hasDashboard = computed(() => {
    const all = this.auth.me()?.settings.hobbyDashboards;
    return !!(all?.[`${this.hobby()}:${this.sectionCode()}`] ?? all?.[this.hobby()]);
  });
  protected readonly sectionCode = computed(() => this.section()?.code);
  /** Recomendaciones cuya imagen no cargó: llevan el marcador con las iniciales. */
  /** Se importa a la colección o al seguimiento: hace falta uno de los dos. */
  protected canImport(modules: string[]): boolean {
    return modules.includes('COLLECTION') || modules.includes('TRACKING');
  }

  protected readonly following = computed(() => this.followed.has(this.hobby()));
  /** «Te puede interesar» (ADR-064): items de colecciones parecidas. */
  protected readonly recommendations = signal<CollectionItemRef[]>([]);

  constructor() {
    effect(() => {
      const slug = this.hobby();
      this.language.current();
      this.sectionCode();
      untracked(() => {
        this.notFound.set(false);
        this.covers.set([]);
        this.saved
          .load(getActiveHobby, { slug }, (d) => this.detail.set(d))
          .catch(() => this.notFound.set(true));
        this.recommendations.set([]);
      });
    });
  }

  /** Van al final: se piden al llegar abajo. */
  protected recommend(): void {
    if (!this.auth.isAuthenticated() || !this.auth.hasFeature('recommendations')) return;
    const hobby = this.hobby();
    const section = this.sectionCode();
    this.saved
      .load(listMyRecommendations, { hobby, section, limit: 8 }, (list) => {
        if (hobby === this.hobby() && section === this.sectionCode()) {
          this.recommendations.set(list);
        }
      })
      .catch(() => this.recommendations.set([]));
  }

  /** «No me interesa» (ADR-328): se quita ya, y no vuelve salvo que se deshaga. */
  protected async dismiss(r: CollectionItemRef): Promise<void> {
    const before = this.recommendations();
    this.recommendations.update((all) => all.filter((x) => x.id !== r.id));
    const back = () => {
      if (this.recommendations().some((x) => x.id === r.id)) return;
      if (r.hobby === this.hobby())
        this.recommendations.update((all) => {
          const at = before.findIndex((x) => x.id === r.id);
          return [...all.slice(0, at), r, ...all.slice(at)];
        });
    };
    try {
      await this.api.invoke(dismissRecommendation, { itemId: r.id });
    } catch (e) {
      back();
      this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 4000 });
      return;
    }
    this.snack
      .open(
        this.transloco.translate('hobby.dismissed', { title: r.title }),
        this.transloco.translate('common.undo'),
        { duration: 6000 },
      )
      .onAction()
      .subscribe(() => {
        back();
        void this.api.invoke(restoreRecommendation, { itemId: r.id }).catch(() => undefined);
      });
  }

  /** Qué bloques y qué pestañas quiere cada persona (ADR-201). */
  protected async customize(): Promise<void> {
    const { HobbyCustomize } = await import('./hobby-customize');
    this.dialog.open(HobbyCustomize, { width: '560px', maxWidth: '95vw' });
  }

  protected toggleFollow(): void {
    void this.followed.toggle(this.hobby()).catch(() => undefined);
  }
}
