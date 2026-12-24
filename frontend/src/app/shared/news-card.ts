import { NetworkQuality } from '../core/network/network-quality';
import { Component, computed, inject, input, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../api/api';
import { summarizeNews } from '../api/fn/news-controller/summarize-news';
import { NewsView } from '../api/models/news-view';
import { AiStatus } from '../core/ai/ai-status';
import { problemKey } from '../core/errors/problem';
import { LanguageService } from '../core/i18n/language.service';

/**
 * Noticia importada (ADR-048): enlaza a la web original en otra pestaña; la imagen se
 * carga desde la fuente sin enviar la página de origen.
 */
@Component({
  selector: 'hc-news-card',
  imports: [DatePipe, RouterLink, MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <article
        class="news"
        [class.compact]="compact()"
        [class.lead]="lead()"
        [class.hidable]="canHide()"
      >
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
          <a class="title" [href]="news().url" target="_blank" rel="noopener noreferrer">
            {{ news().title
            }}<mat-icon inline class="ext" [attr.aria-label]="t('news.external')"
              >open_in_new</mat-icon
            >
          </a>
          <p class="meta">
            {{ news().source }} ·
            {{ news().publishedAt | date: 'mediumDate' : undefined : language.current() }}
            @if (news().language !== language.current()) {
              · <span class="lang">{{ news().language.toUpperCase() }}</span>
            }
          </p>
        </div>
        <div class="rest">
          @if (news().summary && !compact()) {
            <p class="summary">{{ news().summary }}</p>
          }
          @if (!compact() && ai.available('NEWS_SUMMARY')) {
            @if (points(); as list) {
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
            } @else if (ai.allowed()) {
              <button mat-button class="summarize" (click)="summarize()" [disabled]="summarizing()">
                <mat-icon>auto_awesome</mat-icon
                >{{ summarizing() ? t('news.summarizing') : t('news.summarize') }}
              </button>
            } @else {
              <a
                mat-button
                class="summarize"
                routerLink="/upgrade"
                [queryParams]="{ feature: 'ai.assist' }"
              >
                <mat-icon>auto_awesome</mat-icon>{{ t('news.summarizePremium') }}
              </a>
            }
          }
          @if ((news().items.length || canHide()) && !compact()) {
            <p class="items">
              @for (g of tags(); track g.title) {
                <span class="tag">
                  @if (g.ids.length === 1) {
                    <a [routerLink]="['/h', g.hobby, 'items', g.ids[0]]"
                      ><mat-icon inline>sell</mat-icon>{{ g.title }}</a
                    >
                  } @else {
                    <!-- Varias cartas o ediciones con el mismo nombre: una etiqueta que lleva a todas -->
                    <a
                      [routerLink]="['/h', g.hobby, 'catalog']"
                      [queryParams]="{ q: g.title }"
                      [attr.aria-label]="t('news.allNamed', { title: g.title })"
                      ><mat-icon inline>sell</mat-icon>{{ g.title }}</a
                    >
                  }
                  @if (canHide()) {
                    <button
                      type="button"
                      (click)="unlink.emit({ news: news(), itemIds: g.ids })"
                      [attr.aria-label]="t('news.unlink') + ': ' + g.title"
                    >
                      <mat-icon>close</mat-icon>
                    </button>
                  }
                </span>
              }
              @if (canHide()) {
                <button mat-button class="link" (click)="link.emit(news())">
                  <mat-icon>add_link</mat-icon>{{ t('news.link') }}
                </button>
              }
            </p>
          }
        </div>
        @if (canHide()) {
          <button
            mat-icon-button
            class="hide"
            (click)="hide.emit(news())"
            [attr.aria-label]="t('news.hide')"
          >
            <mat-icon>visibility_off</mat-icon>
          </button>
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
    .summarize {
      margin: 4px 0;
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
    /* Sin imagen, el botón de ocultar no puede tapar el título */
    .hidable:not(:has(.thumb)) .heading {
      padding-right: 56px;
    }
    .news.lead {
      grid-template: minmax(280px, 1fr) auto / minmax(0, 1fr);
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
        padding: 16px;
        color: rgb(255 255 255 / 0.14);
        background: linear-gradient(
          135deg,
          color-mix(in srgb, var(--mat-sys-primary) 45%, #0b0d16),
          #0b0d16
        );
        mat-icon {
          width: 120px;
          height: 120px;
          font-size: 120px;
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
        font: var(--mat-sys-title-large);
      }
      .meta,
      .ext {
        color: rgb(255 255 255 / 0.86);
      }
      .rest {
        padding: 4px 18px 14px;
      }
      .hide {
        top: 6px;
        right: 6px;
      }
    }
    @container (max-width: 460px) {
      .news:not(.lead) {
        .thumb {
          grid-row: 1;
          img {
            width: 88px;
            height: 72px;
          }
        }
        .rest {
          grid-column: 1 / -1;
        }
      }
      .news.lead {
        grid-template-rows: minmax(220px, 1fr) auto;
        .title {
          font: var(--mat-sys-title-medium);
        }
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
    .ext {
      font-size: 14px;
      margin-left: 4px;
      color: var(--mat-sys-on-surface-variant);
      vertical-align: middle;
    }
    .meta {
      margin: 4px 0 0;
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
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
      a {
        display: inline-flex;
        align-items: center;
        gap: 4px;
        padding: 6px 10px;
        color: inherit;
        text-decoration: none;
      }
      button {
        display: grid;
        place-items: center;
        width: 28px;
        height: 28px;
        padding: 0;
        border: 0;
        background: none;
        color: inherit;
        cursor: pointer;
        border-radius: var(--hc-control-radius);
        &:hover {
          background: color-mix(in srgb, currentColor 16%, transparent);
        }
        mat-icon {
          width: 16px;
          height: 16px;
          font-size: 16px;
          line-height: 16px;
        }
      }
    }
    /* El texto del botón, alineado con el titular */
    .items .link {
      margin-left: -12px;
    }
    .hide {
      position: absolute;
      top: 20px;
      right: 4px;
      background: color-mix(in srgb, var(--mat-sys-surface) 82%, transparent);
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
