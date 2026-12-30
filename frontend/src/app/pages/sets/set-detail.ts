import { isSavedForLater, OutboxStatus } from '../../core/network/outbox';
import { itemPatch, keepUnsent } from '../../core/network/unsent';
import { inOrder } from '../../core/collection/in-order';
import { SavedCopies } from '../../core/network/saved-copies';
import { onPhone } from '../../shared/screen';
import { BackLink } from '../../shared/back-link';
import { keepSignals } from '../../core/navigation/back.service';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import {
  Component,
  computed,
  effect,
  inject,
  input,
  signal,
  untracked,
  OnDestroy,
} from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { Router, RouterLink } from '@angular/router';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { patchMyItem } from '../../api/fn/collection-controller/patch-my-item';
import { autocompleteItems } from '../../api/fn/items-controller/autocomplete-items';
import { chooseSetCover } from '../../api/fn/admin-items-controller/choose-set-cover';
import { clearSetCover } from '../../api/fn/admin-items-controller/clear-set-cover';
import { copyList } from '../../api/fn/lists-controller/copy-list';
import { openListFill } from '../../shared/list-fill-dialog';
import { openListShare } from '../../shared/list-share-dialog';
import { MatDialog } from '@angular/material/dialog';
import { addListItem } from '../../api/fn/lists-controller/add-list-item';
import { deleteList } from '../../api/fn/lists-controller/delete-list';
import { removeListItem } from '../../api/fn/lists-controller/remove-list-item';
import { updateList } from '../../api/fn/lists-controller/update-list';
import { followSet } from '../../api/fn/sets-controller/follow-set';
import { getSet } from '../../api/fn/sets-controller/get-set';
import { markSetItems } from '../../api/fn/sets-controller/mark-set-items';
import { unfollowSet } from '../../api/fn/sets-controller/unfollow-set';
import { wishlistSetMissing } from '../../api/fn/sets-controller/wishlist-set-missing';
import { ItemSuggestionView } from '../../api/models/item-suggestion-view';
import { SetDetailView } from '../../api/models/set-detail-view';
import { SetMemberView } from '../../api/models/set-member-view';
import { ItemFiltering } from '../../shared/item-filtering';
import { ListFilters } from '../../shared/list-filters';
import { SetSummaryView } from '../../api/models/set-summary-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { CoverPlaceholder } from '../../shared/cover-placeholder';
import { LanguageService } from '../../core/i18n/language.service';
import { money as formatMoney } from '../../shared/money';
import { Dialogs } from '../../shared/dialogs';
import { EmptyState, SkeletonGrid } from '../../shared/states';
import { ShareButton } from '../../shared/share-button';
import { memberNumber, readNumbers, setPercent } from './set-card';
import { SetEditor } from './set-editor';

type Filter = 'all' | 'missing' | 'owned' | 'duplicates';

const MAX_MARKS = 500;

/**
 * Un set (/h/:hobby/lists/:key, ADR-116): la lista numerada con lo que tengo; tocar una carta la
 * marca o desmarca en mi colección, y «Marcar por números» marca muchas de una vez. Se sigue como
 * objetivo con fecha y aviso cuando se vende algo que falta. En un set propio, se añaden cartas.
 */
/** Lo que se espera a que se deje de pulsar. */
const SETTLE_MS = 500;

interface CopiesChange {
  /** Copias que tiene el servidor, y si estaba en la lista de deseos: a lo que se vuelve si falla. */
  saved: number;
  wished: boolean;
  wanted: number;
  sending: boolean;
  timer?: ReturnType<typeof setTimeout>;
  forget: () => void;
}

@Component({
  selector: 'hc-set-detail',
  imports: [
    BackLink,
    NgTemplateOutlet,
    RouterLink,
    MatAutocompleteModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    ListFilters,
    MatSlideToggleModule,
    MatTooltipModule,
    ShareButton,
    TranslocoDirective,
    CoverPlaceholder,
    EmptyState,
    SetEditor,
    SkeletonGrid,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (!detail()) {
        @if (notFound()) {
          <hc-empty-state icon="style" [title]="t('sets.notFound')" />
        } @else {
          <hc-skeleton-grid [count]="8" />
        }
      } @else {
        @let s = summary()!;
        <div class="top">
          <a class="back" mat-button [hcBack]="['/h', hobby(), 'lists']">
            <mat-icon>arrow_back</mat-icon>{{ t('sets.titlePublic') }}
          </a>
          @if (s.kind !== 'LIST' || s.publicSet) {
            <hc-share-button
              class="share"
              [title]="s.name"
              [path]="'/h/' + hobby() + '/lists/' + encode(s.key)"
            />
          }
          @if (tucks()) {
            <button
              mat-button
              type="button"
              class="hc-labelled"
              [attr.aria-expanded]="options()"
              (click)="options.set(!options())"
            >
              <mat-icon>tune</mat-icon>{{ t('sets.options') }}
            </button>
          }
        </div>
        <header class="head">
          <div class="info">
            <h1 class="page-title">{{ s.name }}</h1>
            <p class="meta">
              {{ t('sets.kind.' + s.kind) }}
              @if (s.groupLabel) {
                · {{ s.groupLabel }}
              }
              @if (s.owner && !s.mine) {
                ·
                <a [routerLink]="['/u', s.owner]">{{ t('sets.by', { user: s.owner }) }}</a>
              }
              @if (s.kind === 'LIST' && !s.publicSet) {
                · <mat-icon class="inline">lock</mat-icon>{{ t('sets.private') }}
              }
            </p>
            @if (s.description) {
              <p class="desc">{{ s.description }}</p>
            }
          </div>
          @if (s.owned !== undefined && s.owned !== null) {
            <div class="progress">
              <strong>{{
                t('sets.progress', { owned: s.owned, total: s.total, percent: percent() })
              }}</strong>
              <mat-progress-bar
                mode="determinate"
                [value]="percent()"
                [attr.aria-label]="t('sets.progressLabel', { name: s.name })"
              />
              @if (s.owned === s.total && s.total > 0) {
                <span class="done"
                  ><mat-icon>emoji_events</mat-icon>{{ t('sets.completeLong') }}</span
                >
              } @else if (s.duplicates) {
                <span class="muted">{{ t('sets.duplicates', { count: s.duplicates }) }}</span>
              }
            </div>
          }
        </header>

        <!-- Lo que vale y lo que costaría acabarla, con el precio de cada carta (ADR-193) -->
        @if (prices(); as p) {
          <section class="money" [attr.aria-label]="t('sets.money.title')">
            <div>
              <strong>{{ money(p.total, p.currency) }}</strong><span>{{
                t('sets.money.total')
              }}</span>
            </div>
            @if (collects()) {
              <div>
                <strong>{{ money(p.mine, p.currency) }}</strong><span>{{
                  t('sets.money.mine')
                }}</span>
              </div>
              @if (p.missing > 0) {
                <div>
                  <strong>{{ money(p.missing, p.currency) }}</strong><span>{{
                    t('sets.money.missing')
                  }}</span>
                </div>
              }
            }
            @if (p.unpriced) {
              <p class="muted">{{ t('sets.money.unpriced', { count: p.unpriced }) }}</p>
            }
          </section>
        }

        @if (auth.isAuthenticated()) {
          <section
            class="follow"
            [class.tucked]="tucked()"
            [attr.aria-label]="t('sets.followTitle')"
          >
            @if (!s.follow) {
              <button mat-flat-button type="button" (click)="follow(false, null, false)">
                <mat-icon>bookmark_add</mat-icon>{{ t('sets.follow') }}
              </button>
              @if (collects()) {
                <button mat-stroked-button type="button" (click)="follow(true, null, true)">
                  <mat-icon>flag</mat-icon>{{ t('sets.makeGoal') }}
                </button>
              }
            } @else {
              @if (collects()) {
                <mat-slide-toggle
                  [checked]="s.follow.goal"
                  (change)="follow($event.checked, s.follow.goalDue ?? null, s.follow.alertOnSale)"
                  >{{ t('sets.isGoal') }}</mat-slide-toggle
                >
              }
              @if (collects() && s.follow.goal) {
                <mat-form-field subscriptSizing="dynamic" class="due">
                  <mat-label>{{ t('sets.dueLabel') }}</mat-label>
                  <input
                    matInput
                    type="date"
                    [min]="today"
                    [value]="s.follow.goalDue ?? ''"
                    (change)="follow(true, $any($event.target).value || null, s.follow.alertOnSale)"
                  />
                </mat-form-field>
              }
              <mat-slide-toggle
                [checked]="s.follow.alertOnSale"
                (change)="follow(s.follow.goal, s.follow.goalDue ?? null, $event.checked)"
                >{{ t('sets.alertOnSale') }}</mat-slide-toggle
              >
              @if (!s.mine) {
                <button mat-button type="button" (click)="unfollow()">
                  <mat-icon>bookmark_remove</mat-icon>{{ t('sets.unfollow') }}
                </button>
              }
            }
            @if (s.kind === 'LIST') {
              @if (s.mine) {
                <button mat-stroked-button type="button" (click)="share()">
                  <mat-icon>group_add</mat-icon>{{ t('listShare.share') }}
                </button>
              } @else {
                <button mat-stroked-button type="button" (click)="copy()">
                  <mat-icon>content_copy</mat-icon>{{ t('listShare.copy') }}
                </button>
              }
              <button mat-stroked-button type="button" (click)="useInList()">
                <mat-icon>playlist_add_check</mat-icon>{{ t('listFill.use') }}
              </button>
            }
            @if (missingNotWished() > 0) {
              <button mat-stroked-button type="button" (click)="wishlistMissing()">
                <mat-icon>favorite_border</mat-icon>{{ t('sets.wishlistMissing') }}
              </button>
            }
            @if (canChooseCover() && !choosing() && !editing()) {
              <button mat-stroked-button type="button" (click)="startChoosing()">
                <mat-icon>wallpaper</mat-icon>{{ t('sets.cover.choose') }}
              </button>
            }
            @if (canEdit() && !choosing() && !editing()) {
              <button mat-stroked-button type="button" (click)="startEditing()">
                <mat-icon>edit</mat-icon>{{ t('sets.edit.title') }}
              </button>
            }
          </section>

          <!-- La portada de la expansión la puede elegir la administración (ADR-173) -->
          @if (choosing()) {
            <section class="choosing" role="status" animate.enter="hc-unfold">
              <mat-icon aria-hidden="true">wallpaper</mat-icon>
              <p>
                {{
                  detail()?.coverChosen
                    ? t('sets.cover.leadChosen', { title: s.cover?.title })
                    : t('sets.cover.lead')
                }}
              </p>
              @if (detail()?.coverChosen) {
                <button mat-stroked-button type="button" [disabled]="busy()" (click)="clearCover()">
                  <mat-icon>auto_awesome</mat-icon>{{ t('sets.cover.auto') }}
                </button>
              }
              <button mat-button type="button" class="hc-labelled" (click)="choosing.set(false)">
                {{ t('common.cancel') }}
              </button>
            </section>
          }

          @if (s.mine) {
            <section class="own" [class.tucked]="tucked()" [attr.aria-label]="t('sets.ownTitle')">
              <mat-form-field subscriptSizing="dynamic" class="add">
                <mat-label>{{ t('sets.addCards') }}</mat-label>
                <mat-icon matPrefix>add</mat-icon>
                <input
                  matInput
                  #addInput
                  [matAutocomplete]="auto"
                  (input)="suggest(addInput.value)"
                />
                <mat-autocomplete
                  #auto="matAutocomplete"
                  (optionSelected)="add($event.option.value); addInput.value = ''"
                >
                  @for (o of suggestions(); track o.id) {
                    <mat-option [value]="o">{{ o.title }} · {{ o.contentTypeName }}</mat-option>
                  }
                </mat-autocomplete>
              </mat-form-field>
              <mat-slide-toggle [checked]="s.publicSet" (change)="setPublic($event.checked)">{{
                t('sets.public')
              }}</mat-slide-toggle>
              <button mat-button type="button" (click)="rename()">
                <mat-icon>edit</mat-icon>{{ t('sets.rename') }}
              </button>
              <button mat-button type="button" class="danger" (click)="remove()">
                <mat-icon>delete</mat-icon>{{ t('sets.delete') }}
              </button>
            </section>
          }
        } @else {
          <p class="muted">{{ t('sets.loginToMark') }}</p>
        }

        @if (editing()) {
          <hc-set-editor
            [set]="s"
            [hobby]="hobby()"
            [members]="members()"
            (changed)="load(hobby(), key())"
            (closed)="editing.set(false)"
          />
        } @else if (members().length) {
          <div class="filters">
            @if (collects()) {
              <mat-button-toggle-group
                hideSingleSelectionIndicator
                [value]="filter()"
                (change)="filter.set($event.value)"
                [attr.aria-label]="t('sets.filterLabel')"
              >
                <mat-button-toggle value="all">{{ t('sets.filter.all') }}</mat-button-toggle>
                <mat-button-toggle value="missing">{{
                  t('sets.filter.missing')
                }}</mat-button-toggle>
                <mat-button-toggle value="owned">{{ t('sets.filter.owned') }}</mat-button-toggle>
                <mat-button-toggle value="duplicates">{{
                  t('sets.filter.duplicates')
                }}</mat-button-toggle>
              </mat-button-toggle-group>
            }
          </div>

          @if (collects() && !choosing()) {
            <form
              class="bulk"
              [class.tucked]="tucked()"
              (submit)="$event.preventDefault(); markNumbers(nums.value, true)"
            >
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('sets.byNumbers') }}</mat-label>
                <input #nums matInput [placeholder]="t('sets.byNumbersHint')" />
              </mat-form-field>
              <button mat-flat-button type="submit" [disabled]="busy()">
                {{ t('sets.markOwned') }}
              </button>
              <button
                mat-stroked-button
                type="button"
                [disabled]="busy()"
                (click)="markNumbers(nums.value, false)"
              >
                {{ t('sets.markMissing') }}
              </button>
              @if (filtering.narrowed() && visibleMissing().length) {
                <button mat-button type="button" [disabled]="busy()" (click)="markVisible()">
                  {{ t('sets.markVisible', { count: visibleMissing().length }) }}
                </button>
              }
            </form>
          }

          <hc-list-filters [state]="filtering">
            <p class="muted shown">{{ t('sets.shown', { count: visible().length }) }}</p>
            <ul class="checklist" role="list">
              @for (m of visible(); track m.item.id) {
                <li
                  class="tile"
                  [class.owned]="!choosing() && m.quantity > 0"
                  [class.plain]="!collects()"
                  [class.pick]="choosing()"
                >
                  @if (choosing()) {
                    <button
                      type="button"
                      class="toggle"
                      [attr.aria-pressed]="m.item.id === s.cover?.id"
                      [class.current]="m.item.id === s.cover?.id"
                      [disabled]="busy() || !m.item.coverUrl || m.added"
                      (click)="chooseCover(m)"
                    >
                      <ng-container
                        [ngTemplateOutlet]="tileBody"
                        [ngTemplateOutletContext]="{ $implicit: m }"
                      />
                    </button>
                  } @else {
                    <a class="toggle" [routerLink]="['/h', hobby(), 'items', m.item.id]">
                      <ng-container
                        [ngTemplateOutlet]="tileBody"
                        [ngTemplateOutletContext]="{ $implicit: m }"
                      />
                    </a>
                    @if (auth.isAuthenticated()) {
                      @if (m.quantity > 0) {
                        <div class="copies" animate.enter="hc-unfold">
                          <button
                            type="button"
                            mat-icon-button
                            [attr.aria-label]="
                              t(m.quantity > 1 ? 'sets.copyLess' : 'sets.removeOne', {
                                title: m.item.title,
                              })
                            "
                            (click)="m.quantity > 1 ? copies(m, -1) : toggle(m)"
                          >
                            <mat-icon>{{ m.quantity > 1 ? 'remove' : 'delete' }}</mat-icon>
                          </button>
                          <span>
                            <span aria-hidden="true">{{ m.quantity }}</span>
                            <span class="cdk-visually-hidden">{{
                              t('sets.copies', { count: m.quantity })
                            }}</span>
                          </span>
                          <button
                            type="button"
                            mat-icon-button
                            [disabled]="m.quantity >= 999"
                            [attr.aria-label]="t('sets.copyMore', { title: m.item.title })"
                            (click)="copies(m, 1)"
                          >
                            <mat-icon>add</mat-icon>
                          </button>
                        </div>
                      } @else if (collects()) {
                        <button
                          type="button"
                          class="own"
                          [attr.aria-label]="t('sets.addOneNamed', { title: m.item.title })"
                          (click)="toggle(m)"
                        >
                          <mat-icon>add</mat-icon>{{ t('sets.addOne') }}
                        </button>
                      }
                      @if (summary()?.mine) {
                        <button
                          type="button"
                          class="drop"
                          mat-icon-button
                          [matTooltip]="t('sets.removeCard')"
                          [attr.aria-label]="t('sets.removeCardNamed', { title: m.item.title })"
                          (click)="removeItem(m)"
                        >
                          <mat-icon>close</mat-icon>
                        </button>
                      }
                    }
                  }
                </li>
              }
            </ul>
          </hc-list-filters>
          <ng-template #tileBody let-m>
            <span class="cover">
              @if (m.item.coverUrl && !broken().has(m.item.id)) {
                <img
                  [src]="m.item.coverUrl"
                  alt=""
                  loading="lazy"
                  (error)="markBroken(m.item.id)"
                />
              } @else {
                <hc-cover-placeholder
                  [title]="m.item.title"
                  icon="style"
                  [hobby]="hobby()"
                  [detail]="s.name + ' ' + numberOf(m)"
                />
              }
              @if (choosing() ? m.item.id === s.cover?.id : m.quantity > 0) {
                <span class="check card-owned"><mat-icon>check</mat-icon></span>
              }
              @if (m.quantity > 1) {
                <span class="qty">×{{ m.quantity }}</span>
              }
            </span>
            <span class="label">
              <span class="num">{{ numberOf(m) }}</span>
              <span class="title">{{ m.item.title }}</span>
              @if (m.rarityLabel) {
                <span class="rar">{{ m.rarityLabel }}</span>
              }
              @if (m.item.market?.amountCents) {
                <span class="cost card-price">{{
                  money(m.item.market.amountCents, m.item.market.currency ?? 'EUR')
                }}</span>
              }
              @if (m.quantity === 0 && m.inWishlist) {
                <mat-icon class="wished" [attr.aria-label]="t('sets.inWishlist')"
                  >favorite</mat-icon
                >
              }
            </span>
          </ng-template>
        } @else {
          <hc-empty-state
            icon="style"
            [title]="t(s.mine ? 'sets.emptyOwnTitle' : 'sets.emptySet')"
            [text]="s.mine ? t('sets.emptyOwnText') : undefined"
          />
        }
      }
    </ng-container>
  `,
  styles: `
    .back {
      margin: -8px 0 8px -8px;
    }
    .head {
      display: flex;
      flex-wrap: wrap;
      gap: 16px;
      align-items: flex-end;
      justify-content: space-between;
      margin-bottom: 16px;
      .page-title {
        margin-bottom: 4px;
        overflow-wrap: anywhere;
      }
    }
    .info {
      flex: 1 1 280px;
      min-width: 0;
    }
    .meta,
    .muted,
    .desc {
      color: var(--mat-sys-on-surface-variant);
      margin: 0;
    }
    .desc {
      margin-top: 8px;
    }
    .inline {
      font-size: 16px;
      width: 16px;
      height: 16px;
      vertical-align: -3px;
    }
    .progress {
      flex: 0 1 280px;
      display: flex;
      flex-direction: column;
      gap: 6px;
      min-width: 200px;
    }
    .done {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      color: var(--mat-sys-primary);
    }
    .follow,
    .own,
    .filters,
    .bulk {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 12px;
      margin-bottom: 16px;
    }
    .money {
      display: flex;
      flex-wrap: wrap;
      gap: 8px 28px;
      align-items: baseline;
      margin-bottom: 16px;
      div {
        display: flex;
        flex-direction: column;
      }
      strong {
        font: var(--mat-sys-title-large);
        font-variant-numeric: tabular-nums;
      }
      span,
      p {
        font: var(--mat-sys-body-small);
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .cost {
      margin-left: auto;
      font: var(--mat-sys-label-medium);
      font-variant-numeric: tabular-nums;
    }
    .top {
      display: flex;
      align-items: center;
      justify-content: space-between;
      margin-bottom: 8px;
      .back {
        margin-block: 0;
        min-width: 0;
        flex-shrink: 1;
      }
    }
    /* Móvil (ADR-222): recogido tras «Opciones»; en una lista propia, añadir cartas sigue a mano */
    .tucked:not(.own),
    .own.tucked > :not(.add) {
      display: none;
    }
    .own.tucked {
      padding: 0;
      background: none;
    }
    .follow:not(.tucked),
    .own:not(.tucked) {
      padding: 12px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
    }
    .choosing {
      position: sticky;
      top: 8px;
      z-index: 2;
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 12px;
      margin-bottom: 16px;
      padding: 12px 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      p {
        flex: 1 1 240px;
        margin: 0;
      }
    }
    @media (max-width: 599.98px) {
      .head {
        gap: 8px;
        margin-bottom: 8px;
      }
      .progress {
        flex: 1 1 100%;
      }
      .money {
        gap: 2px 14px;
        margin-bottom: 12px;
        div {
          flex-direction: row;
          align-items: baseline;
          gap: 4px;
        }
        strong {
          font: var(--mat-sys-title-small);
        }
      }
    }
    .due {
      width: 180px;
    }
    .add {
      flex: 1 1 260px;
      max-width: 420px;
    }
    .filters mat-button-toggle-group {
      max-width: 100%;
      flex-wrap: wrap;
    }
    .bulk mat-form-field {
      flex: 1 1 220px;
      max-width: 320px;
    }
    .danger {
      color: var(--mat-sys-error);
    }
    .shown {
      margin-bottom: 8px;
    }
    .checklist {
      list-style: none;
      margin: 0;
      padding: 0;
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(var(--hc-card-min, 140px), 1fr));
      gap: 10px;
    }
    .tile {
      position: relative;
      min-width: 0;
    }
    .toggle {
      display: flex;
      flex-direction: column;
      width: 100%;
      padding: 0;
      border: 2px solid transparent;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      color: inherit;
      font: inherit;
      text-align: left;
      text-decoration: none;
      cursor: pointer;
      overflow: hidden;
      &:focus-visible {
        outline: 2px solid var(--mat-sys-primary);
        outline-offset: 2px;
      }
      &:disabled {
        cursor: progress;
      }
    }
    .tile:not(.owned, .pick, .plain) .cover img,
    .tile:not(.owned, .pick, .plain) .cover hc-cover-placeholder {
      opacity: 0.45;
      filter: grayscale(0.7);
    }
    .tile.owned .toggle,
    .tile .toggle.current {
      border-color: var(--mat-sys-primary);
    }
    .cover {
      position: relative;
      display: block;
      aspect-ratio: 5 / 7;
      background: var(--mat-sys-surface-container-high);
      img,
      hc-cover-placeholder {
        width: 100%;
        height: 100%;
        object-fit: contain;
        display: block;
      }
    }
    .check {
      position: absolute;
      top: 6px;
      left: 6px;
      width: 28px;
      height: 28px;
      border-radius: 50%;
      display: grid;
      place-items: center;
      background: var(--mat-sys-primary);
      color: var(--mat-sys-on-primary);
      mat-icon {
        font-size: 18px;
        width: 18px;
        height: 18px;
      }
    }
    .qty {
      position: absolute;
      bottom: 6px;
      left: 6px;
      padding: 0 6px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      font: var(--mat-sys-label-medium);
    }
    .copies,
    .own {
      display: flex;
      align-items: center;
      box-sizing: border-box;
      width: 100%;
      height: 40px;
      margin-top: 4px;
      border-radius: var(--hc-control-radius);
    }
    .copies {
      justify-content: space-between;
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      font: var(--mat-sys-label-large);
      button {
        --mat-icon-button-state-layer-size: 40px;
        --mat-icon-button-icon-color: currentColor;
        flex: none;
        width: 40px;
        height: 40px;
        padding: 8px;
      }
    }
    .own {
      justify-content: center;
      gap: 4px;
      padding: 0 8px;
      border: 1px solid var(--mat-sys-outline);
      background: none;
      color: var(--mat-sys-primary);
      font: var(--mat-sys-label-large);
      cursor: pointer;
      &:hover {
        background: color-mix(in srgb, var(--mat-sys-primary) 10%, transparent);
      }
      mat-icon {
        font-size: 18px;
        width: 18px;
        height: 18px;
      }
    }
    .drop {
      position: absolute;
      top: 2px;
      right: 2px;
      background: color-mix(in srgb, var(--mat-sys-surface) 80%, transparent);
    }
    .label {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 2px 6px;
      padding: 8px;
    }
    .num {
      font: var(--mat-sys-label-large);
      color: var(--mat-sys-primary);
    }
    .title {
      flex: 1 1 100%;
      font: var(--mat-sys-body-small);
      overflow-wrap: anywhere;
    }
    .rar {
      font: var(--mat-sys-label-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .wished {
      font-size: 16px;
      width: 16px;
      height: 16px;
      color: var(--mat-sys-error);
    }
    @media (max-width: 599px) {
      .checklist {
        grid-template-columns: repeat(3, minmax(0, 1fr));
        gap: 6px;
      }
      .label {
        padding: 6px;
      }
    }
  `,
})
export class SetDetail implements OnDestroy {
  protected readonly encode = encodeURIComponent;
  private readonly api = inject(Api);
  private readonly sections = inject(HobbySections);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly dialogs = inject(Dialogs);
  private readonly dialog = inject(MatDialog);
  private readonly transloco = inject(TranslocoService);
  protected readonly auth = inject(AuthService);
  readonly hobby = input.required<string>();
  readonly key = input.required<string>();

  protected readonly today = new Date().toISOString().slice(0, 10);
  protected readonly detail = signal<SetDetailView | null>(null);
  protected readonly notFound = signal(false);
  protected readonly busy = signal(false);
  private readonly saved = inject(SavedCopies);
  private asked = 0;
  private readonly outbox = inject(OutboxStatus);
  /** Copias cambiadas que aún no ha confirmado el servidor, por item. */
  private readonly changing = new Map<string, CopiesChange>();
  protected readonly filter = signal<Filter>('all');
  protected readonly suggestions = signal<ItemSuggestionView[]>([]);
  protected readonly broken = signal<Set<string>>(new Set());

  protected readonly summary = computed<SetSummaryView | null>(() => this.detail()?.set ?? null);
  protected readonly members = computed<SetMemberView[]>(() => this.detail()?.members ?? []);
  /** Se marca lo que se tiene: con sesión y si el hobby lleva colección (ADR-312). */
  protected readonly collects = computed(() => (this.summary()?.owned ?? null) !== null);
  protected readonly percent = computed(() => setPercent(this.summary() ?? { total: 0 }));
  /** Número de cada item (el suyo o su posición), por id. */
  private readonly numbers = computed(
    () => new Map(this.members().map((m, i) => [m.item.id, memberNumber(m, i)])),
  );
  /** En el móvil, lo que no es marcar va tras «Opciones» (ADR-222); vacía, sale todo. */
  private readonly phone = onPhone();
  protected readonly options = signal(false);
  protected readonly tucks = computed(
    () => this.phone() && this.auth.isAuthenticated() && this.members().length > 0,
  );
  protected readonly tucked = computed(() => this.tucks() && !this.options());
  /** Lo que se colecciona, contando lo que tengo de cada cosa. */
  private readonly entries = computed(() => {
    const collects = this.collects();
    return this.members().map((m) => ({ ...m, quantity: collects ? m.quantity : undefined }));
  });
  protected readonly filtering = new ItemFiltering(
    'set',
    this.entries,
    computed(() => {
      const f = this.filter();
      return this.entries().filter(
        (m) =>
          f === 'all' ||
          (f === 'missing' && !m.quantity) ||
          (f === 'owned' && !!m.quantity) ||
          (f === 'duplicates' && (m.quantity ?? 0) > 1),
      );
    }),
  );
  protected readonly visible = computed(() => {
    const byId = new Map(this.members().map((m) => [m.item.id, m]));
    return this.filtering.shown().map((e) => byId.get(e.item.id)!);
  });
  protected readonly visibleMissing = computed(() =>
    this.visible().filter((m) => m.quantity === 0),
  );
  protected readonly missingNotWished = computed(
    () => this.members().filter((m) => m.quantity === 0 && !m.inWishlist).length,
  );

  private readonly language = inject(LanguageService);
  /** Lo que vale entera, lo mío y lo que falta; null si sus items no tienen precio. */
  protected readonly prices = computed(() => {
    const members = this.members();
    const priced = members.filter((m) => m.item.market?.amountCents);
    if (!priced.length) return null;
    const currency = priced[0].item.market!.currency ?? 'EUR';
    const sum = (times: (m: SetMemberView) => number) =>
      priced
        .filter((m) => (m.item.market!.currency ?? 'EUR') === currency)
        .reduce((n, m) => n + m.item.market!.amountCents! * times(m), 0);
    return {
      currency,
      total: sum(() => 1),
      mine: sum((m) => m.quantity),
      missing: sum((m) => (m.quantity ? 0 : 1)),
      unpriced: members.length - priced.length,
    };
  });

  protected money(cents: number, currency: string): string {
    return formatMoney(cents, currency, this.language.current());
  }

  private suggestTimer?: ReturnType<typeof setTimeout>;

  constructor() {
    keepSignals('set', { filter: this.filter, detail: this.detail });
    effect(() => {
      const hobby = this.hobby();
      const key = this.key();
      this.auth.isAuthenticated();
      this.outbox.sent();
      untracked(() => this.load(hobby, key));
    });
  }

  /** La administración toca una carta y pasa a ser la portada, en vez de marcarla como mía (ADR-173). */
  protected readonly choosing = signal(false);
  protected readonly canChooseCover = computed(
    () => this.summary()?.kind === 'CARD' && this.auth.hasPermission('content.item.write'),
  );

  protected startChoosing(): void {
    this.filter.set('all');
    this.options.set(false);
    this.choosing.set(true);
  }

  /** El equipo cambia una expansión o una serie del catálogo (ADR-379). */
  protected readonly editing = signal(false);
  protected readonly canEdit = computed(
    () => this.summary()?.kind !== 'LIST' && this.auth.hasPermission('content.item.write'),
  );

  protected startEditing(): void {
    this.options.set(false);
    this.editing.set(true);
  }

  protected chooseCover(m: SetMemberView): Promise<void> {
    return this.saveCover(
      () => this.api.invoke(chooseSetCover, { id: m.item.id }),
      'sets.cover.saved',
    );
  }

  protected async clearCover(): Promise<void> {
    const cover = this.summary()?.cover;
    if (cover) {
      await this.saveCover(
        () => this.api.invoke(clearSetCover, { id: cover.id }),
        'sets.cover.cleared',
      );
    }
  }

  private async saveCover(save: () => Promise<unknown>, message: string): Promise<void> {
    this.busy.set(true);
    try {
      await save();
      this.choosing.set(false);
      await this.load(this.hobby(), this.key());
      this.toast(message);
    } catch (e) {
      this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 4000 });
    } finally {
      this.busy.set(false);
    }
  }

  protected numberOf(m: SetMemberView): string {
    return this.numbers().get(m.item.id) ?? '';
  }

  protected markBroken(id: string): void {
    this.broken.update((b) => new Set(b).add(id));
  }

  /** El botón de debajo de una carta: la añade a la colección o la quita (al momento; si falla, vuelve atrás). */
  protected toggle(m: SetMemberView): void {
    this.setCopies(m.item.id, m.quantity ? 0 : 1);
  }

  protected async markNumbers(text: string, owned: boolean): Promise<void> {
    const { picks: wanted, unknown } = readNumbers(text, [...this.numbers().values()]);
    // Lo que no encaja se dice siempre, aunque el resto valga
    const missed = unknown.length
      ? this.transloco.translate('sets.notUnderstood', { what: unknown.slice(0, 6).join(', ') })
      : '';
    const extra = owned
      ? this.members().filter((m) => (wanted.get(this.numberOf(m)) ?? 0) > 1)
      : [];
    const ids = this.members()
      .filter((m) => wanted.has(this.numberOf(m)) && m.quantity > 0 !== owned)
      .map((m) => m.item.id);
    if (!wanted.size) {
      this.toast('sets.noNumbers');
      return;
    }
    if (!ids.length && !extra.length) {
      this.say(
        this.transloco.translate(owned ? 'sets.alreadyOwned' : 'sets.alreadyMissing'),
        missed,
      );
      return;
    }
    if (ids.length) await this.mark(ids, owned, missed);
    for (const m of extra) this.setCopies(m.item.id, wanted.get(this.numberOf(m))!);
    if (!ids.length) {
      this.say(this.transloco.translate('sets.marked', { count: extra.length }), missed);
    }
  }

  private say(...texts: string[]): void {
    this.snack.open(texts.filter(Boolean).join(' · '), undefined, { duration: 5000 });
  }

  protected markVisible(): void {
    this.mark(
      this.visibleMissing().map((m) => m.item.id),
      true,
    );
  }

  private async mark(ids: string[], owned: boolean, note = ''): Promise<void> {
    const d = this.detail();
    if (!d || !ids.length) return;
    this.asked++;
    const batch = ids.slice(0, MAX_MARKS);
    const chosen = new Set(batch);
    const before = d;
    const was = new Map(d.members.filter((m) => chosen.has(m.item.id)).map((m) => [m.item.id, m]));
    this.patchMembers((m) =>
      chosen.has(m.item.id)
        ? {
            ...m,
            quantity: owned ? Math.max(1, m.quantity) : 0,
            inWishlist: !owned && m.inWishlist,
          }
        : m,
    );
    // Una carta no para a las demás; muchas de golpe, sí
    const many = batch.length > 1;
    if (many) this.busy.set(true);
    const send = () =>
      this.api.invoke(markSetItems, { key: this.key(), body: { itemIds: batch, owned } });
    try {
      const set = await (many
        ? send()
        : inOrder(batch[0], send, itemPatch(batch[0], { inCollection: owned })));
      this.detail.update((x) => (x ? { ...x, set: { ...x.set, ...set } } : x));
      if (batch.length > 1 || note) {
        this.say(
          this.transloco.translate(owned ? 'sets.marked' : 'sets.unmarked', {
            count: batch.length,
          }),
          note,
        );
      }
      if (set.total > 0 && set.owned === set.total && before.set.owned !== set.total) {
        this.toast('sets.completedToast');
      }
    } catch (e) {
      // Solo lo que ha fallado: mientras tanto se ha podido marcar otra cosa
      this.patchMembers((m) => was.get(m.item.id) ?? m);
      this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 4000 });
    } finally {
      if (many) this.busy.set(false);
    }
  }

  /** Una copia más o menos (las repetidas); con una sola, el botón la quita del todo. */
  protected copies(m: SetMemberView, delta: number): void {
    const quantity = Math.min(999, Math.max(1, m.quantity + delta));
    if (quantity !== m.quantity) this.setCopies(m.item.id, quantity);
  }

  /** Se ve ya, y cuando se deja de pulsar se envía solo el total (ADR-284). */
  private setCopies(itemId: string, quantity: number): void {
    this.asked++;
    const now = this.detail()?.members.find((m) => m.item.id === itemId);
    if (!now) return;
    const c: CopiesChange = this.changing.get(itemId) ?? {
      saved: now.quantity,
      wished: now.inWishlist,
      wanted: 0,
      sending: false,
      forget: () => undefined,
    };
    this.changing.set(itemId, c);
    c.wanted = quantity;
    this.showCopies(itemId, quantity, quantity > 0 ? false : now.inWishlist);
    c.forget();
    c.forget = keepUnsent(
      itemPatch(itemId, quantity ? { inCollection: true, quantity } : { inCollection: false }),
    );
    clearTimeout(c.timer);
    if (!c.sending) c.timer = setTimeout(() => void this.sendCopies(itemId, c), SETTLE_MS);
  }

  private async sendCopies(itemId: string, c: CopiesChange): Promise<void> {
    c.timer = undefined;
    c.sending = true;
    try {
      while (c.wanted !== c.saved) {
        const { wanted } = c;
        if (!wanted !== !c.saved) {
          const before = this.detail()?.set;
          const set = await inOrder(itemId, () =>
            this.api.invoke(markSetItems, {
              key: this.key(),
              body: { itemIds: [itemId], owned: wanted > 0 },
            }),
          );
          c.saved = Math.min(wanted, 1);
          this.detail.update((x) => (x ? { ...x, set: { ...x.set, ...set } } : x));
          if (set.total > 0 && set.owned === set.total && before?.owned !== set.total) {
            this.toast('sets.completedToast');
          }
          continue;
        }
        const body = { quantity: wanted };
        await inOrder(itemId, () => this.api.invoke(patchMyItem, { itemId, body }));
        c.saved = wanted;
        this.countDuplicates();
      }
    } catch (e) {
      // Guardado en el dispositivo (ADR-251): se queda como se ve
      if (!isSavedForLater(e)) this.showCopies(itemId, c.saved, !c.saved && c.wished);
      this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 4000 });
    } finally {
      c.forget();
      this.changing.delete(itemId);
    }
  }

  private showCopies(itemId: string, quantity: number, inWishlist: boolean): void {
    this.patchMembers((x) => (x.item.id === itemId ? { ...x, quantity, inWishlist } : x));
  }

  private countDuplicates(): void {
    this.detail.update((x) =>
      x
        ? {
            ...x,
            set: {
              ...x.set,
              duplicates: x.members.reduce((n, y) => n + Math.max(0, y.quantity - 1), 0),
            },
          }
        : x,
    );
  }

  ngOnDestroy(): void {
    // Lo último pulsado se guarda aunque se salga del set
    for (const [itemId, c] of this.changing) {
      if (!c.timer) continue;
      clearTimeout(c.timer);
      void this.sendCopies(itemId, c);
    }
  }

  protected async follow(
    goal: boolean,
    goalDue: string | null,
    alertOnSale: boolean,
  ): Promise<void> {
    try {
      const set = await this.api.invoke(followSet, {
        key: this.key(),
        body: { goal, goalDue: goal ? (goalDue ?? undefined) : undefined, alertOnSale },
      });
      this.detail.update((x) => (x ? { ...x, set: { ...x.set, ...set } } : x));
    } catch (e) {
      this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 4000 });
    }
  }

  protected async unfollow(): Promise<void> {
    try {
      await this.api.invoke(unfollowSet, { key: this.key() });
      this.detail.update((x) => (x ? { ...x, set: { ...x.set, follow: undefined } } : x));
    } catch (e) {
      this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 4000 });
    }
  }

  protected async wishlistMissing(): Promise<void> {
    const count = this.missingNotWished();
    const ok = await this.dialogs.confirm(
      this.transloco.translate('sets.wishlistConfirm', { count }),
    );
    if (!ok) return;
    try {
      const r = await this.api.invoke(wishlistSetMissing, { key: this.key() });
      this.toast('sets.wishlisted', { count: r.added });
      await this.load(this.hobby(), this.key());
    } catch (e) {
      this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 4000 });
    }
  }

  // --- Set propio (una lista marcada como set) ------------------------------------------

  /** Compartir un set propio (ADR-141): es una lista. */
  protected share(): void {
    const s = this.summary()!;
    void openListShare(this.dialog, {
      id: this.listId(),
      name: s.name,
      path: `/h/${this.hobby()}/lists/${this.key()}`,
      isPublic: s.publicSet,
    });
  }

  /** Llevar sus items a otra lista, nueva o mía (ADR-146). */
  protected useInList(): void {
    void openListFill(this.dialog, {
      id: this.listId(),
      name: this.summary()!.name,
      mode: 'use',
    });
  }

  /** Copia mía y privada del set de otra persona. */
  protected async copy(): Promise<void> {
    try {
      const l = await this.api.invoke(copyList, { id: this.listId() });
      this.snack.open(this.transloco.translate('listShare.copyDone'), undefined, {
        duration: 4000,
      });
      await this.router.navigate(['/h', this.hobby(), 'lists', 'list:' + l.id]);
    } catch (e) {
      this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 });
    }
  }

  private listId(): string {
    return this.key().slice('list:'.length);
  }

  protected suggest(q: string): void {
    clearTimeout(this.suggestTimer);
    if (q.trim().length < 2) {
      this.suggestions.set([]);
      return;
    }
    this.suggestTimer = setTimeout(async () => {
      try {
        const owned = new Set(this.members().map((m) => m.item.id));
        const r = await this.api.invoke(autocompleteItems, {
          q,
          hobby: this.hobby(),
          section: this.sections.current(this.hobby())?.code,
          limit: 10,
        });
        this.suggestions.set(r.filter((o) => !owned.has(o.id)));
      } catch {
        this.suggestions.set([]);
      }
    }, 250);
  }

  protected async add(item: ItemSuggestionView): Promise<void> {
    try {
      await this.api.invoke(addListItem, { id: this.listId(), itemId: item.id, body: {} });
      this.suggestions.set([]);
      await this.load(this.hobby(), this.key());
    } catch (e) {
      this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 4000 });
    }
  }

  protected async removeItem(m: SetMemberView): Promise<void> {
    await this.api.invoke(removeListItem, { id: this.listId(), itemId: m.item.id });
    await this.load(this.hobby(), this.key());
  }

  protected async setPublic(value: boolean): Promise<void> {
    await this.saveList({ visibility: value ? 'PUBLIC' : 'PRIVATE' });
  }

  protected async rename(): Promise<void> {
    const s = this.summary();
    if (!s) return;
    const name = await this.dialogs.prompt({
      title: this.transloco.translate('sets.rename'),
      label: this.transloco.translate('sets.createName'),
      value: s.name,
      maxLength: 100,
    });
    if (name) await this.saveList({ name });
  }

  protected async remove(): Promise<void> {
    const s = this.summary();
    if (!s) return;
    const ok = await this.dialogs.confirm(
      this.transloco.translate('sets.deleteConfirm', { name: s.name }),
      { danger: true, confirmKey: 'sets.delete' },
    );
    if (!ok) return;
    await this.api.invoke(deleteList, { id: this.listId() });
    await this.router.navigate(['/h', this.hobby(), 'lists']);
  }

  private async saveList(change: {
    name?: string;
    visibility?: 'PUBLIC' | 'PRIVATE';
  }): Promise<void> {
    const s = this.summary();
    if (!s) return;
    try {
      await this.api.invoke(updateList, {
        id: this.listId(),
        body: {
          name: change.name ?? s.name,
          description: s.description,
          visibility: change.visibility ?? (s.publicSet ? 'PUBLIC' : 'PRIVATE'),
          hobby: this.hobby(),
          ranked: false,
          set: true,
        },
      });
      await this.load(this.hobby(), this.key());
    } catch (e) {
      this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 4000 });
    }
  }

  private patchMembers(fn: (m: SetMemberView) => SetMemberView): void {
    this.detail.update((x) => (x ? { ...x, members: x.members.map(fn) } : x));
  }

  private toast(key: string, params?: Record<string, unknown>): void {
    this.snack.open(this.transloco.translate(key, params), undefined, { duration: 3000 });
  }

  protected async load(hobby: string, key: string): Promise<void> {
    try {
      const asked = ++this.asked;
      await this.saved.load(getSet, { hobby, key }, (set) => {
        // Otra carga, o algo marcado mientras llegaba: manda lo que se ve
        if (asked !== this.asked || this.changing.size) return;
        this.detail.set(set);
        this.sections.follow(hobby, set.set.group);
        this.notFound.set(false);
      });
    } catch {
      this.detail.set(null);
      this.notFound.set(true);
    }
  }
}
