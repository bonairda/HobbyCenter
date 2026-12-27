import { SavedCopies } from '../../core/network/saved-copies';
import { openTranslator, textLanguage, translateHere, translatorUrl } from '../../shared/translate';
import { BackService } from '../../core/navigation/back.service';
import { BackLink } from '../../shared/back-link';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { DropImages } from '../../shared/drop-images';
import { CoverPlaceholder } from '../../shared/cover-placeholder';
import { PriceHistory } from '../../shared/price-history';
import { ItemEditions } from '../../shared/editions';
import { ItemParts } from '../../shared/item-parts';
import { ItemJournal } from '../../shared/journal';
import { SteamItem } from '../../shared/steam';
import { ItemLoans } from '../../shared/loans';
import { ItemCodes } from './item-codes';
import { ItemRelationsEditor } from './item-relations-editor';
import { AuthService } from '../../core/auth/auth.service';
import {
  Component,
  computed,
  effect,
  inject,
  input,
  linkedSignal,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { deleteItem } from '../../api/fn/items-controller/delete-item';
import { getActiveHobby } from '../../api/fn/public-config-controller/get-active-hobby';
import { updateItem } from '../../api/fn/items-controller/update-item';
import { uploadFile } from '../../api/fn/files-controller/upload-file';
import { getItem } from '../../api/fn/items-controller/get-item';
import { refreshItemPrices } from '../../api/fn/integrations-controller/refresh-item-prices';
import { getPublishedSchema } from '../../api/fn/public-config-controller/get-published-schema';
import { listNews } from '../../api/fn/news-controller/list-news';
import { searchListings } from '../../api/fn/marketplace-controller/search-listings';
import { publishItem } from '../../api/fn/admin-items-controller/publish-item';
import { rejectItem } from '../../api/fn/admin-items-controller/reject-item';
import { AttributeView } from '../../api/models/attribute-view';
import { ItemImageRequest } from '../../api/models/item-image-request';
import { listItemSets } from '../../api/fn/sets-controller/list-item-sets';
import { ItemDetailView } from '../../api/models/item-detail-view';
import { LanguageService } from '../../core/i18n/language.service';
import { problemKey } from '../../core/errors/problem';
import { formatAttribute } from '../../shared/attribute-value';
import { ImageViewerService } from '../../shared/image-viewer';
import { ItemCard } from '../../shared/item-card';
import { ItemFriends } from '../../shared/item-friends';
import { RecommendData, RecommendDialog } from '../../shared/recommend';
import { MatDialog } from '@angular/material/dialog';
import { ReportButton } from '../../shared/report-button';
import { NewsCard } from '../../shared/news-card';
import { ItemReviews } from '../../shared/item-reviews';
import { NewsView } from '../../api/models/news-view';
import { ItemActions } from './item-actions';
import { LanguagePrices } from './language-prices';
import { sourceScore } from '../../shared/item-facts';
import { MyItems } from '../../core/collection/my-items.service';
import { HobbyDetailView } from '../../api/models/hobby-detail-view';
import { Dialogs } from '../../shared/dialogs';

const MARKET_PRICES = ['marketPrice', 'marketPriceLow'];
/** Datos para la máquina, que a la persona no le dicen nada. */
const INTERNAL = ['cardmarketId'];
/** Atributos de opciones que salen como etiquetas y llevan al catálogo filtrado. */
const CHIPS = ['genres', 'platforms', 'themes', 'tags'];
type ImageKind = ItemImageRequest['kind'];

interface AttributeRow {
  key: string;
  label: string;
  value: string;
  group: string;
  /** Dirección web, si el dato lo es. */
  href?: string;
}

/** Detalle de item (/h/:hobby/items/:id): atributos, imágenes, relaciones y moderación. */
import { ShopOffers } from '../shop/shop-extras';
import { Loading } from '../../shared/loading';
@Component({
  selector: 'hc-item-detail',
  imports: [
    Loading,
    BackLink,
    CoverPlaceholder,
    DropImages,
    PriceHistory,
    ItemEditions,
    ItemJournal,
    SteamItem,
    ItemLoans,
    ShopOffers,
    ItemCodes,
    RouterLink,
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
    ItemCard,
    ItemActions,
    LanguagePrices,
    ReportButton,
    NewsCard,
    ItemReviews,
    ItemParts,
    ItemFriends,
    ItemRelationsEditor,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (notFound()) {
        <h1>{{ t('notFound.title') }}</h1>
        <p>{{ t('notFound.text') }}</p>
      } @else if (item(); as i) {
        <a
          class="back"
          mat-button
          [hcBack]="['/h', i.hobby, 'catalog', i.contentType]"
          [hcBackWithin]="origin() ?? '/h/' + i.hobby + '/catalog'"
        >
          <mat-icon>arrow_back</mat-icon
          >{{ t(!origin()?.includes('/catalog') && origin() ? 'item.back' : 'item.backToCatalog') }}
        </a>

        @if (i.status !== 'PUBLISHED') {
          <div
            class="notice"
            [class.info]="i.status === 'PENDING_REVIEW'"
            [class.error]="i.status === 'REJECTED'"
          >
            <strong>{{ t('items.status.' + i.status) }}</strong> —
            {{ t('item.statusHelp.' + i.status) }}
            @if (i.reviewNote) {
              <p class="note">{{ t('item.reviewNote') }}: {{ i.reviewNote }}</p>
            }
          </div>
        }

        <div
          class="top"
          [hcDropImages]="i.canEdit && !uploading()"
          [dropLabel]="t('itemForm.dropHere')"
          (dropped)="addImages(i, $event)"
          (refused)="say('errors.unsupported-file-type')"
          [class.has-cover]="!!i.coverUrl"
          [style.--hc-cover]="i.coverUrl ? 'url(' + i.coverUrl + ')' : null"
        >
          <div class="cover">
            @if ((selectedImage() ?? i.coverUrl) && !brokenCover(); as _) {
              <button
                type="button"
                class="enlarge"
                (click)="enlarge(i)"
                [attr.aria-label]="t('viewer.open', { title: i.title })"
              >
                <img
                  [src]="selectedImage() ?? i.coverUrl"
                  [alt]="i.title"
                  (error)="brokenCover.set(true)"
                />
                <mat-icon class="hint" aria-hidden="true">zoom_in</mat-icon>
              </button>
            } @else {
              <hc-cover-placeholder
                [title]="i.title"
                [icon]="i.contentTypeIcon"
                [hobby]="i.hobby"
                [detail]="edition()"
              />
            }
          </div>
          <div class="info">
            <div class="heading">
              <div class="names">
                <span class="type">{{ i.contentTypeName }}</span>
                <h1>{{ i.title }}</h1>
                @if (i.title !== i.originalTitle) {
                  <p class="original">{{ i.originalTitle }}</p>
                }
                @if (i.releaseDate) {
                  <p class="meta"><mat-icon>event</mat-icon>{{ releaseDate() }}</p>
                }
              </div>
              <!-- La nota de la fuente, a la vista (ADR-209) -->
              @if (score(); as s) {
                <div class="score" [style.--hc-score]="s.value">
                  <span class="ring" aria-hidden="true">{{ s.value }}</span>
                  <span
                    ><small>{{ s.label }}</small
                    ><span class="cdk-visually-hidden">{{ s.value }}/100</span></span
                  >
                </div>
              }
              <!-- Lo que vale en el mercado, a la vista y no perdido en la ficha (ADR-174) -->
              @if (market(); as m) {
                <div class="market-price">
                  <span class="label">{{
                    t(i.market?.source === 'TCGPLAYER' ? 'item.marketPriceTcg' : 'item.marketPrice')
                  }}</span>
                  @if (m.price) {
                    <strong>{{ m.price }}</strong>
                  } @else if (m.cheap) {
                    <span class="none">{{ t('item.marketPriceCheap') }}</span>
                  } @else {
                    <span class="none">{{
                      t(priceChecked() ? 'item.marketPriceNone' : 'item.marketPriceLoading')
                    }}</span>
                  }
                  @if (m.low) {
                    <span class="low">{{ t('item.marketPriceFrom', { price: m.low }) }}</span>
                  }
                  @if (m.url) {
                    <a mat-button [href]="m.url" target="_blank" rel="noopener"
                      >{{ t('items.marketLink')
                      }}<mat-icon iconPositionEnd aria-hidden="true">open_in_new</mat-icon></a
                    >
                  }
                </div>
              }
            </div>
            <!-- Primero lo que se hace con él; las etiquetas, después y pocas (ADR-257) -->
            @if (i.status === 'PUBLISHED' && hobbyInfo(); as h) {
              @let ct = contentTypeOf(h, i.contentType);
              <hc-item-actions
                [itemId]="i.id"
                [hobby]="i.hobby"
                [modules]="h.hobby.modules"
                [collectible]="ct?.collectible ?? true"
                [trackable]="ct?.trackable ?? false"
                [contentType]="i.contentType"
                [releaseDate]="i.releaseDate"
                (progressed)="reached.set($event)"
              />
            }
            @if (genres().length) {
              <nav class="genres hc-scroll-chips" [attr.aria-label]="t('hobbyHome.genres')">
                @for (
                  g of allGenres() ? genres() : genres().slice(0, GENRES);
                  track g.key + g.value
                ) {
                  <a
                    [routerLink]="['/h', i.hobby, 'catalog', i.contentType]"
                    [queryParams]="{ attr: g.key + ':' + g.value }"
                    >{{ g.label }}</a
                  >
                }
                @if (!allGenres() && genres().length > GENRES) {
                  <button
                    type="button"
                    [attr.aria-label]="t('item.allGenres')"
                    (click)="allGenres.set(true)"
                  >
                    +{{ genres().length - GENRES }}
                  </button>
                }
              </nav>
            }
            @if (i.categories.length || i.tags.length) {
              <mat-chip-set>
                @for (c of i.categories; track c.id) {
                  <mat-chip highlighted>{{ c.name }}</mat-chip>
                }
                @for (tag of i.tags; track tag.slug) {
                  <mat-chip>#{{ tag.name || tag.slug }}</mat-chip>
                }
              </mat-chip-set>
            }
            @if (market() && i.status === 'PUBLISHED') {
              <hc-language-prices [itemId]="i.id" [url]="market()!.url" />
            }
            @if (rows().length) {
              <!-- La ficha, al lado de la portada: antes ese hueco se quedaba vacío (ADR-175) -->
              <h2 class="facts-title">{{ t('item.attributes') }}</h2>
              <dl class="attrs">
                @for (row of rows(); track row.key) {
                  <div [class.wide]="row.value.length > 48">
                    <dt>{{ row.label }}</dt>
                    <dd>
                      @if (row.href) {
                        <a [href]="row.href" target="_blank" rel="noopener nofollow">{{
                          row.value
                        }}</a>
                      } @else if (setKeys()[row.value]; as key) {
                        <a [routerLink]="['/h', i.hobby, 'lists', key]">{{ row.value }}</a>
                      } @else {
                        {{ row.value }}
                      }
                    </dd>
                  </div>
                }
              </dl>
            }
            @if (localizedDescription(i); as desc) {
              <p class="description">{{ translated() ?? desc }}</p>
              @if (foreign(desc)) {
                <button
                  mat-button
                  type="button"
                  class="translate"
                  [disabled]="translating()"
                  (click)="translate(desc)"
                >
                  <mat-icon>translate</mat-icon>
                  @if (translating() && modelProgress(); as p) {
                    {{ t('item.translatorLoading', { percent: p }) }}
                  } @else {
                    {{ t(translated() ? 'item.showOriginal' : 'item.translate') }}
                  }
                </button>
              }
            }
            <div class="actions">
              @if (i.status === 'PUBLISHED' && auth.isAuthenticated()) {
                <button mat-stroked-button type="button" (click)="recommend(i)">
                  <mat-icon>send</mat-icon>{{ t('recommend.action') }}
                </button>
              }
              @if (i.canEdit) {
                <a mat-stroked-button [routerLink]="['/h', i.hobby, 'items', i.id, 'edit']">
                  <mat-icon>edit</mat-icon>{{ t('common.edit') }}
                </a>
                @if (uploading()) {
                  <span class="muted-text" role="status">{{ t('item.uploadingImages') }}</span>
                }
              }
              @if (i.canModerate && i.status === 'PENDING_REVIEW') {
                <button mat-flat-button (click)="publish()">
                  <mat-icon>check</mat-icon>{{ t('moderation.publish') }}
                </button>
              }
            </div>
            @if (i.canModerate && i.status === 'PENDING_REVIEW') {
              <div class="reject">
                <mat-form-field subscriptSizing="dynamic">
                  <mat-label>{{ t('moderation.reason') }}</mat-label>
                  <input
                    matInput
                    maxlength="500"
                    [value]="reason()"
                    (input)="reason.set($any($event.target).value)"
                  />
                </mat-form-field>
                <button mat-button (click)="reject()">
                  <mat-icon>block</mat-icon>{{ t('moderation.reject') }}
                </button>
              </div>
            }
          </div>
        </div>

        @if (
          i.status === 'PUBLISHED' &&
          hobbyInfo()?.hobby?.modules?.includes('REVIEWS') &&
          (reached() !== null || !auth.isAuthenticated())
        ) {
          <hc-item-parts
            [itemId]="i.id"
            [current]="reached() ?? 0"
            (reach)="actions()?.reach($event)"
          />
        }

        @if (i.images.length) {
          <div class="gallery">
            @if (i.coverUrl) {
              <button
                type="button"
                class="thumb"
                [attr.aria-label]="t('viewer.image', { n: 1 })"
                (click)="selectedImage.set(null); brokenCover.set(false)"
              >
                <img [src]="i.coverUrl" alt="" />
              </button>
            }
            @for (img of i.images; track img.fileId) {
              <button
                type="button"
                class="thumb"
                [attr.aria-label]="t('viewer.image', { n: $index + (i.coverUrl ? 2 : 1) })"
                (click)="selectedImage.set(img.url); brokenCover.set(false)"
              >
                <img [src]="img.url + '?size=thumb'" alt="" />
              </button>
            }
          </div>
        }

        <!-- Debajo, dos columnas: lo mío y dónde conseguirlo a un lado, lo demás al otro (ADR-175) -->
        <div class="below" [class.alone]="!hasMain()">
          <div class="side hc-blocks">
            @if (i.status === 'PUBLISHED' && auth.isAuthenticated()) {
              <hc-item-friends [itemId]="i.id" />
            }
            @if (
              i.status === 'PUBLISHED' &&
              hobbyInfo()?.hobby?.modules?.includes('MARKETPLACE') &&
              sellable(i.contentType)
            ) {
              <div class="market">
                <mat-icon>storefront</mat-icon>
                @if (forSale() > 0) {
                  <a mat-button routerLink="/marketplace" [queryParams]="{ item: i.id }">{{
                    t('market.forSale', { count: forSale() })
                  }}</a>
                } @else {
                  <span class="muted-text">{{ t('market.noneForSale') }}</span>
                }
                @if (myItems.collection().has(i.id)) {
                  <a
                    mat-stroked-button
                    routerLink="/marketplace/sell"
                    [queryParams]="{ item: i.id }"
                    >{{ t('market.sellYours') }}</a
                  >
                }
              </div>
            }

            @if (i.status === 'PUBLISHED') {
              <hc-shop-offers [itemId]="i.id" [title]="i.title" />
            }

            @if (i.status === 'PUBLISHED') {
              <hc-price-history [itemId]="i.id" />
              @if (auth.isAuthenticated()) {
                @if (hobby() === 'gaming') {
                  <hc-steam-item [itemId]="i.id" />
                }
                <hc-item-journal [itemId]="i.id" [itemTitle]="i.title" [hobby]="hobby()" />
                <hc-item-loans [itemId]="i.id" [itemTitle]="i.title" />
              }
              <hc-item-editions [itemId]="i.id" [canAdd]="auth.isAuthenticated()" />
            }

            @if (canEditRelations() && i.status === 'PUBLISHED') {
              <hc-item-codes [itemId]="i.id" />
            }
          </div>
          @if (hasMain()) {
            <div class="more hc-blocks">
              @if (i.relations.length || canEditRelations()) {
                <section>
                  <h2>{{ t('item.relations') }}</h2>
                  @if (canEditRelations()) {
                    <hc-item-relations-editor
                      [itemId]="i.id"
                      [hobby]="hobby()"
                      [relations]="i.relations"
                      (changed)="load(i.id)"
                    />
                  }
                  <div class="grid">
                    @for (r of i.relations; track r.id) {
                      <div>
                        <span class="relation">{{
                          t('relations.' + r.direction + '.' + r.type)
                        }}</span>
                        <hc-item-card [item]="r.item" />
                      </div>
                    }
                  </div>
                </section>
              }
              @if (i.status === 'PUBLISHED' && hobbyInfo()?.hobby?.modules?.includes('REVIEWS')) {
                <hc-item-reviews [itemId]="i.id" [releaseDate]="i.releaseDate" />
              }

              @if (news().length) {
                <section>
                  <h2>{{ t('news.related') }}</h2>
                  <div class="news">
                    @for (n of news(); track n.id) {
                      <hc-news-card [news]="n" [compact]="true" />
                    }
                  </div>
                  @if (newsMore()) {
                    <a mat-button [routerLink]="['/h', i.hobby, 'news']">{{ t('news.more') }}</a>
                  }
                </section>
              }
            </div>
          }
        </div>

        @if (i.status === 'PUBLISHED') {
          <div class="report"><hc-report-button targetType="ITEM" [targetId]="i.id" /></div>
        }
        @if (i.canEdit && i.status !== 'PUBLISHED') {
          <button class="withdraw" mat-button (click)="remove()">
            <mat-icon>delete</mat-icon>{{ t('item.withdraw') }}
          </button>
        }
      } @else {
        <hc-loading />
      }
    </ng-container>
  `,
  styles: `
    .back {
      margin: 0 0 8px -12px;
    }
    .notice.error {
      background: var(--mat-sys-error-container);
      color: var(--mat-sys-on-error-container);
    }
    .note {
      margin: 4px 0 0;
    }
    .top {
      position: relative;
      display: grid;
      grid-template-columns: minmax(200px, 320px) minmax(0, 1fr);
      gap: 24px;
      margin: 16px 0;
      padding: 24px;
      border-radius: var(--hc-radius);
      overflow: hidden;
      isolation: isolate;
      background: var(--mat-sys-surface-container-low);
      /* Fondo con la propia portada difuminada */
      &.has-cover::before {
        content: '';
        position: absolute;
        inset: -40px;
        z-index: -1;
        background: var(--hc-cover) center / cover no-repeat;
        filter: blur(40px) saturate(1.3);
        opacity: 0.35;
      }
      &.has-cover::after {
        content: '';
        position: absolute;
        inset: 0;
        z-index: -1;
        background: linear-gradient(
          90deg,
          transparent 0,
          color-mix(in srgb, var(--mat-sys-surface) 70%, transparent) 60%
        );
      }
    }
    @media (max-width: 767.98px) {
      .top {
        grid-template-columns: minmax(0, 1fr);
        padding: 16px;
        .cover {
          width: min(240px, 70%);
          justify-self: center;
        }
        &:not(.has-cover) .cover {
          width: 140px;
        }
      }
    }
    /* En el móvil, la portada al lado del nombre: lo que se hace con el item, sin bajar (ADR-257) */
    @media (max-width: 599.98px) {
      .top {
        grid-template-columns: minmax(0, 42%) minmax(0, 1fr);
        gap: 0 14px;
        padding: 14px;
        .cover,
        &:not(.has-cover) .cover {
          width: 100%;
          align-self: start;
        }
        .info {
          display: contents;
          > :not(.heading) {
            grid-column: 1 / -1;
            min-width: 0;
          }
        }
        .heading {
          align-content: flex-start;
          margin-bottom: 12px;
          .names {
            flex-basis: 100%;
          }
        }
        h1 {
          font: var(--mat-sys-title-large);
          overflow-wrap: anywhere;
        }
        .market-price {
          padding: 8px 12px;
          a {
            justify-self: start;
            margin-left: -12px;
          }
        }
      }
    }
    /* Sin portada: el hueco es más pequeño y la ficha gana sitio (ADR-114) */
    @media (min-width: 768px) {
      .top:not(.has-cover) {
        grid-template-columns: minmax(140px, 200px) minmax(0, 1fr);
      }
    }
    /* Lo que no llena la portada deja ver el fondo con su color, no una franja blanca */
    .has-cover .cover {
      background: transparent;
    }
    .top:not(.has-cover) {
      .cover {
        align-self: start;
        box-shadow: none;
      }
    }
    .cover {
      position: relative;
      aspect-ratio: 3 / 4;
      border-radius: var(--hc-radius);
      box-shadow: var(--mat-sys-level3);
      overflow: hidden;
      background: var(--mat-sys-surface-container);
      display: flex;
      align-items: center;
      justify-content: center;
      img {
        width: 100%;
        height: 100%;
        object-fit: contain;
      }
      .enlarge {
        width: 100%;
        height: 100%;
        padding: 0;
        border: 0;
        background: none;
        cursor: zoom-in;
      }
      .enlarge:focus-visible {
        outline: 3px solid var(--mat-sys-primary);
        outline-offset: -3px;
      }
      mat-icon.hint {
        position: absolute;
        right: 8px;
        bottom: 8px;
        padding: 6px;
        font-size: 20px;
        width: 20px;
        height: 20px;
        border-radius: 50%;
        color: #fff;
        background: rgb(0 0 0 / 55%);
      }
      mat-icon {
        font-size: 64px;
        width: 64px;
        height: 64px;
        color: var(--mat-sys-outline);
      }
    }
    .type {
      font: var(--mat-sys-label-large);
      color: var(--mat-sys-primary);
    }
    h1 {
      font: var(--mat-sys-headline-medium);
      margin: 4px 0;
    }
    h2 {
      font: var(--mat-sys-title-large);
      margin: 24px 0 12px;
    }
    .original,
    .meta {
      color: var(--mat-sys-on-surface-variant);
      margin: 4px 0 12px;
      display: flex;
      align-items: center;
      gap: 6px;
    }
    .description {
      white-space: pre-line;
      margin: 16px 0;
    }
    .actions {
      display: flex;
      gap: 8px;
      flex-wrap: wrap;
      margin-top: 8px;
      &:empty {
        display: none;
      }
    }
    .reject {
      display: flex;
      align-items: center;
      gap: 8px;
      margin-top: 12px;
      mat-form-field {
        flex: 1;
        max-width: 360px;
      }
    }
    .gallery {
      display: flex;
      gap: 8px;
      flex-wrap: wrap;
    }
    .thumb {
      border: 0;
      padding: 0;
      background: none;
      cursor: pointer;
      img {
        height: 72px;
        border-radius: var(--hc-radius-sm);
      }
    }
    .heading {
      display: flex;
      flex-wrap: wrap;
      align-items: flex-start;
      gap: 12px 24px;
      .names {
        flex: 1 1 280px;
        min-width: 0;
      }
    }
    .score {
      display: flex;
      align-items: center;
      gap: 12px;
      small {
        display: block;
        max-width: 12ch;
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .ring {
      display: grid;
      place-items: center;
      width: 60px;
      height: 60px;
      border-radius: 50%;
      font: var(--mat-sys-title-medium);
      font-variant-numeric: tabular-nums;
      background:
        radial-gradient(closest-side, var(--mat-sys-surface) 82%, transparent 84%),
        conic-gradient(
          var(--hc-hobby-text, var(--mat-sys-primary)) calc(var(--hc-score) * 1%),
          var(--mat-sys-surface-container-highest) 0
        );
    }
    .genres {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin: 16px 0;
      :is(a, button) {
        flex: none;
        cursor: pointer;
        display: inline-flex;
        align-items: center;
        min-height: 32px;
        padding: 0 12px;
        border-radius: var(--hc-control-radius);
        background: color-mix(in srgb, var(--mat-sys-surface) 70%, transparent);
        border: 1px solid var(--mat-sys-outline-variant);
        color: var(--mat-sys-on-surface);
        font: var(--mat-sys-label-large);
        text-decoration: none;
        &:hover {
          border-color: var(--hc-hobby-text, var(--mat-sys-primary));
        }
      }
    }
    .market-price {
      display: grid;
      gap: 2px;
      padding: 12px 20px;
      border-radius: var(--hc-radius);
      background: color-mix(in srgb, var(--mat-sys-surface) 75%, transparent);
      border: 1px solid var(--mat-sys-outline-variant);
      strong {
        font: var(--mat-sys-headline-medium);
        font-variant-numeric: tabular-nums;
      }
      .label,
      .low,
      .none {
        font: var(--mat-sys-body-small);
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .facts-title {
      font: var(--mat-sys-title-medium);
      margin: 20px 0 8px;
    }
    /* Cada dato, su nombre encima: caben varios por fila y el hueco junto a la portada se llena */
    .attrs {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
      gap: 12px 20px;
      margin: 0;
      dt {
        font: var(--mat-sys-body-small);
        color: var(--mat-sys-on-surface-variant);
      }
      dd {
        margin: 0;
        overflow-wrap: anywhere;
      }
      .wide {
        grid-column: 1 / -1;
      }
    }
    @media (max-width: 599.98px) {
      .market-price {
        flex: 1 1 100%;
      }
      .attrs {
        grid-template-columns: repeat(2, minmax(0, 1fr));
      }
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(var(--hc-card-min, 180px), 1fr));
      gap: 16px;
    }
    .relation {
      display: block;
      font: var(--mat-sys-label-medium);
      color: var(--mat-sys-on-surface-variant);
      margin-bottom: 4px;
    }
    .report {
      margin-top: 32px;
    }
    .market {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      align-items: center;
    }
    .below {
      display: grid;
      gap: 16px;
      margin-top: 24px;
      align-items: start;
    }
    @media (min-width: 1100px) {
      .below:not(.alone) {
        grid-template-columns: minmax(0, 1fr) minmax(320px, 400px);
        .side {
          grid-column: 2;
          grid-row: 1;
        }
        .more {
          grid-column: 1;
          grid-row: 1;
        }
      }
    }
    /* Sin reseñas ni relaciones, los bloques se reparten el ancho */
    .below.alone .side {
      grid-template-columns: repeat(auto-fit, minmax(min(320px, 100%), 1fr));
    }
    .muted-text {
      color: var(--mat-sys-on-surface-variant);
    }
    .withdraw {
      margin-top: 32px;
      color: var(--mat-sys-error);
    }
  `,
})
export class ItemDetail {
  /** La pantalla de la que se vino (el escáner, un set, la colección…), para volver a ella. */
  protected readonly origin = signal<string | null>(null);
  private readonly back = inject(BackService);
  private readonly api = inject(Api);
  private readonly saved = inject(SavedCopies);
  protected readonly myItems = inject(MyItems);
  private readonly sections = inject(HobbySections);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  private readonly language = inject(LanguageService);
  private readonly dialogs = inject(Dialogs);
  /** Editar relaciones entre items requiere {@code content.item.write}. */
  protected readonly auth = inject(AuthService);
  protected readonly canEditRelations = computed(() =>
    this.auth.hasPermission('content.item.write'),
  );

  readonly hobby = input.required<string>();
  readonly id = input.required<string>();

  protected readonly item = signal<ItemDetailView | null>(null);
  protected readonly hobbyInfo = signal<HobbyDetailView | null>(null);
  protected readonly schema = signal<AttributeView[]>([]);
  protected readonly notFound = signal(false);
  protected readonly uploading = signal(false);
  protected readonly selectedImage = signal<string | null>(null);
  private readonly viewer = inject(ImageViewerService);
  private readonly dialog = inject(MatDialog);

  /** La portada a pantalla completa, con el resto de imágenes (ADR-137). */
  protected enlarge(i: ItemDetailView): void {
    const current = this.selectedImage() ?? i.coverUrl;
    if (current) {
      this.viewer.open([i.coverUrl, ...i.images.map((x) => x.url)], current, i.title);
    }
  }
  /** Si la imagen no carga, se ve el marcador con las iniciales. */
  protected readonly brokenCover = signal(false);
  protected readonly actions = viewChild(ItemActions);
  /** Por qué episodio o capítulo va; null mientras no se sabe o si no se sigue así. */
  protected readonly reached = signal<number | null>(null);
  protected readonly reason = signal('');
  /** Noticias que mencionan el item (las 5 últimas) y si hay más. */
  protected readonly news = signal<NewsView[]>([]);
  protected readonly newsMore = signal(false);
  /** Hay algo para la columna ancha: relaciones, reseñas o noticias. */
  protected readonly hasMain = computed(() => {
    const i = this.item();
    return (
      !!i &&
      (i.relations.length > 0 ||
        this.canEditRelations() ||
        this.news().length > 0 ||
        (i.status === 'PUBLISHED' && !!this.hobbyInfo()?.hobby.modules.includes('REVIEWS')))
    );
  });
  /** Anuncios activos de este item en el mercado. */
  protected readonly forSale = signal(0);

  protected readonly releaseDate = computed(() => {
    const date = this.item()?.releaseDate;
    return date ? new Date(`${date}T00:00:00`).toLocaleDateString(this.language.current()) : '';
  });

  /** Atributos con valor, en el orden del schema; los que ya no están en él, al final. */
  protected readonly rows = computed<AttributeRow[]>(() => {
    const item = this.item();
    if (!item) return [];
    const lang = this.language.current();
    const yes = this.transloco.translate('common.yes');
    const no = this.transloco.translate('common.no');
    const rows: AttributeRow[] = [];
    const known = new Set<string>();
    for (const attr of this.schema()) {
      known.add(attr.key);
      // El precio va arriba, en grande
      if (MARKET_PRICES.includes(attr.key) || INTERNAL.includes(attr.key)) continue;
      // Géneros, plataformas y nota también van arriba
      if (attr.key === this.score()?.key || CHIPS.includes(attr.key)) continue;
      const value = formatAttribute(attr, item.attributes[attr.key], lang, yes, no);
      if (!value) continue;
      const url = attr.type === 'URL' && /^https?:\/\//i.test(value);
      rows.push({
        key: attr.key,
        label: attr.label,
        value: url ? value.replace(/^https?:\/\/(www\.)?/i, '').replace(/\/$/, '') : value,
        group: attr.groupKey ?? '',
        href: url ? value : undefined,
      });
    }
    for (const [key, raw] of Object.entries(item.attributes)) {
      if (!known.has(key) && !INTERNAL.includes(key) && raw !== null && raw !== undefined) {
        rows.push({
          key,
          label: key,
          value: typeof raw === 'object' ? JSON.stringify(raw) : String(raw),
          group: '',
        });
      }
    }
    return rows;
  });

  /** Géneros y plataformas: cada uno lleva a los demás del catálogo que lo tienen. */
  protected readonly GENRES = 6;
  protected readonly allGenres = linkedSignal({
    source: () => this.item()?.id,
    computation: () => false,
  });
  protected readonly genres = computed(() => {
    const attributes = this.item()?.attributes ?? {};
    return this.schema()
      .filter((a) => CHIPS.includes(a.key) && Array.isArray(attributes[a.key]))
      .flatMap((a) =>
        (attributes[a.key] as string[]).map((value) => ({
          key: a.key,
          value,
          label: a.options.find((o) => o.value === value)?.label ?? value,
        })),
      );
  });
  /** Nota de la fuente de datos, de 0 a 100. */
  protected readonly score = computed(() => {
    const found = sourceScore(this.item()?.attributes);
    const label = this.schema().find((a) => a.key === found?.key)?.label;
    return found && label ? { ...found, label } : null;
  });

  /** Nombre de la expansión o serie → su clave: en la ficha, enlaza con ella. */
  protected readonly setKeys = signal<Record<string, string>>({});

  /** Precio en Cardmarket y desde cuánto; null si este tipo no lo tiene. */
  protected readonly market = computed(() => {
    const item = this.item();
    const schema = this.schema();
    if (!item || !schema.some((a) => a.key === MARKET_PRICES[0])) return null;
    const lang = this.language.current();
    const show = (key: string) => {
      const attr = schema.find((a) => a.key === key);
      return attr ? formatAttribute(attr, item.attributes[key], lang, '', '') : '';
    };
    const price = show(MARKET_PRICES[0]);
    const url = item.market?.url;
    // Vale muy poco: se manda a Cardmarket en vez de enseñar su precio (ADR-187)
    if (item.market && item.market.amountCents == null && price) {
      return { price: '', low: '', cheap: true, url };
    }
    return { price, low: show(MARKET_PRICES[1]), cheap: false, url };
  });
  /** Edición y número de una carta, para la portada de la que no tiene imagen. */
  protected readonly edition = computed(() => {
    const a = this.item()?.attributes ?? {};
    const name = a['set'];
    if (typeof name !== 'string') return null;
    return a['collectorNumber'] ? `${name} #${a['collectorNumber']}` : name;
  });
  /** Ya se ha preguntado a la fuente: si sigue sin precio, es que no lo tiene. */
  protected readonly priceChecked = signal(false);

  /** El servidor decide si toca volver a pedirlo (una vez al día); si cambia, se lee otra vez. */
  private async refreshPrice(id: string): Promise<void> {
    this.priceChecked.set(false);
    try {
      if (this.auth.isAuthenticated()) {
        const { updated } = await this.api.invoke(refreshItemPrices, { id });
        if (updated) {
          const item = await this.api.invoke(getItem, { id });
          if (this.item()?.id === id) this.item.set(item);
        }
      }
    } catch {
      // Se queda el precio que había
    }
    if (this.item()?.id === id) this.priceChecked.set(true);
  }

  constructor() {
    effect(() => {
      const id = this.id();
      this.language.current();
      untracked(() => this.load(id));
    });
  }

  protected load(id: string): void {
    this.notFound.set(false);
    if (this.item()?.id !== id) this.reached.set(null);
    this.selectedImage.set(null);
    this.brokenCover.set(false);
    let first = true;
    this.saved
      .load(getItem, { id }, (item) => {
        if (this.id() !== id) return;
        if (item.status === 'MERGED' && item.mergedIntoId) {
          this.router.navigate(['/h', item.hobby, 'items', item.mergedIntoId], {
            replaceUrl: true,
          });
          return;
        }
        this.origin.set(this.back.origin(/\/items\//));
        this.item.set(item);
        // La segunda vez solo se pone al día la ficha: lo demás ya se ha pedido
        if (!first) return;
        first = false;
        this.sections.followItem(item.hobby, item.attributes);
        this.setKeys.set({});
        this.api
          .invoke(listItemSets, { itemId: item.id })
          .then((list) => {
            if (this.item()?.id === item.id)
              this.setKeys.set(Object.fromEntries(list.map((s) => [s.name, s.key])));
          })
          .catch(() => undefined);
        this.news.set([]);
        let asked = false;
        this.saved
          .load(getActiveHobby, { slug: item.hobby }, (h) => {
            this.hobbyInfo.set(h);
            if (asked) return;
            asked = true;
            if (item.status === 'PUBLISHED' && h.hobby.modules.includes('MARKETPLACE')) {
              this.api
                .invoke(searchListings, { item: item.id, size: 1 })
                .then((p) => this.forSale.set(p.totalElements))
                .catch(() => this.forSale.set(0));
            }
            if (item.status === 'PUBLISHED' && h.hobby.modules.includes('NEWS')) {
              this.api
                .invoke(listNews, { item: item.id, size: 5 })
                .then((p) => {
                  this.news.set(p.content);
                  this.newsMore.set(p.totalElements > p.content.length);
                })
                .catch(() => this.news.set([]));
            }
          })
          .catch(() => this.hobbyInfo.set(null));
        let checked = false;
        this.saved
          .load(getPublishedSchema, { slug: item.hobby, code: item.contentType }, (s) => {
            this.schema.set(s.attributes);
            if (checked) return;
            checked = true;
            if (item.status === 'PUBLISHED' && s.attributes.some((a) => a.key === MARKET_PRICES[0]))
              void this.refreshPrice(item.id);
          })
          .catch(() => this.schema.set([]));
      })
      .catch(() => this.notFound.set(true));
  }

  /** El tipo se puede vender (interruptor por tipo de contenido, ADR-069). */
  protected sellable(code: string): boolean {
    const h = this.hobbyInfo();
    return !h || (this.contentTypeOf(h, code)?.sellable ?? true);
  }

  protected contentTypeOf(h: HobbyDetailView, code: string) {
    return h.contentTypes.find((c) => c.code === code);
  }

  protected publish(): void {
    this.act(this.api.invoke(publishItem, { id: this.id() }), 'moderation.published');
  }

  protected reject(): void {
    this.act(
      this.api.invoke(rejectItem, {
        id: this.id(),
        body: { reason: this.reason().trim() || undefined },
      }),
      'moderation.rejected',
    );
  }

  protected async remove(): Promise<void> {
    if (
      !(await this.dialogs.confirm(this.transloco.translate('item.withdrawConfirm'), {
        danger: true,
      }))
    )
      return;
    this.api
      .invoke(deleteItem, { id: this.id() })
      .then(() => this.router.navigate(['/h', this.hobby(), 'catalog']))
      .catch((e) =>
        this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 4000 }),
      );
  }

  /** Imágenes soltadas en la ficha: se suben y se guardan al momento (ADR-156). */
  protected async addImages(i: ItemDetailView, files: File[]): Promise<void> {
    this.uploading.set(true);
    try {
      const ids: string[] = [];
      for (const file of files) {
        const f = await this.api.invoke(uploadFile, { purpose: 'ITEM_IMAGE', body: { file } });
        ids.push(f.id);
      }
      // Sin portada, la primera lo es
      const coverFileId = i.coverUrl ? undefined : ids.shift();
      const item = await this.api.invoke(updateItem, {
        id: i.id,
        'If-Match': `"${i.version}"`,
        body: {
          coverFileId,
          images: ids.length
            ? [
                ...i.images.map((x) => ({ fileId: x.fileId, kind: x.kind as ImageKind })),
                ...ids.map((fileId) => ({ fileId, kind: 'PHOTO' as const })),
              ]
            : undefined,
        },
      });
      if (this.id() !== i.id) return;
      this.item.set(item);
      this.brokenCover.set(false);
      this.say('item.imagesAdded');
    } catch (e) {
      this.say(problemKey(e));
    } finally {
      this.uploading.set(false);
    }
  }

  protected recommend(i: ItemDetailView): void {
    this.dialog.open<RecommendDialog, RecommendData>(RecommendDialog, {
      data: { title: i.title, itemId: i.id },
    });
  }

  protected say(key: string): void {
    this.snack.open(this.transloco.translate(key), undefined, { duration: 5000 });
  }

  private act(request: Promise<ItemDetailView>, messageKey: string): void {
    request
      .then((item) => {
        this.item.set(item);
        this.snack.open(this.transloco.translate(messageKey), undefined, { duration: 3000 });
      })
      .catch((e) =>
        this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 }),
      );
  }

  protected readonly translated = linkedSignal<string | undefined, string | null>({
    source: () => this.item()?.id,
    computation: () => null,
  });
  protected readonly translating = signal(false);
  /** Cuánto se ha bajado del traductor, en tanto por ciento. */
  protected readonly modelProgress = signal(0);

  /** La descripción no está en el idioma de la web (las fuentes la dan en inglés). */
  protected foreign(text: string): boolean {
    const lang = textLanguage(text);
    return !!lang && lang !== this.language.current();
  }

  /** Traduce aquí mismo (ADR-334); si no se puede, abre el traductor de Google. */
  protected async translate(text: string): Promise<void> {
    if (this.translated()) {
      this.translated.set(null);
      return;
    }
    const id = this.item()?.id;
    const from = textLanguage(text) ?? 'en';
    const to = this.language.current();
    this.translating.set(true);
    this.modelProgress.set(0);
    let result = await translateHere(text, from, to);
    if (!result) {
      const { canTranslate, translateOnDevice } = await import('../../shared/translator');
      if (canTranslate(from, to)) {
        result = await translateOnDevice(text, (done) =>
          this.modelProgress.set(done < 1 ? Math.floor(done * 100) : 0),
        ).catch(() => null);
      }
    }
    this.translating.set(false);
    if (this.item()?.id !== id) return;
    if (result) this.translated.set(result);
    else await openTranslator(translatorUrl(text, from, to));
  }

  /** Descripción en el idioma del usuario si la hay; si no, la original. */
  protected localizedDescription(i: ItemDetailView): string | null {
    const lang = this.language.current();
    return i.descriptionI18n?.[lang] || i.description || null;
  }
}
