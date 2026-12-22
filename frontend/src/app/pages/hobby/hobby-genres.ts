import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { searchItemFacets } from '../../api/fn/items-controller/search-item-facets';
import { getPublishedSchema } from '../../api/fn/public-config-controller/get-published-schema';
import { ContentTypeView } from '../../api/models/content-type-view';
import { ItemCardView } from '../../api/models/item-card-view';
import { LanguageService } from '../../core/i18n/language.service';

/** Atributo por el que se explora: si un tipo lo tiene, sale aquí sin tocar código. */
const GENRES = 'genres';
const SHOWN = 10;

interface GenreRow {
  type: string;
  name: string;
  genres: { value: string; label: string; count: number }[];
}

/** Explora por género (ADR-209): los más llenos del catálogo, cada uno con una portada suya. */
@Component({
  selector: 'hc-hobby-genres',
  imports: [RouterLink, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @if (rows().length) {
        <section aria-labelledby="genres-title">
          <h2 id="genres-title">{{ t('hobbyHome.genres') }}</h2>
          @for (row of rows(); track row.type) {
            @if (rows().length > 1) {
              <h3>{{ row.name }}</h3>
            }
            <div class="genres">
              @for (g of row.genres; track g.value) {
                <a
                  [routerLink]="['/h', hobby(), 'catalog', row.type]"
                  [queryParams]="{ attr: 'genres:' + g.value }"
                >
                  @if (cover(row.type, g.value, $index); as url) {
                    <img [src]="url" alt="" loading="lazy" />
                  }
                  <strong>{{ g.label }}</strong>
                  <small>{{ t('hobbyHome.titles', { count: g.count }) }}</small>
                </a>
              }
            </div>
          }
        </section>
      }
    </ng-container>
  `,
  styles: `
    section {
      margin-bottom: 32px;
    }
    h2 {
      font: var(--mat-sys-title-large);
      margin: 0 0 12px;
    }
    h3 {
      font: var(--mat-sys-title-small);
      margin: 12px 0 8px;
      color: var(--mat-sys-on-surface-variant);
    }
    .genres {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(160px, 45%), 1fr));
      gap: 12px;
    }
    a {
      position: relative;
      isolation: isolate;
      overflow: hidden;
      display: flex;
      flex-direction: column;
      justify-content: flex-end;
      min-height: 84px;
      padding: 12px;
      border-radius: var(--hc-radius);
      background: color-mix(
        in srgb,
        var(--hobby-color, var(--mat-sys-primary)) 26%,
        var(--mat-sys-surface-container)
      );
      color: var(--mat-sys-on-surface);
      text-decoration: none;
      transition: transform 160ms ease;
      &:hover {
        transform: translateY(-2px);
      }
    }
    /* La portada asoma por la derecha y se apaga hacia el texto */
    img {
      position: absolute;
      inset: 0 0 0 auto;
      z-index: -1;
      width: 60%;
      height: 100%;
      object-fit: cover;
      opacity: 0.45;
      mask-image: linear-gradient(to right, transparent, #000);
    }
    strong {
      font: var(--mat-sys-title-small);
      overflow-wrap: anywhere;
    }
    small {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class HobbyGenres {
  private readonly api = inject(Api);
  private readonly language = inject(LanguageService);

  readonly hobby = input.required<string>();
  readonly types = input<ContentTypeView[]>([]);
  /** Lo más popular: de aquí salen las portadas, sin pedir nada más. */
  readonly items = input<ItemCardView[]>([]);
  protected readonly rows = signal<GenreRow[]>([]);

  constructor() {
    effect(() => {
      const hobby = this.hobby();
      const types = this.types();
      this.language.current();
      untracked(() => void this.load(hobby, types));
    });
  }

  private async load(hobby: string, types: ContentTypeView[]): Promise<void> {
    const rows = await Promise.all(
      types.map((type) => this.row(hobby, type).catch(() => null)), // Sin géneros no hay fila
    );
    if (this.hobby() !== hobby || this.types() !== types) return;
    this.rows.set(rows.filter((r) => r !== null && r.genres.length > 1) as GenreRow[]);
  }

  private async row(hobby: string, type: ContentTypeView): Promise<GenreRow | null> {
    const schema = await this.api.invoke(getPublishedSchema, { slug: hobby, code: type.code });
    const options = schema.attributes.find((a) => a.key === GENRES)?.options;
    if (!options?.length) return null;
    const facets = await this.api.invoke(searchItemFacets, {
      hobby,
      type: type.code,
      keys: [GENRES],
    });
    const values = facets.find((f) => f.key === GENRES)?.values ?? [];
    return {
      type: type.code,
      name: type.name,
      genres: [...values]
        .sort((a, b) => b.count - a.count)
        .slice(0, SHOWN)
        .map((v) => ({
          ...v,
          label: options.find((o) => o.value === v.value)?.label ?? v.value,
        })),
    };
  }

  /** Una portada de ese género; se van turnando para que no salga siempre la misma. */
  protected cover(type: string, genre: string, index: number): string | undefined {
    const urls = this.items()
      .filter((i) => i.contentType === type && (i.attributes[GENRES] as unknown[])?.includes(genre))
      .flatMap((i) => (i.coverUrl ? [i.coverUrl] : []));
    return urls[index % urls.length];
  }
}
