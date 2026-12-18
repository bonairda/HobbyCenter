import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listImportSources } from '../../api/fn/collection-controller/list-import-sources';
import { HobbyNav } from '../../api/models/hobby-nav';
import { ImportListSourceView } from '../../api/models/import-list-source-view';
import { LanguageService } from '../../core/i18n/language.service';
import { NavigationService } from '../../core/navigation/navigation.service';

interface Source {
  name: string;
  /** Clave del texto que dice cómo se trae. */
  how: string;
  icon: string;
  hobby: HobbyNav;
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
 * «Traer de otras webs» (/import, ADR-142): todas las webs y apps de las que se pueden traer datos,
 * juntas. Cada una lleva a la importación de su hobby con todo elegido.
 */
@Component({
  selector: 'hc-import-hub',
  imports: [RouterLink, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('importHub.title') }}</h1>
      <p class="lead">{{ t('importHub.lead') }}</p>

      @if (online().length) {
        <h2>{{ t('importHub.online') }}</h2>
        <p class="lead">{{ t('importHub.onlineLead') }}</p>
        <div class="grid">
          @for (s of online(); track s.name + s.hobby.slug) {
            <a class="source" [routerLink]="s.link" [queryParams]="s.params">
              <mat-icon class="big" [style.color]="s.hobby.color">{{ s.icon }}</mat-icon>
              <span>
                <strong>{{ s.name }}</strong>
                <small>{{ s.hobby.name }} · {{ t(s.how) }}</small>
              </span>
              <mat-icon aria-hidden="true">chevron_right</mat-icon>
            </a>
          }
        </div>
      }

      @if (files().length) {
        <h2>{{ t('importHub.files') }}</h2>
        <p class="lead">{{ t('importHub.filesLead') }}</p>
        <div class="grid">
          @for (s of files(); track s.name + s.hobby.slug) {
            <a class="source" [routerLink]="s.link" [queryParams]="s.params">
              <mat-icon class="big" [style.color]="s.hobby.color">{{ s.icon }}</mat-icon>
              <span>
                <strong>{{ s.name }}</strong>
                <small>{{ s.hobby.name }} · {{ t(s.how) }}</small>
              </span>
              <mat-icon aria-hidden="true">chevron_right</mat-icon>
            </a>
          }
        </div>
      }

      @if (hobbies().length) {
        <h2>{{ t('importHub.sheet') }}</h2>
        <p class="lead">{{ t('importHub.sheetLead') }}</p>
        <div class="chips">
          @for (h of hobbies(); track h.slug) {
            <a
              class="chip"
              [routerLink]="['/h', h.slug, 'collection', 'import']"
              [queryParams]="{ format: 'CSV' }"
            >
              <mat-icon aria-hidden="true">{{ h.icon || 'interests' }}</mat-icon>{{ h.name }}
            </a>
          }
        </div>
      }
    </ng-container>
  `,
  styles: `
    h2 {
      font: var(--mat-sys-title-large);
      margin: 28px 0 4px;
    }
    .lead {
      margin: 0 0 12px;
      color: var(--mat-sys-on-surface-variant);
      max-width: 720px;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(280px, 100%), 1fr));
      gap: 12px;
    }
    .source {
      display: flex;
      align-items: center;
      gap: 14px;
      padding: 14px 16px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      color: inherit;
      text-decoration: none;
      > span {
        flex: 1;
        min-width: 0;
        display: flex;
        flex-direction: column;
        gap: 2px;
      }
      &:hover,
      &:focus-visible {
        background: color-mix(in srgb, var(--mat-sys-primary) 8%, transparent);
      }
    }
    mat-icon {
      flex: none;
    }
    .big {
      font-size: 32px;
      width: 32px;
      height: 32px;
    }
    strong {
      font: var(--mat-sys-title-medium);
    }
    small {
      color: var(--mat-sys-on-surface-variant);
    }
    .chips {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
    .chip {
      display: inline-flex;
      align-items: center;
      gap: 8px;
      min-height: 44px;
      padding: 0 14px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-control-radius);
      color: inherit;
      text-decoration: none;
      &:hover,
      &:focus-visible {
        background: color-mix(in srgb, var(--mat-sys-primary) 8%, transparent);
      }
    }
  `,
})
export class ImportHub {
  private readonly api = inject(Api);
  private readonly navigation = inject(NavigationService);
  private readonly language = inject(LanguageService);
  private readonly lists = signal<ImportListSourceView[]>([]);

  /** Hobbies con colección: a los que se puede traer algo. */
  protected readonly hobbies = computed(() =>
    this.navigation
      .nav()
      .hobbies.filter((h) => this.navigation.hobbyHas(h.slug, '/collection/import')),
  );

  /** Las que se leen solas: Steam con la cuenta y las demás con el nombre de usuario. */
  protected readonly online = computed<Source[]>(() => {
    const out: Source[] = [];
    const gaming = this.hobbies().find((h) => h.slug === 'gaming');
    if (gaming) {
      out.push({
        name: 'Steam',
        how: 'importHub.howAccount',
        icon: 'sports_esports',
        hobby: gaming,
        link: ['/steam'],
        params: {},
      });
    }
    for (const s of this.lists()) {
      const hobby = this.hobbies().find((h) => h.slug === s.hobby);
      if (!hobby) continue;
      out.push({
        name: s.name,
        how: 'importHub.howUser',
        icon: hobby.icon || 'cloud_download',
        hobby,
        link: ['/h', hobby.slug, 'collection', 'import'],
        params: { source: s.code },
      });
    }
    return out;
  });

  protected readonly files = computed<Source[]>(() =>
    FILES.flatMap((f) => {
      const hobby = this.hobbies().find((h) => f.hobbies.includes(h.slug));
      if (!hobby) return [];
      return [
        {
          name: f.name,
          how: 'importHub.howFile',
          icon: 'upload_file',
          hobby,
          link: ['/h', hobby.slug, 'collection', 'import'],
          params: { format: f.format },
        },
      ];
    }),
  );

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
}
