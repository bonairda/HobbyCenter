import { SmallImage } from '../../shared/small-image';
import { ContentTypeView } from '../../api/models/content-type-view';
import { HobbyGenres } from './hobby-genres';
import { DatePipe } from '@angular/common';
import { Component, effect, inject, input, output, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { AppearanceService } from '../../core/theme/appearance.service';
import { Api, ApiFnOptional, ApiFnRequired } from '../../api/api';
import { NetworkQuality } from '../../core/network/network-quality';
import { SavedCopies } from '../../core/network/saved-copies';
import { searchCommunities } from '../../api/fn/community-controller/search-communities';
import { searchItems } from '../../api/fn/items-controller/search-items';
import { listPeopleLikeMe } from '../../api/fn/people-controller/list-people-like-me';
import { AlikePersonView } from '../../api/models/alike-person-view';
import { Avatar } from '../../shared/avatar';
import { searchListings } from '../../api/fn/marketplace-controller/search-listings';
import { listNews } from '../../api/fn/news-controller/list-news';
import { listHobbyReleases } from '../../api/fn/release-calendar-controller/list-hobby-releases';
import { CommunitySummaryView } from '../../api/models/community-summary-view';
import { HobbySectionNav } from '../../api/models/hobby-section-nav';
import { ItemCardView } from '../../api/models/item-card-view';
import { ListingSummaryView } from '../../api/models/listing-summary-view';
import { NewsView } from '../../api/models/news-view';
import { LanguageService } from '../../core/i18n/language.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { CoverPlaceholder } from '../../shared/cover-placeholder';
import { ItemCard } from '../../shared/item-card';

const RAIL = 14;

/**
 * Qué hay en un hobby (ADR-142): lo más popular, lo que sale pronto, lo recién añadido, noticias,
 * comunidades y lo que se vende. Cada bloque carga por su cuenta y solo sale si tiene algo.
 */
@Component({
  selector: 'hc-hobby-discover',
  imports: [
    SmallImage,
    Avatar,
    CoverPlaceholder,
    DatePipe,
    ItemCard,
    HobbyGenres,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (popular().length && look.shows('POPULAR')) {
        <section aria-labelledby="popular-title">
          <div class="title">
            <h2 id="popular-title">{{ t('hobbyHome.popular') }}</h2>
            <a mat-button [routerLink]="['/h', hobby(), 'catalog']">{{ t('hobbyHome.all') }}</a>
          </div>
          <div class="rail">
            @for (i of popular(); track i.id) {
              <hc-item-card [item]="i" />
            }
          </div>
        </section>
      }

      @if (look.shows('GENRES')) {
        <hc-hobby-genres [hobby]="hobby()" [types]="types()" [items]="popular()" />
      }

      @if (upcoming().length && look.shows('UPCOMING')) {
        <section aria-labelledby="upcoming-title">
          <div class="title">
            <h2 id="upcoming-title">{{ t('hobbyHome.upcoming') }}</h2>
            <a mat-button [routerLink]="['/h', hobby(), 'releases']">{{ t('hobbyHome.all') }}</a>
          </div>
          <div class="rail">
            @for (i of upcoming(); track i.id) {
              <div class="dated">
                <hc-item-card [item]="i" />
                <span class="when"
                  ><mat-icon aria-hidden="true">event</mat-icon
                  >{{ i.releaseDate | date: 'd MMM' : undefined : language.current() }}</span
                >
              </div>
            }
          </div>
        </section>
      }

      @if (newest().length && look.shows('NEWEST')) {
        <section aria-labelledby="newest-title">
          <div class="title">
            <h2 id="newest-title">{{ t('hobbyHome.newest') }}</h2>
            <a
              mat-button
              [routerLink]="['/h', hobby(), 'catalog']"
              [queryParams]="{ sort: 'createdAt,desc' }"
              >{{ t('hobbyHome.all') }}</a
            >
          </div>
          <div class="rail">
            @for (i of newest(); track i.id) {
              <hc-item-card [item]="i" />
            }
          </div>
        </section>
      }

      @if (news().length && look.shows('NEWS')) {
        <section aria-labelledby="news-title">
          <div class="title">
            <h2 id="news-title">{{ t('hobbyHome.news') }}</h2>
            <a mat-button [routerLink]="['/h', hobby(), 'news']">{{ t('hobbyHome.all') }}</a>
          </div>
          <div class="news">
            @for (n of news(); track n.id) {
              <a [href]="n.url" target="_blank" rel="noopener noreferrer">
                @if (n.imageUrl && !quality.saver() && !broken().has(n.id)) {
                  <img
                    [src]="n.imageUrl"
                    alt=""
                    loading="lazy"
                    referrerpolicy="no-referrer"
                    (error)="fail(n.id)"
                  />
                }
                <span>
                  <strong>{{ n.title }}</strong>
                  <small
                    >{{ n.source }} ·
                    {{ n.publishedAt | date: 'mediumDate' : undefined : language.current() }}</small
                  >
                </span>
              </a>
            }
          </div>
        </section>
      }

      <div class="pair">
        @if (communities().length && look.shows('COMMUNITIES')) {
          <section aria-labelledby="communities-title">
            <div class="title">
              <h2 id="communities-title">{{ t('hobbyHome.communities') }}</h2>
              <a mat-button [routerLink]="['/h', hobby(), 'community']">{{ t('hobbyHome.all') }}</a>
            </div>
            @for (c of communities(); track c.id) {
              <a class="row" [routerLink]="['/c', c.slug]">
                @if (c.avatarUrl) {
                  <img class="round" [src]="c.avatarUrl | smallImage" alt="" loading="lazy" />
                } @else {
                  <mat-icon aria-hidden="true">forum</mat-icon>
                }
                <span>
                  <strong>{{ c.name }}</strong>
                  <small>{{ t('hobbyHome.members', { count: c.memberCount }) }}</small>
                </span>
              </a>
            }
          </section>
        }
        @if (people().length && look.shows('PEOPLE')) {
          <section aria-labelledby="people-title">
            <div class="title">
              <h2 id="people-title">{{ t('people.likeYou') }}</h2>
              <a mat-button routerLink="/friends">{{ t('hobbyHome.all') }}</a>
            </div>
            @for (p of people(); track p.username) {
              <a class="row" [routerLink]="['/u', p.username]">
                <hc-avatar
                  [url]="p.avatarUrl"
                  [frame]="p.avatarFrame"
                  [name]="p.displayName || p.username"
                  [size]="44"
                />
                <span>
                  <strong>{{ p.displayName || p.username }}</strong>
                  <small>{{ t('people.shared', { count: p.shared }) }} · {{ titles(p) }}</small>
                </span>
              </a>
            }
          </section>
        }
        @if (listings().length && look.shows('MARKET')) {
          <section aria-labelledby="market-title">
            <div class="title">
              <h2 id="market-title">{{ t('hobbyHome.market') }}</h2>
              <a mat-button [routerLink]="['/h', hobby(), 'marketplace']">{{
                t('hobbyHome.all')
              }}</a>
            </div>
            @for (l of listings(); track l.id) {
              <a class="row" [routerLink]="['/marketplace', l.id]">
                <span class="thumb">
                  @if (l.photoUrl || l.item.coverUrl) {
                    <img [src]="l.photoUrl || l.item.coverUrl" alt="" loading="lazy" />
                  } @else {
                    <hc-cover-placeholder [title]="l.item.title" [hobby]="hobby()" />
                  }
                </span>
                <span>
                  <strong>{{ l.item.title }}</strong>
                  <small>{{ price(l) || t('market.types.TRADE') }}</small>
                </span>
              </a>
            }
          </section>
        }
      </div>
    </ng-container>
  `,
  styleUrl: './hobby-discover.scss',
})
export class HobbyDiscover {
  protected readonly look = inject(AppearanceService);
  private readonly api = inject(Api);
  private readonly saved = inject(SavedCopies);
  protected readonly quality = inject(NetworkQuality);
  private readonly navigation = inject(NavigationService);
  protected readonly language = inject(LanguageService);

  readonly hobby = input.required<string>();
  readonly section = input<HobbySectionNav | null>(null);
  /** Tipos de contenido que se ven aquí (en Anime, solo el suyo). */
  readonly types = input<ContentTypeView[]>([]);
  /** Portadas de lo más popular: el fondo de la cabecera. */
  readonly covers = output<string[]>();

  protected readonly popular = signal<ItemCardView[]>([]);
  protected readonly upcoming = signal<ItemCardView[]>([]);
  protected readonly newest = signal<ItemCardView[]>([]);
  protected readonly news = signal<NewsView[]>([]);
  protected readonly communities = signal<CommunitySummaryView[]>([]);
  protected readonly listings = signal<ListingSummaryView[]>([]);
  protected readonly people = signal<AlikePersonView[]>([]);
  protected readonly broken = signal(new Set<string>());

  constructor() {
    effect(() => {
      const hobby = this.hobby();
      const section = this.section();
      this.language.current();
      untracked(() => this.load(hobby, section));
    });
  }

  private load(hobby: string, section: HobbySectionNav | null): void {
    const code = section?.code;
    const items = {
      hobby,
      type: section?.contentType,
      attr: section ? [`${section.attribute}:${section.code}`] : undefined,
      size: RAIL,
    };
    const has = (end: string) => this.navigation.hobbyHas(hobby, end);
    const here = () => this.hobby() === hobby && this.section()?.code === code;
    /** Pinta lo que llega si seguimos en el mismo sitio; un bloque que falla no sale. */
    const show = <P, T, L>(
      wanted: boolean,
      fn: ApiFnRequired<P, T> | ApiFnOptional<P, T>,
      params: P,
      set: (list: L[]) => void,
      list: (answer: T) => L[],
    ): void => {
      set([]);
      if (!wanted) return;
      this.saved
        .load(fn, params, (answer) => {
          if (here()) set(list(answer));
        })
        .catch(() => undefined);
    };
    const place = { hobby, section: code, size: 4 };

    show(
      true,
      searchItems,
      items,
      (list: ItemCardView[]) => {
        this.popular.set(list);
        this.covers.emit(list.flatMap((i) => (i.coverUrl ? [i.coverUrl] : [])).slice(0, 6));
      },
      (p) => p.content,
    );
    show(
      true,
      searchItems,
      { ...items, sort: 'createdAt,desc' },
      (list: ItemCardView[]) => this.newest.set(list),
      // Con un catálogo pequeño serían los mismos que arriba
      (p) => (p.totalElements > RAIL ? p.content : []),
    );
    this.upcoming.set([]);
    if (has('/releases')) {
      this.coming(hobby, code)
        .then((list) => {
          if (here()) this.upcoming.set(list);
        })
        .catch(() => undefined);
    }
    show(
      has('/news'),
      listNews,
      place,
      (l: NewsView[]) => this.news.set(l),
      (p) => p.content,
    );
    // Con mala red, lo de los demás espera a lo propio
    this.quality.later(() => {
      if (!here()) return;
      show(
        has('/community'),
        searchCommunities,
        place,
        (l: CommunitySummaryView[]) => this.communities.set(l),
        (p) => p.content,
      );
      show(
        true,
        listPeopleLikeMe,
        { hobby, section: code },
        (l: AlikePersonView[]) => this.people.set(l),
        (l) => l.slice(0, 4),
      );
      show(
        has('/marketplace'),
        searchListings,
        place,
        (l: ListingSummaryView[]) => this.listings.set(l),
        (p) => p.content,
      );
    });
  }

  /** Lo que sale desde hoy: este mes y, si es poco, el que viene. */
  private async coming(slug: string, section: string | undefined): Promise<ItemCardView[]> {
    const now = new Date();
    const today = day(now);
    const month = (add: number) =>
      day(new Date(now.getFullYear(), now.getMonth() + add, 1)).slice(0, 7);
    const list = (
      await this.api.invoke(listHobbyReleases, { slug, section, month: month(0) })
    ).filter((i) => (i.releaseDate ?? '') >= today);
    if (list.length < 6) {
      list.push(...(await this.api.invoke(listHobbyReleases, { slug, section, month: month(1) })));
    }
    return list
      .sort((a, b) => (a.releaseDate ?? '').localeCompare(b.releaseDate ?? ''))
      .slice(0, RAIL);
  }

  protected titles(p: AlikePersonView): string {
    return p.items.map((i) => i.title).join(', ');
  }

  protected price(l: ListingSummaryView): string {
    if (l.priceCents == null) return '';
    return new Intl.NumberFormat(this.language.current(), {
      style: 'currency',
      currency: l.currency,
    }).format(l.priceCents / 100);
  }

  protected fail(id: string): void {
    this.broken.update((s) => new Set(s).add(id));
  }
}

/** Fecha local en formato ISO (yyyy-MM-dd). */
function day(d: Date): string {
  const two = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${two(d.getMonth() + 1)}-${two(d.getDate())}`;
}
