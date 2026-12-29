import { NetworkQuality } from '../core/network/network-quality';
import { Component, computed, inject, input, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../api/api';
import { summarizeNews } from '../api/fn/news-controller/summarize-news';
import { NewsView } from '../api/models/news-view';
import { AiStatus } from '../core/ai/ai-status';
import { problemKey } from '../core/errors/problem';
import { LanguageService } from '../core/i18n/language.service';
import { shareLink } from './files';
import { AgoPipe } from './forum-bits';

/**
 * Noticia importada (ADR-048): enlaza a la web original en otra pestaña; la imagen se
 * carga desde la fuente sin enviar la página de origen.
 */
@Component({
  selector: 'hc-news-card',
  imports: [
    AgoPipe,
    DatePipe,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <article class="news" [class.compact]="compact()" [class.lead]="lead()">
        @if (lead()) {
          <span class="blank"><mat-icon aria-hidden="true">newspaper</mat-icon></span>
        }
        @if (news().imageUrl && !compact() && !quality.saver()) {
          <a
            class="thumb"
            [href]="news().url"
            target="_blank"
            rel="noopener noreferrer"
            tabindex="-1"
            aria-hidden="true"
          >
            <img
              [src]="news().imageUrl"
              alt=""
              loading="lazy"
              referrerpolicy="no-referrer"
              (error)="hideImage($event)"
            />
          </a>
        }
        <div class="heading">
          <a class="title" [href]="news().url" target="_blank" rel="noopener noreferrer"
            >{{ news().title }}<span class="hc-sr-only"> ({{ t('news.external') }})</span></a
          >
          <div class="meta">
            <span class="from">
              <!-- Se cita siempre, con enlace a la noticia original (ADR-367) -->
              <a class="source" [href]="news().url" target="_blank" rel="noopener noreferrer"
                >{{ t('news.source') }}: <b>{{ news().source }}</b><mat-icon
                  inline
                  aria-hidden="true"
                  >open_in_new</mat-icon
                ></a
              >
              <time
                [attr.datetime]="news().publishedAt"
                [title]="news().publishedAt | date: 'medium' : undefined : language.current()"
                >{{ news().publishedAt | ago }}</time
              >
              @if (news().language !== language.current()) {
                <span class="lang">{{ news().language.toUpperCase() }}</span>
              }
            </span>
            @if (!compact()) {
              <!-- Todo lo que se puede hacer con ella, en un solo botón (ADR-289) -->
              <button
                mat-icon-button
                class="more"
                [matMenuTriggerFor]="menu"
                [attr.aria-label]="t('news.options')"
              >
                <mat-icon>more_vert</mat-icon>
              </button>
              <mat-menu #menu="matMenu" xPosition="before">
                <ng-template matMenuContent>
                  <button mat-menu-item (click)="share()">
                    <mat-icon>share</mat-icon>{{ t('news.share') }}
                  </button>
                  @if (ai.available('NEWS_SUMMARY') && !points()) {
                    @if (ai.allowed()) {
                      <button mat-menu-item (click)="summarize()" [disabled]="summarizing()">
                        <mat-icon>auto_awesome</mat-icon>{{ t('news.summarize') }}
                      </button>
                    } @else {
                      <a
                        mat-menu-item
                        routerLink="/upgrade"
                        [queryParams]="{ feature: 'ai.assist' }"
                      >
                        <mat-icon>auto_awesome</mat-icon>{{ t('news.summarizePremium') }}
                      </a>
                    }
                  }
                  @if (canHide()) {
                    <button mat-menu-item (click)="link.emit(news())">
                      <mat-icon>add_link</mat-icon>{{ t('news.link') }}
                    </button>
                    @for (g of tags(); track g.title) {
                      <button mat-menu-item (click)="unlink.emit({ news: news(), itemIds: g.ids })">
                        <mat-icon>link_off</mat-icon>{{ t('news.unlink') }}: {{ g.title }}
                      </button>
                    }
                    <button mat-menu-item (click)="hide.emit(news())">
                      <mat-icon>visibility_off</mat-icon>{{ t('news.hide') }}
                    </button>
                  }
                </ng-template>
              </mat-menu>
            }
          </div>
        </div>
        @if (!compact()) {
          <div class="rest">
            @if (news().summary) {
              <p class="summary">{{ news().summary }}</p>
            }
            @if (summarizing()) {
              <p class="ai-label" role="status">
                <mat-icon inline>auto_awesome</mat-icon>{{ t('news.summarizing') }}
              </p>
            } @else if (points(); as list) {
              <div class="ai-summary">
                <p class="ai-label">
                  <mat-icon inline>auto_awesome</mat-icon>{{ t('news.aiSummary') }}
                </p>
                <ul>
                  @for (p of list; track $index) {
                    <li>{{ p }}</li>
                  }
                </ul>
              </div>
            }
            @if (tags().length) {
              <p class="items">
                @for (g of tags(); track g.title) {
                  @if (g.ids.length === 1) {
                    <a class="tag" [routerLink]="['/h', g.hobby, 'items', g.ids[0]]"
                      ><mat-icon inline>sell</mat-icon>{{ g.title }}</a
                    >
                  } @else {
                    <!-- Varias cartas o ediciones con el mismo nombre: una etiqueta que lleva a todas -->
                    <a
                      class="tag"
                      [routerLink]="['/h', g.hobby, 'catalog']"
                      [queryParams]="{ q: g.title }"
                      [attr.aria-label]="t('news.allNamed', { title: g.title })"
                      ><mat-icon inline>sell</mat-icon>{{ g.title }}</a
                    >
                  }
                }
              </p>
            }
          </div>
        }
      </article>
    </ng-container>
  `,
  styles: `
    .ai-summary {
      margin: 8px 0;
      padding: 8px 12px;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface-container);
      ul {
        margin: 4px 0 0;
        padding-left: 20px;
      }
    }
    .ai-label {
      margin: 0;
      font: var(--mat-sys-label-medium);
      color: var(--mat-sys-on-surface-variant);
      display: flex;
      align-items: center;
      gap: 4px;
    }
    :host {
      display: block;
      min-width: 0;
      container-type: inline-size;
    }
    /* En lista, un titular con su miniatura al lado; «lead», la noticia de portada (ADR-275) */
    .news {
      position: relative;
      height: 100%;
      box-sizing: border-box;
      display: grid;
      grid-template: auto 1fr / minmax(0, 1fr) auto;
      column-gap: 16px;
      padding: 16px 0;
      border-top: 1px solid var(--mat-sys-outline-variant);
    }
    .news.compact {
      height: auto;
      padding: 8px 0;
      border-top: 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .news:not(:has(.thumb)) {
      column-gap: 0;
    }
    .heading,
    .rest {
      grid-column: 1;
      min-width: 0;
    }
    .rest {
      display: flex;
      flex-direction: column;
      align-items: flex-start;
    }
    .thumb {
      grid-area: 1 / 2 / span 2;
      img {
        display: block;
        width: 132px;
        height: 100px;
        object-fit: cover;
        border-radius: var(--hc-radius-sm);
        background: var(--mat-sys-surface-container);
      }
    }
    .news.lead {
      grid-template: minmax(var(--news-height, 280px), 1fr) auto / minmax(0, 1fr);
      padding: 0;
      overflow: hidden;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      .blank,
      .thumb,
      .heading {
        grid-area: 1 / 1;
      }
      /* Siempre oscuro, con cualquier tema: el titular va en blanco encima */
      .blank {
        overflow: hidden;
        display: grid;
        place-items: start center;
        padding: 24px 16px 0;
        color: rgb(255 255 255 / 0.14);
        background: linear-gradient(
          135deg,
          color-mix(in srgb, var(--mat-sys-primary) 45%, #0b0d16),
          #0b0d16
        );
        mat-icon {
          width: 96px;
          height: 96px;
          font-size: 96px;
        }
      }
      .thumb {
        position: relative;
        overflow: hidden;
        img {
          position: absolute;
          inset: 0;
          width: 100%;
          height: 100%;
          border-radius: 0;
          transition: scale 0.4s ease;
        }
        &:hover img {
          scale: 1.04;
        }
      }
      .heading {
        position: relative;
        align-self: end;
        padding: 44px 18px 16px;
        color: #fff;
        background: linear-gradient(transparent, rgb(6 8 14 / 0.68) 40px, rgb(6 8 14 / 0.88));
      }
      .title {
        font: var(--news-title, var(--mat-sys-title-large));
      }
      .meta {
        color: rgb(255 255 255 / 0.86);
      }
      .rest {
        padding: 4px 18px 14px;
        &:empty {
          display: none;
        }
      }
      .summary {
        display: -webkit-box;
        -webkit-line-clamp: 2;
      }
    }
    @media (prefers-reduced-motion: reduce) {
      .news.lead .thumb img {
        transition: none;
      }
    }
    .title {
      font: var(--mat-sys-title-medium);
      color: inherit;
      text-decoration: none;
      overflow-wrap: anywhere;
      &:hover {
        text-decoration: underline;
      }
    }
    .compact .title {
      font: var(--mat-sys-title-small);
    }
    .meta {
      display: flex;
      align-items: center;
      gap: 8px;
      margin-top: 4px;
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
      .from {
        flex: 1;
        min-width: 0;
      }
      .from {
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        gap: 2px 8px;
      }
      .source {
        display: inline-flex;
        flex-wrap: wrap;
        align-items: center;
        gap: 0 4px;
        color: inherit;
        text-decoration: underline;
        text-underline-offset: 2px;
        overflow-wrap: anywhere;
      }
      b {
        font-weight: 500;
      }
      .more {
        flex: none;
        margin-right: -8px;
        --mat-icon-button-icon-color: currentColor;
      }
    }
    .lang {
      font: var(--mat-sys-label-small);
      padding: 0 4px;
      border-radius: var(--hc-radius-sm);
      border: 1px solid var(--mat-sys-outline-variant);
    }
    .summary {
      margin: 8px 0 0;
      display: -webkit-box;
      -webkit-line-clamp: 3;
      -webkit-box-orient: vertical;
      overflow: hidden;
    }
    .items {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 6px;
      margin: auto 0 0;
      padding-top: 10px;
    }
    .tag {
      display: inline-flex;
      align-items: center;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      font: var(--mat-sys-label-medium);
      gap: 4px;
      padding: 6px 10px;
      text-decoration: none;
    }
    /* En el móvil, como un lector de noticias (ADR-289): la foto entera arriba y el titular debajo,
       no encima; las demás, titular y foto cuadrada. */
    @container (max-width: 460px) {
      .news {
        padding: 14px 0 6px;
        column-gap: 14px;
        .summary {
          display: none;
        }
        .rest {
          grid-column: 1 / -1;
        }
        .items {
          padding: 2px 0 8px;
        }
      }
      .news:not(.lead, .compact) {
        .heading {
          display: flex;
          flex-direction: column;
          justify-content: space-between;
        }
        .thumb {
          grid-row: 1;
          img {
            width: 104px;
            height: 104px;
          }
        }
      }
    }
    /* Solo en el móvil: en el ordenador, una principal estrecha sigue con el titular en la foto */
    @media (max-width: 599px) {
      .news.lead {
        grid-template: auto auto 1fr / minmax(0, 1fr);
        overflow: visible;
        border: 0;
        border-radius: 0;
        background: none;
        .blank {
          display: none;
        }
        .thumb {
          grid-area: 1 / 1;
          aspect-ratio: 16 / 9;
          margin-bottom: 12px;
          border-radius: var(--hc-radius);
          overflow: hidden;
          img {
            position: static;
            width: 100%;
            height: 100%;
            border-radius: 0;
          }
        }
        .heading {
          grid-area: 2 / 1;
          padding: 0;
          color: inherit;
          background: none;
        }
        .rest {
          grid-area: 3 / 1;
          padding: 0;
        }
        .meta {
          color: var(--mat-sys-on-surface-variant);
        }
        .title {
          font: var(--mat-sys-headline-small);
          font-weight: 600;
        }
        .summary {
          display: -webkit-box;
          margin: 0 0 8px;
          color: var(--mat-sys-on-surface-variant);
        }
      }
    }
  `,
})
export class NewsCard {
  protected readonly language = inject(LanguageService);
  protected readonly ai = inject(AiStatus);
  private readonly api = inject(Api);
  protected readonly quality = inject(NetworkQuality);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  /** Resumen con IA (Premium, ADR-063), en el idioma del usuario. */
  protected readonly points = signal<string[] | null>(null);
  protected readonly summarizing = signal(false);

  protected async summarize(): Promise<void> {
    this.summarizing.set(true);
    try {
      const r = await this.api.invoke(summarizeNews, { id: this.news().id });
      this.points.set(r.points);
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
    } finally {
      this.summarizing.set(false);
    }
  }

  protected async share(): Promise<void> {
    const { title, url } = this.news();
    try {
      if (await shareLink(title, url)) return;
      await navigator.clipboard.writeText(url);
      this.snack.open(this.i18n.translate('news.copied'), undefined, { duration: 3000 });
    } catch {
      // Sin permiso para copiar: nada que hacer
    }
  }

  readonly news = input.required<NewsView>();
  /** Solo título, fuente y fecha (ficha de item). */
  readonly compact = input(false);
  /** La noticia de portada: a lo grande, con el titular sobre su imagen. */
  readonly lead = input(false);
  readonly canHide = input(false);
  readonly hide = output<NewsView>();
  /** Gestión (news.manage): relacionar a mano con un item o quitar una relación. */
  readonly link = output<NewsView>();
  readonly unlink = output<{ news: NewsView; itemIds: string[] }>();
  /** Una etiqueta por nombre: «Charizard» son muchas cartas, pero se lee una vez. */
  protected readonly tags = computed(() => {
    const out = new Map<string, { title: string; hobby: string; ids: string[] }>();
    for (const i of this.news().items) {
      const seen = out.get(i.title);
      if (seen) seen.ids.push(i.id);
      else out.set(i.title, { title: i.title, hobby: i.hobby, ids: [i.id] });
    }
    return [...out.values()];
  });

  /** Imagen rota en la fuente: se quita la miniatura en vez de mostrar el icono roto. */
  protected hideImage(event: Event): void {
    (event.target as HTMLElement).parentElement?.remove();
  }
}
