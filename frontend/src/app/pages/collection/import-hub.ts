import { Component, computed, effect, ElementRef, inject, signal, untracked } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listImportSources } from '../../api/fn/collection-controller/list-import-sources';
import { ImportListSourceView } from '../../api/models/import-list-source-view';
import { FollowedHobbies } from '../../core/collection/followed-hobbies.service';
import { LanguageService } from '../../core/i18n/language.service';
import { NavigationService } from '../../core/navigation/navigation.service';

interface Source {
  id: string;
  /** Sin nombre propio, la clave de su texto. */
  name?: string;
  nameKey?: string;
  /** Textos de `importHub.about`: qué se trae y qué hace falta. */
  about: string;
  noteKey?: string;
  icon: string;
  link: string[];
  params: Record<string, string>;
}

/** Apps que dan un fichero con tus datos, con los hobbies donde encajan. */
export const FILES = [
  { format: 'GOODREADS', name: 'Goodreads', hobbies: ['books'] },
  { format: 'LETTERBOXD', name: 'Letterboxd', hobbies: ['screen'] },
  { format: 'MAL', name: 'MyAnimeList', hobbies: ['anime-manga'] },
  {
    format: 'BGG',
    name: 'BoardGameGeek',
    hobbies: ['juegos-de-mesa', 'board-games', 'boardgames'],
  },
];

/**
 * «Importar» (/import, ADR-142, ADR-267): se elige el hobby y de dónde vienen los datos, y se cuenta qué
 * se trae y qué hace falta antes de seguir. `?hobby=` y `?from=` lo dejan ya elegido.
 */
@Component({
  selector: 'hc-import-hub',
  imports: [RouterLink, MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('importHub.title') }}</h1>

      <fieldset>
        <legend>{{ t('importHub.what') }}</legend>
        <div class="chips">
          @for (h of hobbies(); track h.slug) {
            <label class="pick chip" [style.--tint]="h.color || null">
              <input
                type="radio"
                name="hobby"
                class="cdk-visually-hidden"
                [checked]="hobby()?.slug === h.slug"
                (change)="choose(h.slug)"
              />
              <mat-icon aria-hidden="true">{{ h.icon || 'interests' }}</mat-icon>{{ h.name }}
            </label>
          }
        </div>
      </fieldset>

      @if (hobby(); as h) {
        <div class="split" [style.--tint]="h.color || null">
          <fieldset>
            <legend>{{ t('importHub.from') }}</legend>
            <div class="sources">
              @for (s of sources(); track s.id) {
                <label class="pick source">
                  <input
                    type="radio"
                    name="source"
                    class="cdk-visually-hidden"
                    [checked]="source()?.id === s.id"
                    (change)="choose(h.slug, s.id)"
                  />
                  <mat-icon aria-hidden="true">{{ s.icon }}</mat-icon>
                  <span>{{ s.name || t(s.nameKey!) }}</span>
                </label>
              }
            </div>
          </fieldset>

          <section class="about" aria-live="polite">
            @if (source(); as s) {
              @let name = s.name || t(s.nameKey!);
              <h2>
                <mat-icon aria-hidden="true">{{ s.icon }}</mat-icon>{{ name }}
              </h2>
              <h3>{{ t('importHub.brings') }}</h3>
              <p>{{ t('importHub.about.' + s.about + '.brings', { name }) }}</p>
              <h3>{{ t('importHub.needs') }}</h3>
              <p>{{ t('importHub.about.' + s.about + '.needs', { name }) }}</p>
              @if (s.noteKey) {
                <p class="lead">{{ t(s.noteKey) }}</p>
              }
              <a mat-flat-button [routerLink]="s.link" [queryParams]="s.params">
                {{ t('importHub.go') }}<mat-icon iconPositionEnd>arrow_forward</mat-icon>
              </a>
            }
          </section>
        </div>
      }
    </ng-container>
  `,
  styles: `
    .lead {
      margin: 0 0 12px;
      color: var(--mat-sys-on-surface-variant);
      max-width: 720px;
    }
    fieldset {
      border: 0;
      margin: 0 0 24px;
      padding: 0;
      min-width: 0;
    }
    legend {
      padding: 0;
      margin-bottom: 10px;
      font: var(--mat-sys-title-medium);
    }
    .chips {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
    .pick {
      position: relative;
      display: flex;
      align-items: center;
      gap: 10px;
      min-height: 48px;
      box-sizing: border-box;
      padding: 8px 16px;
      border: 1px solid var(--mat-sys-outline-variant);
      cursor: pointer;
      mat-icon {
        flex: none;
        color: var(--tint, var(--mat-sys-primary));
      }
      &:hover {
        background: color-mix(in srgb, var(--tint, var(--mat-sys-primary)) 8%, transparent);
      }
      &:has(input:checked) {
        border-color: var(--tint, var(--mat-sys-primary));
        box-shadow: inset 0 0 0 1px var(--tint, var(--mat-sys-primary));
        background: color-mix(in srgb, var(--tint, var(--mat-sys-primary)) 14%, transparent);
      }
      &:has(input:focus-visible) {
        outline: 2px solid var(--mat-sys-primary);
        outline-offset: 2px;
      }
    }
    .chip {
      border-radius: var(--hc-control-radius);
    }
    /* Hasta elegir, sin tarjeta vacía */
    .about:not(:has(*)) {
      display: none;
    }
    .split {
      display: grid;
      grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
      gap: 24px;
      align-items: start;
    }
    .sources {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(200px, 100%), 1fr));
      gap: 10px;
    }
    .source {
      min-height: 60px;
      border-radius: var(--hc-radius);
      font: var(--mat-sys-title-small);
      span {
        min-width: 0;
        overflow-wrap: anywhere;
      }
    }
    .split,
    .about {
      scroll-margin: 80px 0 120px;
    }
    .about {
      padding: 20px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      background: linear-gradient(
        160deg,
        color-mix(in srgb, var(--tint, var(--mat-sys-primary)) 12%, transparent),
        transparent 60%
      );
      h2 {
        display: flex;
        align-items: center;
        gap: 10px;
        margin: 0 0 12px;
        font: var(--mat-sys-title-large);
        mat-icon {
          flex: none;
          color: var(--tint, var(--mat-sys-primary));
        }
      }
      h3 {
        margin: 0 0 2px;
        font: var(--mat-sys-label-large);
        color: var(--mat-sys-on-surface-variant);
      }
      p {
        margin: 0 0 14px;
      }
      p.lead:only-child {
        margin: 0;
      }
    }
    @media (max-width: 839px) {
      .split {
        grid-template-columns: minmax(0, 1fr);
        gap: 0;
      }
      .sources {
        grid-template-columns: repeat(auto-fill, minmax(min(136px, 100%), 1fr));
      }
      .source {
        padding: 8px 12px;
      }
    }
  `,
})
export class ImportHub {
  private readonly api = inject(Api);
  private readonly navigation = inject(NavigationService);
  private readonly followed = inject(FollowedHobbies);
  private readonly language = inject(LanguageService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly lists = signal<ImportListSourceView[]>([]);
  private readonly slug = signal(this.route.snapshot.queryParamMap.get('hobby'));
  private readonly from = signal(this.route.snapshot.queryParamMap.get('from'));

  /** Hobbies con colección: a los que se puede traer algo; primero los que sigue. */
  protected readonly hobbies = computed(() => {
    const mine = this.followed.slugs();
    return this.navigation
      .nav()
      .hobbies.filter((h) => this.navigation.hobbyHas(h.slug, '/collection/import'))
      .sort((a, b) => Number(mine.includes(b.slug)) - Number(mine.includes(a.slug)));
  });
  protected readonly hobby = computed(() => {
    const all = this.hobbies();
    return all.find((h) => h.slug === this.slug()) ?? (all.length === 1 ? all[0] : undefined);
  });

  protected readonly sources = computed<Source[]>(() => {
    const hobby = this.hobby();
    if (!hobby) return [];
    const link = ['/h', hobby.slug, 'collection', 'import'];
    const out: Source[] = [];
    if (hobby.slug === 'gaming') {
      out.push({
        id: 'steam',
        name: 'Steam',
        about: 'steam',
        icon: 'sports_esports',
        link: ['/h/gaming/steam'],
        params: {},
      });
    }
    for (const s of this.lists().filter((l) => l.hobby === hobby.slug)) {
      out.push({
        id: s.code.toLowerCase(),
        name: s.name,
        about: 'list',
        noteKey: s.code === 'LETTERBOXD' ? 'collectionImport.listLetterboxd' : undefined,
        icon: 'person_search',
        link,
        params: { source: s.code },
      });
    }
    for (const f of FILES.filter((x) => x.hobbies.includes(hobby.slug))) {
      // La misma web, también con su fichero
      const twice = out.some((o) => o.name === f.name);
      out.push({
        id: 'file-' + f.format.toLowerCase(),
        name: twice ? undefined : f.name,
        nameKey: twice ? 'importHub.fileOf.' + f.format : undefined,
        about: f.format,
        icon: 'upload_file',
        link,
        params: { format: f.format },
      });
    }
    out.push({
      id: 'csv',
      nameKey: 'importHub.sheet',
      about: 'csv',
      icon: 'table_view',
      link,
      params: { format: 'CSV' },
    });
    if (this.navigation.hobbyHas(hobby.slug, '/scan')) {
      out.push({
        id: 'scan',
        nameKey: 'importHub.camera',
        about: 'scan',
        icon: 'photo_camera',
        link: ['/h', hobby.slug, 'scan'],
        params: {},
      });
    }
    return out;
  });
  protected readonly source = computed(() => this.sources().find((s) => s.id === this.from()));

  constructor() {
    effect(() => {
      this.language.current();
      untracked(() =>
        this.api
          .invoke(listImportSources, {})
          .then((s) => this.lists.set(s))
          .catch(() => undefined),
      );
    });
  }

  /** Lo elegido queda en la dirección: al volver atrás sigue ahí (ADR-149). */
  protected choose(hobby: string, from: string | null = null): void {
    this.slug.set(hobby);
    this.from.set(from);
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { hobby, from },
      replaceUrl: true,
    });
    // En el móvil, lo que toca ahora queda más abajo: se acerca
    setTimeout(() =>
      this.host.nativeElement
        .querySelector(from ? '.about' : '.split')
        ?.scrollIntoView({ block: from ? 'nearest' : 'start', behavior: 'smooth' }),
    );
  }
}
