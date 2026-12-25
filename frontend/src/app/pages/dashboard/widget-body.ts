import { SmallImage } from '../../shared/small-image';
import { NetworkQuality } from '../../core/network/network-quality';
import { Component, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { goalPercent } from '../profile/goals';
import { TranslocoDirective } from '@jsverse/transloco';
import { WidgetDataView } from '../../api/models/widget-data-view';
import { CoverPlaceholder } from '../../shared/cover-placeholder';
import { MoneyChart, MoneyPoint } from '../../shared/money-chart';
import { MoneyDelta } from '../../shared/money-delta';
import { MoneyPeriod, periodLabel, periodShort } from '../../shared/money-period';
import { LanguageService } from '../../core/i18n/language.service';
import { AgoPipe } from '../../shared/forum-bits';
import { QuickAdd } from '../../shared/quick-add';

/**
 * Contenido de un widget a partir de sus datos (WidgetDataView). Solo pinta: quien lo
 * usa (dashboard o editor) obtiene los datos. Un tipo de widget nuevo necesita su caso aquí.
 */
@Component({
  selector: 'hc-widget-body',
  host: { '[class.low]': 'low()', '[class.wide]': '!!data()?.money' },
  imports: [
    SmallImage,
    AgoPipe,
    QuickAdd,
    CoverPlaceholder,
    MoneyChart,
    MoneyDelta,
    RouterLink,
    MatIconModule,
    MatProgressBarModule,
    MatProgressSpinnerModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @let d = data();
      @if (!d) {
        <div class="center"><mat-spinner diameter="24" /></div>
      } @else if (d.state === 'PRIVATE') {
        <div class="center muted"><mat-icon>lock</mat-icon>{{ t('dashboard.widget.private') }}</div>
      } @else if (d.state === 'UNAVAILABLE') {
        <div class="center muted">
          <mat-icon>block</mat-icon>{{ t('dashboard.widget.unavailable') }}
        </div>
      } @else {
        @switch (d.widget) {
          @case ('SPENDING') {
            @if (d.money; as m) {
              <a
                class="money"
                routerLink="/money"
                [queryParams]="{ period: m.period, hobby: hobby(), part: part() }"
              >
                <strong>{{ money(m.spentCents, m.currency) }}</strong>
                <span class="muted">{{ t('money.now.' + m.period) }}</span>
                <hc-money-delta
                  [now]="m.spentCents"
                  [before]="m.previousCents"
                  [currency]="m.currency"
                  >{{ t('money.vs.' + m.period + '.same') }}</hc-money-delta
                >
              </a>
              @if (spent()) {
                <hc-money-chart
                  [compact]="true"
                  [points]="moneyPoints()"
                  [selected]="lastPoint()"
                  [currency]="m.currency"
                />
              }
            }
          }
          @case ('COLLECTION_VALUE') {
            @if (d.money; as m) {
              <a
                class="money"
                routerLink="/money"
                [queryParams]="{ period: m.period, hobby: hobby(), part: part() }"
              >
                <strong>{{ m.valueCents ? money(m.valueCents, m.currency) : '—' }}</strong>
                @if (m.valueChangeCents !== undefined && m.valueChangeCents !== null) {
                  <hc-money-delta
                    gain
                    [now]="m.valueCents"
                    [before]="m.valueCents - m.valueChangeCents"
                    [currency]="m.currency"
                    >{{ t('money.now.' + m.period) }}</hc-money-delta
                  >
                } @else {
                  <span class="muted">{{ t('money.noChange') }}</span>
                }
              </a>
              @if (knownPoints() > 1) {
                <hc-money-chart
                  kind="line"
                  [compact]="true"
                  [points]="moneyPoints()"
                  [currency]="m.currency"
                />
              }
            }
          }
          @case ('COLLECTION_SUMMARY') {
            @if (d.summary; as s) {
              <div class="stats">
                <div>
                  <strong>{{ s.collectionCount }}</strong>
                  <span>{{ t('dashboard.widget.items') }}</span>
                </div>
                <div>
                  <strong>{{ s.totalQuantity }}</strong>
                  <span>{{ t('dashboard.widget.units') }}</span>
                </div>
                @for (v of s.values; track v.currency) {
                  <div>
                    <strong>{{ money(v.amountCents, v.currency) }}</strong>
                    <span>{{ t('dashboard.widget.value') }}</span>
                  </div>
                }
                @if (s.wishlistCount != null) {
                  <div>
                    <strong>{{ s.wishlistCount }}</strong>
                    <span>{{ t('dashboard.widget.wishlist') }}</span>
                  </div>
                }
                <!-- Dentro de un hobby, contar hobbies no dice nada, ni un seguimiento que no usa -->
                @if (!hobby() || s.trackedCount) {
                  <div>
                    <strong>{{ s.trackedCount }}</strong>
                    <span>{{ t('dashboard.widget.tracked') }}</span>
                  </div>
                }
                @if (!hobby()) {
                  <div>
                    <strong>{{ s.hobbyCount }}</strong>
                    <span>{{ t('dashboard.widget.hobbies') }}</span>
                  </div>
                }
              </div>
            }
          }
          @case ('TRACKING_STATS') {
            @if (statusMax() === 0) {
              <p class="muted">{{ t('dashboard.widget.empty') }}</p>
            } @else if (low()) {
              <!-- En una fila no caben las barras: solo los números -->
              <div class="stats">
                @for (s of d.statuses ?? []; track s.code) {
                  <div>
                    <strong>{{ s.count }}</strong>
                    <span>{{ s.label }}</span>
                  </div>
                }
              </div>
            } @else {
              <ul class="bars">
                @for (s of d.statuses ?? []; track s.code) {
                  <li>
                    <span class="label">{{ s.label }}</span>
                    <span class="bar"
                      ><span [style.width.%]="(100 * s.count) / statusMax()"></span
                    ></span>
                    <span class="count">{{ s.count }}</span>
                  </li>
                }
              </ul>
            }
          }
          @case ('MY_HOBBIES') {
            @if ((d.hobbies ?? []).length === 0) {
              <p class="muted">
                {{ t('dashboard.widget.noHobbies') }}
                <a routerLink="/explore">{{ t('dashboard.widget.explore') }}</a>
              </p>
            } @else {
              <div class="chips">
                @for (h of d.hobbies; track h.slug) {
                  <a class="chip" [routerLink]="['/h', h.slug]" [style.border-color]="h.color">
                    <mat-icon [style.color]="h.color">{{ h.icon || 'interests' }}</mat-icon>{{
                      h.name
                    }}
                  </a>
                }
              </div>
            }
          }
          @case ('MY_ACTIVITY') {
            @if ((d.activities ?? []).length === 0) {
              <p class="muted">{{ t('dashboard.widget.noActivity') }}</p>
            } @else {
              <ul class="activity">
                @for (a of d.activities; track a.id) {
                  <li>
                    <span class="verb">{{
                      t('activity.verb.' + a.verb, { status: a.statusLabel })
                    }}</span>
                    @if (a.itemId && a.hobby) {
                      <a [routerLink]="['/h', a.hobby, 'items', a.itemId]">{{ a.objectTitle }}</a>
                    } @else if (a.objectTitle) {
                      <strong>{{ a.objectTitle }}</strong>
                    }
                  </li>
                }
              </ul>
            }
          }
          @case ('MY_COMMUNITIES') {
            @if ((d.communities ?? []).length === 0) {
              <p class="muted">
                {{ t('dashboard.widget.noCommunities') }}
                <a routerLink="/communities">{{ t('dashboard.widget.explore') }}</a>
              </p>
            } @else {
              <ul class="items">
                @for (c of d.communities; track c.slug) {
                  <li>
                    <a [routerLink]="['/c', c.slug]">
                      @if (c.avatarUrl) {
                        <img [src]="c.avatarUrl | smallImage" alt="" />
                      } @else {
                        <span class="cover"
                          ><mat-icon>{{
                            c.visibility === 'PRIVATE' ? 'lock' : 'forum'
                          }}</mat-icon></span
                        >
                      }
                      <span class="title">{{ c.name }}</span>
                      <span class="meta">{{
                        t('community.members', { count: c.memberCount })
                      }}</span>
                    </a>
                  </li>
                }
              </ul>
            }
          }
          @case ('NEWS') {
            @if ((d.news ?? []).length === 0) {
              <p class="muted">{{ t('dashboard.widget.noNews') }}</p>
            } @else {
              <!-- Como una portada (ADR-274): la última a lo grande y las demás en titulares -->
              <div class="press">
                @let top = d.news![0];
                <a class="lead" [href]="top.url" target="_blank" rel="noopener noreferrer">
                  @if (top.imageUrl && !quality.saver() && !broken().has(top.id)) {
                    <img
                      [src]="top.imageUrl"
                      alt=""
                      loading="lazy"
                      referrerpolicy="no-referrer"
                      (error)="fail(top.id)"
                    />
                  } @else {
                    <mat-icon aria-hidden="true">newspaper</mat-icon>
                  }
                  <span class="text">
                    <strong>{{ top.title }}</strong>
                    <small>{{ top.source }} · {{ top.publishedAt | ago }}</small>
                  </span>
                </a>
                <ul class="headlines">
                  @for (n of d.news!.slice(1); track n.id) {
                    <li>
                      <a [href]="n.url" target="_blank" rel="noopener noreferrer">
                        <span class="text">
                          <strong>{{ n.title }}</strong>
                          <small>{{ n.source }} · {{ n.publishedAt | ago }}</small>
                        </span>
                        @if (n.imageUrl && !quality.saver() && !broken().has(n.id)) {
                          <img
                            [src]="n.imageUrl"
                            alt=""
                            loading="lazy"
                            referrerpolicy="no-referrer"
                            (error)="fail(n.id)"
                          />
                        }
                      </a>
                    </li>
                  }
                  @if (top.hobby; as hobby) {
                    <li>
                      <a class="more" [routerLink]="['/h', hobby, 'news']">{{
                        t('dashboard.widget.moreNews')
                      }}</a>
                    </li>
                  }
                </ul>
              </div>
            }
          }
          @case ('ACHIEVEMENTS') {
            @if ((d.achievements ?? []).length === 0) {
              <p class="muted">{{ t('dashboard.widget.noAchievements') }}</p>
            } @else {
              <ul class="badges">
                @for (a of d.achievements; track a.code) {
                  <li [title]="a.name">
                    <span class="badge"
                      ><mat-icon>{{ a.icon }}</mat-icon></span
                    >
                    <span class="name">{{ a.name }}</span>
                  </li>
                }
              </ul>
            }
          }
          @case ('GOALS') {
            @if ((d.goals ?? []).length === 0) {
              <p class="muted">{{ t('dashboard.widget.noGoals') }}</p>
              <a class="more" routerLink="/goals" [queryParams]="{ hobby: hobby() }">{{
                t('dashboard.widget.setGoals')
              }}</a>
            } @else {
              <ul class="goals">
                @for (g of d.goals; track $index) {
                  <li>
                    <span class="goal-name"
                      >{{ g.label || t('goals.metric.' + g.metric, { count: g.target }) }}
                      @if (g.hobbyName) {
                        · {{ g.hobbyName }}
                      }
                    </span>
                    <span class="goal-count">{{ g.progress }} / {{ g.target }}</span>
                    <mat-progress-bar
                      mode="determinate"
                      [value]="goalPercent(g)"
                      [attr.aria-label]="
                        g.label || t('goals.metric.' + g.metric, { count: g.target })
                      "
                    />
                  </li>
                }
              </ul>
              <a class="more" routerLink="/goals" [queryParams]="{ hobby: hobby() }">{{
                t('dashboard.widget.moreGoals')
              }}</a>
            }
          }
          @case ('NOTE') {
            @if (d.text) {
              <p class="note">{{ d.text }}</p>
            } @else {
              <p class="muted">{{ t('dashboard.widget.emptyNote') }}</p>
            }
          }
          @default {
            @if (showStatus() && d.statusLabel) {
              <p class="subtitle">{{ d.statusLabel }}</p>
            }
            @if ((d.items ?? []).length === 0) {
              <p class="muted">{{ t('dashboard.widget.empty') }}</p>
            } @else {
              <!-- Con sitio, portadas grandes; en una fila, en línea (ADR-253) -->
              <ul class="items" [class.shelf]="!low()">
                @for (i of d.items; track i.id) {
                  <li>
                    <a [routerLink]="['/h', i.hobby, 'items', i.id]">
                      @if (i.coverUrl) {
                        <img [src]="i.coverUrl" alt="" loading="lazy" />
                      } @else {
                        <span class="cover"
                          ><hc-cover-placeholder [title]="i.title" [hobby]="i.hobby"
                        /></span>
                      }
                      <span class="title">{{ i.title }}</span>
                      @if (i.progressPercent != null) {
                        <span class="meta"
                          ><span class="bar" aria-hidden="true"
                            ><span [style.width.%]="i.progressPercent"></span></span
                          >{{ i.progressPercent }}%</span
                        >
                      } @else if (d.widget === 'WISHLIST_TOP' && i.wishlistPriority) {
                        <span class="meta">{{
                          t('itemActions.priorities.' + i.wishlistPriority)
                        }}</span>
                      }
                    </a>
                    <hc-quick-add
                      menuOnly
                      [itemId]="i.id"
                      [hobby]="i.hobby"
                      [contentType]="i.contentType"
                      [title]="i.title"
                    />
                  </li>
                }
              </ul>
            }
          }
        }
      }
    </ng-container>
  `,
  styles: `
    .activity {
      list-style: none;
      padding: 0;
      margin: 0;
      li {
        padding: 4px 0;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
        overflow-wrap: anywhere;
      }
    }
    .verb {
      color: var(--mat-sys-on-surface-variant);
      margin-right: 4px;
    }
    :host {
      display: flex;
      flex-direction: column;
      height: 100%;
      overflow: hidden auto;
    }
    /* Vacío: en el centro, para que el hueco no parezca un fallo */
    :host > .muted {
      margin: auto;
      padding: 0 8px;
      text-align: center;
    }
    hc-money-chart {
      flex: 1 1 0;
      min-width: 0;
      min-height: 0;
    }
    /* En una fila, los items de línea en línea: ninguno se queda cortado a medias */
    @media (min-width: 720px) {
      :host(.low) {
        scroll-snap-type: y mandatory;
        .items {
          flex: 1;
          min-height: 0;
          grid-auto-rows: 100%;
          row-gap: 0;
          li {
            scroll-snap-align: start;
          }
        }
      }
    }
    /* Sin gráfica que enseñar, la cifra en el centro del bloque */
    .money:only-child {
      margin: auto;
      justify-content: center;
    }
    /* En una fila, la cifra a un lado y la gráfica al otro */
    :host(.low.wide) {
      flex-direction: row;
      align-items: stretch;
      gap: 16px;
      .money {
        flex: 0 1 45%;
        align-content: center;
      }
    }
    .center {
      height: 100%;
      display: flex;
      align-items: center;
      justify-content: center;
      gap: 8px;
    }
    .money {
      display: flex;
      flex-wrap: wrap;
      align-items: baseline;
      gap: 0 8px;
      color: inherit;
      text-decoration: none;
      strong {
        font: var(--mat-sys-headline-small);
      }
    }
    .goals {
      list-style: none;
      padding: 0;
      margin: 0 0 8px;
      li {
        display: grid;
        grid-template-columns: 1fr auto;
        gap: 4px 8px;
        padding: 4px 0;
        mat-progress-bar {
          grid-column: 1 / -1;
        }
      }
    }
    .goal-count {
      color: var(--mat-sys-on-surface-variant);
      font-variant-numeric: tabular-nums;
    }
    .badges {
      list-style: none;
      margin: 0;
      padding: 0;
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(72px, 1fr));
      gap: 8px;
      li {
        display: flex;
        flex-direction: column;
        align-items: center;
        gap: 4px;
        text-align: center;
      }
      .badge {
        width: 44px;
        height: 44px;
        border-radius: 50%;
        display: grid;
        place-items: center;
        background: var(--mat-sys-tertiary-container);
        color: var(--mat-sys-on-tertiary-container);
      }
      .name {
        font: var(--mat-sys-label-small);
        overflow: hidden;
        text-overflow: ellipsis;
        display: -webkit-box;
        -webkit-line-clamp: 2;
        -webkit-box-orient: vertical;
      }
    }
    .more {
      display: inline-block;
      margin-top: 4px;
      font: var(--mat-sys-label-medium);
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
      margin: 0;
    }
    .subtitle {
      margin: 0 0 8px;
      font: var(--mat-sys-label-large);
      color: var(--hc-accent, var(--mat-sys-primary));
    }
    .stats {
      flex: 1;
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(88px, 1fr));
      align-content: center;
      gap: 8px 16px;
      div {
        display: flex;
        flex-direction: column;
        min-width: 0;
        padding-left: 10px;
        border-left: 3px solid
          color-mix(in srgb, var(--hc-accent, var(--mat-sys-primary)) 45%, transparent);
      }
      strong {
        font: var(--mat-sys-headline-small);
        font-variant-numeric: tabular-nums;
        overflow-wrap: anywhere;
      }
      span {
        font: var(--mat-sys-label-medium);
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .items {
      list-style: none;
      margin: 0;
      padding: 0;
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(200px, 100%), 1fr));
      gap: 6px 12px;
      li {
        display: flex;
        align-items: center;
        min-width: 0;
      }
      a {
        flex: 1;
        min-width: 0;
        display: flex;
        align-items: center;
        gap: 10px;
        color: inherit;
        text-decoration: none;
        padding: 4px;
        border-radius: var(--hc-radius-sm);
      }
      a:hover {
        background: var(--mat-sys-surface-container-high);
      }
      img,
      .cover {
        position: relative;
        overflow: hidden;
        width: 40px;
        height: 56px;
        border-radius: var(--hc-radius-sm);
        object-fit: contain;
        flex: none;
        display: flex;
        align-items: center;
        justify-content: center;
        background: var(--mat-sys-surface-container-highest);
        color: var(--mat-sys-on-surface-variant);
      }
      .title {
        flex: 1;
        min-width: 0;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
      }
      .meta {
        font: var(--mat-sys-label-small);
        color: var(--mat-sys-on-surface-variant);
      }
    }
    /* Noticias como una portada (ADR-274): una a lo grande y titulares, todos enteros */
    :host(:has(.press)) {
      container-type: inline-size;
    }
    .press {
      a {
        color: inherit;
        text-decoration: none;
      }
      strong {
        overflow-wrap: anywhere;
        text-wrap: pretty;
      }
      .text {
        display: flex;
        flex-direction: column;
        gap: 4px;
        min-width: 0;
      }
    }
    .lead {
      position: relative;
      display: grid;
      align-items: end;
      min-height: 190px;
      overflow: hidden;
      border-radius: var(--hc-radius-sm);
      /* Siempre oscuro, con cualquier tema: el titular va en blanco encima */
      background: linear-gradient(
        135deg,
        color-mix(in srgb, var(--mat-sys-primary) 45%, #0b0d16),
        #0b0d16
      );
      > img,
      > mat-icon {
        position: absolute;
      }
      > img {
        inset: 0;
        width: 100%;
        height: 100%;
        object-fit: cover;
        transition: scale 0.4s ease;
      }
      > mat-icon {
        top: 6px;
        right: 6px;
        width: 88px;
        height: 88px;
        font-size: 88px;
        color: rgb(255 255 255 / 0.14);
      }
      &:hover > img {
        scale: 1.04;
      }
      > .text {
        position: relative;
        max-height: 100%;
        box-sizing: border-box;
        padding: 38px 14px 12px;
        color: #fff;
        background: linear-gradient(transparent, rgb(6 8 14 / 0.68) 36px, rgb(6 8 14 / 0.88));
      }
      strong {
        font: var(--mat-sys-title-medium);
      }
      small {
        font: var(--mat-sys-label-small);
        color: rgb(255 255 255 / 0.86);
      }
      &:focus-visible {
        outline: 2px solid var(--mat-sys-primary);
        outline-offset: -2px;
      }
    }
    .headlines {
      list-style: none;
      margin: 0;
      padding: 0;
      li + li {
        border-top: 1px solid var(--mat-sys-outline-variant);
      }
      a:not(.more) {
        display: flex;
        align-items: center;
        gap: 12px;
        padding: 10px 6px;
        border-radius: var(--hc-radius-sm);
      }
      a:not(.more):hover {
        background: color-mix(in srgb, var(--mat-sys-primary) 9%, transparent);
      }
      .text {
        flex: 1;
      }
      strong {
        font: var(--mat-sys-title-small);
      }
      small {
        font: var(--mat-sys-label-small);
        color: var(--mat-sys-on-surface-variant);
      }
      img {
        flex: none;
        width: 64px;
        height: 64px;
        object-fit: cover;
        border-radius: var(--hc-radius-sm);
        background: var(--mat-sys-surface-container-highest);
      }
      .more {
        margin: 0;
        padding: 10px 6px;
        color: var(--mat-sys-primary);
      }
    }
    :host(.low) {
      .lead {
        min-height: 88px;
        > .text {
          padding: 14px 12px 8px;
          background: rgb(6 8 14 / 0.72);
        }
        strong {
          font: var(--mat-sys-title-small);
        }
      }
      .headlines img {
        width: 44px;
        height: 44px;
      }
    }
    /* Con sitio, a dos columnas: la grande ocupa el alto y los titulares van a su lado */
    @container (min-width: 520px) {
      .press {
        display: grid;
        grid-template-columns: minmax(0, 1.15fr) minmax(0, 1fr);
        gap: 4px 16px;
      }
    }
    @media (min-width: 720px) {
      @container (min-width: 520px) {
        .press {
          flex: 1 1 0;
          min-height: 0;
          grid-template-rows: minmax(0, 1fr);
        }
        .lead {
          min-height: 0;
          > .text {
            overflow: hidden auto;
          }
        }
        .headlines {
          min-height: 0;
          overflow: hidden auto;
        }
      }
      /* En una fila, el alto justo es para el titular */
      :host(.low) .lead {
        min-height: 70px;
        > .text {
          padding: 5px 12px;
        }
        small {
          display: none;
        }
      }
    }
    @media (prefers-reduced-motion: reduce) {
      .lead > img {
        transition: none;
      }
    }
    /* Estantería: la portada manda y el título va debajo */
    .shelf {
      grid-template-columns: repeat(auto-fill, minmax(120px, 1fr));
      gap: 12px;
      li {
        position: relative;
        display: block;
      }
      a {
        flex-direction: column;
        align-items: stretch;
        gap: 4px;
        padding: 0;
      }
      img,
      .cover {
        width: 100%;
        height: 164px;
        background: color-mix(in srgb, var(--mat-sys-surface-container-highest) 70%, transparent);
      }
      .title {
        flex: none;
        font: var(--mat-sys-label-large);
      }
      .meta {
        display: flex;
        align-items: center;
        gap: 6px;
      }
      hc-quick-add {
        position: absolute;
        top: 4px;
        right: 4px;
        border-radius: var(--hc-control-radius);
        background: color-mix(in srgb, var(--mat-sys-surface) 88%, transparent);
      }
    }
    @media (max-width: 719px) {
      .stats {
        grid-template-columns: repeat(auto-fit, minmax(110px, 1fr));
        strong {
          font: var(--mat-sys-title-large);
        }
      }
    }
    /* En una columna el alto lo pone el contenido: la gráfica, debajo y con el suyo */
    @media (max-width: 719px) {
      :host(.low.wide) {
        flex-direction: column;
        gap: 0;
      }
      hc-money-chart {
        flex: none;
        height: 96px;
      }
    }
    .meta .bar {
      display: none;
    }
    .shelf .meta .bar {
      flex: 1;
      display: block;
      height: 5px;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface-container-highest);
      overflow: hidden;
      span {
        display: block;
        height: 100%;
        background: var(--hc-accent, var(--mat-sys-primary));
      }
    }
    @media (max-width: 719px) {
      .shelf {
        grid-template-columns: repeat(auto-fill, minmax(92px, 1fr));
        img,
        .cover {
          height: 130px;
        }
      }
    }
    .bars {
      list-style: none;
      margin: 0;
      padding: 0;
      flex: 1;
      align-content: space-evenly;
      display: grid;
      gap: 6px;
      li {
        display: grid;
        grid-template-columns: minmax(80px, 30%) 1fr 32px;
        align-items: center;
        gap: 8px;
      }
      .label {
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
      }
      .bar {
        height: 10px;
        border-radius: var(--hc-radius-sm);
        background: var(--mat-sys-surface-container-highest);
        overflow: hidden;
        span {
          display: block;
          height: 100%;
          min-width: 2px;
          background: var(--hc-accent, var(--mat-sys-primary));
        }
      }
      .count {
        text-align: right;
        font-variant-numeric: tabular-nums;
      }
    }
    .chips {
      flex: 1;
      display: flex;
      flex-wrap: wrap;
      align-content: center;
      gap: 8px;
    }
    .chip {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      padding: 6px 12px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-left-width: 4px;
      border-radius: var(--hc-control-radius);
      color: inherit;
      text-decoration: none;
    }
    .note {
      white-space: pre-wrap;
      margin: 0;
    }
  `,
})
export class WidgetBody {
  /** Ahorrando datos, las noticias van sin foto (ADR-283). */
  protected readonly quality = inject(NetworkQuality);
  private readonly language = inject(LanguageService);
  readonly data = input<WidgetDataView | null>(null);
  /** Nombra el estado que enseña: en el editor, donde el título es el del tipo de widget. */
  readonly showStatus = input(false);
  /** Filas que ocupa: con una sola, la versión compacta. */
  readonly rows = input(2);
  /** Imágenes que la fuente ya no da: se quitan en vez de enseñar el icono roto. */
  protected readonly broken = signal<ReadonlySet<string>>(new Set());
  protected fail(id: string): void {
    this.broken.update((s) => new Set(s).add(id));
  }
  protected readonly low = computed(() => this.rows() === 1);
  /** Hobby del tablero, si es de uno. */
  readonly hobby = input<string>();
  /** Juego o categoría de ese hobby que enseña. */
  readonly part = input<string>();
  protected readonly goalPercent = goalPercent;

  protected readonly statusMax = computed(() =>
    Math.max(0, ...(this.data()?.statuses ?? []).map((s) => s.count)),
  );

  protected readonly moneyPoints = computed<MoneyPoint[]>(() => {
    const m = this.data()?.money;
    const lang = this.language.current();
    const worth = this.data()?.widget === 'COLLECTION_VALUE';
    return (m?.points ?? []).map((p) => ({
      key: p.start,
      short: periodShort(p.start, m!.period as MoneyPeriod, lang),
      label: periodLabel(p.start, m!.period as MoneyPeriod, lang),
      cents: worth ? (p.valueCents ?? null) : p.spentCents,
    }));
  });
  protected readonly lastPoint = computed(() => this.moneyPoints().at(-1)?.key ?? null);
  /** Sin un solo gasto, la gráfica es un hueco. */
  protected readonly spent = computed(() => this.moneyPoints().some((p) => p.cents));
  protected readonly knownPoints = computed(
    () => this.moneyPoints().filter((p) => p.cents !== null).length,
  );

  protected money(cents: number, currency: string): string {
    return (cents / 100).toLocaleString(this.language.current(), { style: 'currency', currency });
  }
}
