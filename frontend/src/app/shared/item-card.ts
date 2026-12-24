import { OutOf5 } from './star-rating';
import { CoverPlaceholder } from './cover-placeholder';
import { AppearanceService } from '../core/theme/appearance.service';
import { NavigationService } from '../core/navigation/navigation.service';
import { Component, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { MyItems } from '../core/collection/my-items.service';
import { LanguageService } from '../core/i18n/language.service';
import { formatMoney } from './attribute-value';
import { itemFact, sourceScore } from './item-facts';
import { QuickAdd } from './quick-add';
import { QuickTrack } from './quick-track';
import { MarketPrice } from '../api/models/market-price';

/** Lo mínimo para pintar la tarjeta (ItemCardView, CollectionItemRef…). */
export interface ItemCardData {
  id: string;
  title: string;
  hobby: string;
  /** Código del tipo de contenido: con él salen los botones rápidos de seguimiento. */
  contentType?: string | null;
  contentTypeName?: string | null;
  contentTypeIcon?: string | null;
  coverUrl?: string | null;
  releaseDate?: string | null;
  status?: string;
  ratingAvg?: number | null;
  ratingCount?: number;
  /** De aquí sale el precio en Cardmarket de una carta (ADR-174). */
  attributes?: { [key: string]: unknown } | null;
  /** Edición y número de una carta («Surging Sparks #136»). */
  detail?: string | null;
  /** Precio de la carta; si vale muy poco llega solo el enlace a Cardmarket (ADR-187). */
  market?: MarketPrice | null;
}

/**
 * Tarjeta de un item en rejillas de catálogo y búsqueda: portada 3:4 uniforme, nota media y
 * marca «En tu colección» / «En tu wishlist». Con {@code layout="list"}, fila compacta.
 */
@Component({
  selector: 'hc-item-card',
  imports: [
    OutOf5,
    CoverPlaceholder,
    QuickAdd,
    QuickTrack,
    RouterLink,
    MatCardModule,
    MatIconModule,
    TranslocoDirective,
  ],
  host: {
    '[class.list]': "layout() === 'list'",
    '[class.with-quick]': "layout() === 'list' && quickTrack()",
  },
  template: `
    @let i = item();
    <a class="link" [routerLink]="['/h', i.hobby, 'items', i.id]" *transloco="let t">
      <mat-card appearance="outlined" [style.--hc-card-hobby]="hobbyColor()">
        <div class="cover">
          @if (i.coverUrl && !brokenCover()) {
            <img
              [src]="i.coverUrl"
              [alt]="i.title"
              loading="lazy"
              (error)="brokenCover.set(true)"
            />
          } @else {
            <hc-cover-placeholder
              [title]="i.title"
              [icon]="i.contentTypeIcon"
              [hobby]="i.hobby"
              [detail]="i.detail"
            />
          }
          @if (hideOwned() || quickTrack()) {
            <!-- En mi colección sobra y, con los botones rápidos, chocaría con los de estado: ya lo
                 dicen las copias y la etiqueta de debajo (ADR-257) -->
          } @else if (owned()) {
            <span class="mark owned card-owned" [attr.aria-label]="t('items.inCollection')"
              ><mat-icon>check</mat-icon></span
            >
          } @else if (wished()) {
            <span class="mark wished card-owned" [attr.aria-label]="t('items.inWishlist')"
              ><mat-icon>favorite</mat-icon></span
            >
          }
        </div>
        <mat-card-content [class.with-link]="marketLink()">
          <strong class="title">{{ i.title }}</strong>
          <span class="meta">
            @if (i.detail) {
              <span class="card-type">{{ i.detail }}</span>
            } @else {
              <span class="card-type">{{ i.contentTypeName }}</span>
              @if (year(); as y) {
                <span class="card-date"> · {{ y }}</span>
              }
              @if (fact(); as f) {
                <span class="card-type"> · {{ t(f.key, { count: f.count }) }}</span>
              }
            }
          </span>
          @if (price(); as p) {
            <span class="price card-price">{{ p }}</span>
          }
          @if (i.ratingAvg != null && (i.ratingCount ?? 0) > 0) {
            <span
              class="rating card-rating"
              [attr.aria-label]="
                t('items.rating', {
                  value: i.ratingAvg | outOf5: language.current() : 1,
                  count: i.ratingCount,
                })
              "
            >
              <mat-icon>star</mat-icon>{{ i.ratingAvg | outOf5: language.current() : 1 }}
              <small>({{ i.ratingCount }})</small>
            </span>
          } @else if (score(); as s) {
            <!-- Sin votos aquí todavía: la nota de la fuente, sobre 100 para no confundirlas -->
            <span
              class="rating source card-rating"
              [attr.aria-label]="t('items.sourceScore', { value: s.value })"
            >
              <mat-icon>star_half</mat-icon>{{ s.value }}<small>/100</small>
            </span>
          }
          @if (!hideOwned() && (owned() || wished())) {
            <span class="tag card-owned" [class.wished]="!owned()">{{
              owned() ? t('items.inCollection') : t('items.inWishlist')
            }}</span>
          }
          @if (toReview()) {
            <span class="tag review">{{ t('scan.mark') }}</span>
          }
          @if (showStatus() && i.status && i.status !== 'PUBLISHED') {
            <span class="status" [class]="i.status">{{ t('items.status.' + i.status) }}</span>
          }
          <ng-content />
        </mat-card-content>
      </mat-card>
    </a>
    @if (marketLink(); as url) {
      <!-- Vale muy poco: se mira en Cardmarket en vez de traer su precio (ADR-187) -->
      <a
        class="market card-price"
        *transloco="let t"
        [href]="url"
        target="_blank"
        rel="noopener"
        [attr.aria-label]="t('items.marketLinkOf', { title: i.title })"
        >{{ t('items.marketLink') }}<mat-icon aria-hidden="true">open_in_new</mat-icon></a
      >
    }
    @if (quickTrack()) {
      <!-- Fuera del enlace: un botón dentro de un enlace no se puede pulsar bien ni leer -->
      <div class="quick">
        <hc-quick-track
          [itemId]="i.id"
          [hobby]="i.hobby"
          [contentType]="i.contentType"
          [title]="i.title"
          [releaseDate]="i.releaseDate"
        />
        <hc-quick-add
          [itemId]="i.id"
          [hobby]="i.hobby"
          [contentType]="i.contentType"
          [title]="i.title"
          [releaseDate]="i.releaseDate"
        />
      </div>
    }
  `,
  styles: `
    :host {
      position: relative;
      display: block;
    }
    /* Sobre la portada: los estados arriba a la izquierda y añadir, copias y deseos abajo a la derecha. El hueco del medio abre la ficha */
    .quick {
      position: absolute;
      inset: 0 0 auto;
      aspect-ratio: 3 / 4;
      padding: 8px;
      display: flex;
      flex-direction: column;
      justify-content: space-between;
      align-items: flex-start;
      pointer-events: none;
      > * {
        pointer-events: auto;
      }
      hc-quick-add {
        margin-top: auto;
        margin-left: auto;
      }
    }
    .link {
      text-decoration: none;
      color: inherit;
      display: block;
      height: 100%;
    }
    mat-card {
      height: 100%;
      overflow: hidden;
      transition:
        box-shadow 160ms ease,
        transform 160ms ease;
    }
    .link:hover mat-card {
      box-shadow: var(--mat-sys-level2);
    }
    :host-context(html.list-compact) mat-card-content {
      padding: 8px 10px 10px;
    }
    :host-context(html.list-compact) .title {
      font: var(--mat-sys-label-large);
    }
    .cover {
      position: relative;
      aspect-ratio: 3 / 4;
      background: color-mix(
        in srgb,
        var(--hc-card-hobby, var(--mat-sys-primary)) var(--hc-cover-tint, 0%),
        var(--mat-sys-surface-container)
      );
      display: flex;
      align-items: center;
      justify-content: center;
      img {
        width: 100%;
        height: 100%;
        object-fit: contain;
        transition: transform 220ms ease;
      }
      mat-icon {
        font-size: 48px;
        width: 48px;
        height: 48px;
        color: color-mix(
          in srgb,
          var(--hc-card-hobby, var(--mat-sys-primary)) calc(var(--hc-cover-tint, 0%) * 3),
          var(--mat-sys-outline)
        );
      }
    }
    .link:hover .cover img {
      transform: scale(1.04);
    }
    .mark {
      position: absolute;
      top: 8px;
      right: 8px;
      width: 28px;
      height: 28px;
      border-radius: 50%;
      display: grid;
      place-items: center;
      box-shadow: var(--mat-sys-level1);
      mat-icon {
        font-size: 18px;
        width: 18px;
        height: 18px;
        color: inherit;
      }
      &.owned {
        background: var(--mat-sys-primary);
        color: var(--mat-sys-on-primary);
      }
      &.wished {
        background: var(--mat-sys-tertiary);
        color: var(--mat-sys-on-tertiary);
      }
    }
    mat-card-content {
      display: flex;
      flex-direction: column;
      gap: 2px;
      padding-top: 12px;
    }
    .title {
      font: var(--mat-sys-title-small);
      display: -webkit-box;
      -webkit-line-clamp: 2;
      -webkit-box-orient: vertical;
      overflow: hidden;
    }
    .meta {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .price {
      font: var(--mat-sys-label-large);
      font-variant-numeric: tabular-nums;
    }
    /* Va fuera del enlace de la tarjeta (uno dentro de otro no vale): se le guarda el sitio abajo */
    mat-card-content.with-link {
      padding-bottom: 40px;
    }
    .market {
      position: absolute;
      left: 16px;
      bottom: 10px;
      display: inline-flex;
      align-items: center;
      gap: 4px;
      min-height: 24px;
      font: var(--mat-sys-label-medium);
      color: var(--mat-sys-primary);
      text-decoration: none;
      &:hover {
        text-decoration: underline;
      }
      mat-icon {
        font-size: 14px;
        width: 14px;
        height: 14px;
      }
    }
    :host-context(html.list-compact) mat-card-content.with-link {
      padding-bottom: 36px;
    }
    :host-context(html.list-compact) .market {
      left: 10px;
    }
    .rating {
      display: inline-flex;
      align-items: center;
      gap: 2px;
      font: var(--mat-sys-label-large);
      mat-icon {
        font-size: 16px;
        width: 16px;
        height: 16px;
        color: #f5b301;
        font-variation-settings: 'FILL' 1;
      }
      small {
        color: var(--mat-sys-on-surface-variant);
        margin-left: 2px;
      }
    }
    .rating.source mat-icon {
      color: var(--mat-sys-on-surface-variant);
    }
    .tag,
    .status {
      font: var(--mat-sys-label-small);
      margin-top: 4px;
      align-self: flex-start;
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
    .tag.wished {
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
    }
    .tag.review {
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
    }
    .status {
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
    .status.REJECTED {
      background: var(--mat-sys-error-container);
      color: var(--mat-sys-on-error-container);
    }
    /* Vista de lista: portada pequeña a la izquierda */
    :host(.list) {
      container-type: inline-size;
      .quick {
        inset: auto 12px 8px auto;
        aspect-ratio: auto;
        padding: 0;
        flex-direction: row;
        gap: 8px;
        hc-quick-add {
          margin: 0;
        }
      }
      mat-card {
        display: flex;
        flex-direction: row;
        align-items: center;
      }
      .cover {
        width: 56px;
        flex: none;
        margin: 8px;
        border-radius: var(--hc-radius-sm);
        overflow: hidden;
        mat-icon {
          font-size: 28px;
          width: 28px;
          height: 28px;
        }
      }
      .mark {
        top: 2px;
        right: 2px;
        width: 20px;
        height: 20px;
        mat-icon {
          font-size: 14px;
          width: 14px;
          height: 14px;
        }
      }
      mat-card-content {
        flex: 1;
        min-width: 0;
        padding: 8px 12px 8px 0;
      }
      mat-card-content.with-link {
        padding: 8px 150px 8px 0;
      }
      .market {
        left: auto;
        right: 12px;
        bottom: calc(50% - 12px);
      }
    }
    /* Sitio para los botones: debajo del texto o, si hay ancho, a su derecha */
    :host(.list.with-quick) {
      mat-card-content {
        padding-bottom: 48px;
      }
      .market {
        bottom: auto;
        top: 8px;
      }
    }
    @container (min-width: 620px) {
      :host(.list.with-quick) mat-card-content {
        padding: 8px 290px 8px 0;
      }
      :host(.list.with-quick) .quick {
        inset: 0 12px 0 auto;
        align-items: center;
      }
      :host(.list.with-quick) .market {
        top: auto;
        right: 290px;
        bottom: calc(50% - 12px);
      }
    }
  `,
})
export class ItemCard {
  /** Si la imagen no carga, se ve el marcador con las iniciales en lugar de un hueco. */
  protected readonly brokenCover = signal(false);
  private readonly appearance = inject(AppearanceService);
  private readonly navigation = inject(NavigationService);
  /** Color del hobby del item para esta persona (el suyo o el del hobby). */
  protected readonly hobbyColor = computed(() => {
    const slug = this.item().hobby;
    return this.appearance.hobbyColor(
      slug,
      this.navigation.nav().hobbies.find((h) => h.slug === slug)?.color,
    );
  });

  protected readonly language = inject(LanguageService);
  protected readonly price = computed(() => {
    const { market, attributes } = this.item();
    const lang = this.language.current();
    return market
      ? formatMoney({ amount: market.amountCents, currency: market.currency }, lang)
      : formatMoney(attributes?.['marketPrice'], lang);
  });
  /** Sin precio que enseñar: el enlace para mirarlo. */
  protected readonly marketLink = computed(() =>
    this.price() ? null : (this.item().market?.url ?? null),
  );
  /** De la fecha de salida o, en los libros, de su ficha. */
  /** Episodios, tomos, temporadas… y la nota de la fuente (ADR-209). */
  protected readonly fact = computed(() => itemFact(this.item().attributes));
  protected readonly score = computed(() => sourceScore(this.item().attributes));
  protected readonly year = computed(
    () => this.item().releaseDate?.substring(0, 4) ?? this.item().attributes?.['year'] ?? null,
  );

  private readonly mine = inject(MyItems);
  readonly item = input.required<ItemCardData>();
  readonly showStatus = input(false);
  /** Sin la marca de «En tu colección» (cuando ya se está en ella). */
  readonly hideOwned = input(false);
  /** Botones para cambiar el estado, añadir, sumar copias y desear sin entrar en la ficha (ADR-198). */
  readonly quickTrack = input(true);
  /** Rejilla (por defecto) o fila de lista. */
  readonly layout = input<'grid' | 'list'>('grid');
  protected readonly owned = computed(() => this.mine.collection().has(this.item().id));
  protected readonly toReview = computed(() => this.mine.toReview().has(this.item().id));
  protected readonly wished = computed(() => this.mine.wishlist().has(this.item().id));
}
