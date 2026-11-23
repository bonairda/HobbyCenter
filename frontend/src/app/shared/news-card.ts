import { Component, inject, input, output } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { NewsView } from '../api/models/news-view';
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
      <article class="news" [class.compact]="compact()">
        @if (news().imageUrl && !compact()) {
          <a class="thumb" [href]="news().url" target="_blank" rel="noopener noreferrer" tabindex="-1" aria-hidden="true">
            <img [src]="news().imageUrl" alt="" loading="lazy" referrerpolicy="no-referrer" (error)="hideImage($event)" />
          </a>
        }
        <div class="body">
          <a class="title" [href]="news().url" target="_blank" rel="noopener noreferrer">
            {{ news().title }}<mat-icon inline class="ext" [attr.aria-label]="t('news.external')">open_in_new</mat-icon>
          </a>
          <p class="meta">
            {{ news().source }} · {{ news().publishedAt | date: 'mediumDate' : undefined : language.current() }}
            @if (news().language !== language.current()) {
              · <span class="lang">{{ news().language.toUpperCase() }}</span>
            }
          </p>
          @if (news().summary && !compact()) {
            <p class="summary">{{ news().summary }}</p>
          }
          @if ((news().items.length || canHide()) && !compact()) {
            <p class="items">
              @for (i of news().items; track i.id) {
                <a class="chip" [routerLink]="['/h', i.hobby, 'items', i.id]"><mat-icon inline>sell</mat-icon>{{ i.title }}</a>
                @if (canHide()) {
                  <button mat-icon-button class="unlink" (click)="unlink.emit({ news: news(), itemId: i.id })" [attr.aria-label]="t('news.unlink')">
                    <mat-icon>close</mat-icon>
                  </button>
                }
              }
              @if (canHide()) {
                <button mat-button class="link" (click)="link.emit(news())"><mat-icon>add_link</mat-icon>{{ t('news.link') }}</button>
              }
            </p>
          }
        </div>
        @if (canHide()) {
          <button mat-icon-button class="hide" (click)="hide.emit(news())" [attr.aria-label]="t('news.hide')">
            <mat-icon>visibility_off</mat-icon>
          </button>
        }
      </article>
    </ng-container>
  `,
  styles: `
    .news {
      display: flex;
      gap: 16px;
      padding: 16px 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      align-items: flex-start;
    }
    .news.compact {
      padding: 8px 0;
    }
    .thumb {
      flex: 0 0 auto;
      img {
        width: 160px;
        height: 100px;
        object-fit: cover;
        border-radius: 12px;
        display: block;
        background: var(--mat-sys-surface-container);
      }
    }
    .body {
      flex: 1;
      min-width: 0;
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
      border-radius: 4px;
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
      gap: 6px;
      margin: 8px 0 0;
    }
    .chip {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      padding: 2px 10px;
      border-radius: 8px;
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      font: var(--mat-sys-label-medium);
      text-decoration: none;
    }
    @media (max-width: 600px) {
      .thumb img {
        width: 96px;
        height: 72px;
      }
    }
  `,
})
export class NewsCard {
  protected readonly language = inject(LanguageService);
  readonly news = input.required<NewsView>();
  /** Solo título, fuente y fecha (ficha de item). */
  readonly compact = input(false);
  readonly canHide = input(false);
  readonly hide = output<NewsView>();
  /** Gestión (news.manage): relacionar a mano con un item o quitar una relación. */
  readonly link = output<NewsView>();
  readonly unlink = output<{ news: NewsView; itemId: string }>();

  /** Imagen rota en la fuente: se quita la miniatura en vez de mostrar el icono roto. */
  protected hideImage(event: Event): void {
    ((event.target as HTMLElement).parentElement as HTMLElement).style.display = 'none';
  }
}
