import { achievementsOf, percentOf } from '../../shared/item-progress';
import { StarRating } from '../../shared/star-rating';
import { DatePill } from '../../shared/date-pill';
import { OutboxStatus } from '../../core/network/outbox';
import { keepUnsent, UnsentChange } from '../../core/network/unsent';
import { soldKey, soldParams } from '../../shared/sold';
import { EditionSelect } from '../../shared/editions';
import { RecordPreferences } from '../../core/collection/record-preferences.service';
import { MyItems } from '../../core/collection/my-items.service';
import {
  Component,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule } from '@angular/material/menu';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { WishlistAlert } from './wishlist-alert';
import { addListItem } from '../../api/fn/lists-controller/add-list-item';
import { createList } from '../../api/fn/lists-controller/create-list';
import { getMyItem } from '../../api/fn/collection-controller/get-my-item';
import { listSharedLists } from '../../api/fn/lists-controller/list-shared-lists';
import { listMyLists } from '../../api/fn/lists-controller/list-my-lists';
import { listTrackingStates } from '../../api/fn/collection-controller/list-tracking-states';
import { removeListItem } from '../../api/fn/lists-controller/remove-list-item';
import { saveMyItemProgress } from '../../api/fn/collection-controller/save-my-item-progress';
import { reviewCardScans } from '../../api/fn/card-scans-controller/review-card-scans';
import { saveMyItem } from '../../api/fn/collection-controller/save-my-item';
import { ListSummaryView } from '../../api/models/list-summary-view';
import { TrackingStateView } from '../../api/models/tracking-state-view';
import { UserItemRequest } from '../../api/models/user-item-request';
import { UserItemView } from '../../api/models/user-item-view';
import { AuthService } from '../../core/auth/auth.service';
import { LanguageService } from '../../core/i18n/language.service';
import { isPlanned } from '../../core/collection/quick-tracking.service';
import { ReleaseReminders } from '../../core/collection/release-reminders.service';
import { problemKey } from '../../core/errors/problem';
import { isSavedForLater } from '../../core/network/outbox';
import { SavedCopies } from '../../core/network/saved-copies';
import { MyLocations } from '../../core/collection/my-locations.service';
import { ItemCopies } from '../../shared/item-copies';
import { isUpcoming } from '../../shared/release';
import { Dialogs } from '../../shared/dialogs';
import { CardLanguages } from './card-languages';

type Changes = Partial<{ [K in keyof UserItemRequest]: UserItemRequest[K] | null }>;

/** Un cambio por enviar. */
interface Change {
  itemId: string;
  key: string;
  /** Cómo enviarlo si la web se cierra antes (ADR-284); el del item lo calcula la cola. */
  unsent?: UnsentChange;
  changes?: Changes;
  send(itemId: string, changes?: Changes): Promise<UserItemView>;
  done(next: UserItemView, before: UserItemView | null): void;
}

const CONDITIONS = ['MINT', 'NEAR_MINT', 'GOOD', 'PLAYED', 'POOR'] as const;

/**
 * Acciones del usuario sobre un item: colección (con cantidad, estado, precio…),
 * wishlist con prioridad, estado de seguimiento y listas. Cada bloque aparece solo si
 * el hobby tiene el módulo habilitado (y el tipo es coleccionable / con seguimiento).
 */
@Component({
  selector: 'hc-item-actions',
  imports: [
    StarRating,
    CardLanguages,
    DatePill,
    ItemCopies,
    EditionSelect,
    WishlistAlert,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatMenuModule,
    MatProgressBarModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <!-- Sin recuadro propio: va dentro de la cabecera de la ficha, que ya es un panel (ADR-113) -->
    <div class="actions" *transloco="let t">
      <div>
        @if (!auth.isAuthenticated()) {
          <p class="login">
            <a mat-button routerLink="/login" [queryParams]="{ returnUrl: returnUrl() }">
              <mat-icon>login</mat-icon>{{ t('itemActions.login') }}
            </a>
          </p>
        } @else if (state(); as s) {
          <div class="row main">
            @if (collectionEnabled()) {
              <button
                mat-flat-button
                class="hc-labelled"
                [class.on]="s.inCollection"
                (click)="toggleCollection()"
              >
                <!-- Al añadir o quitar, el icono nuevo entra girando (ADR-171) -->
                @if (s.inCollection) {
                  <mat-icon animate.enter="hc-swap-in">check</mat-icon>
                } @else {
                  <mat-icon animate.enter="hc-swap-in">add</mat-icon>
                }
                {{
                  s.inCollection ? t('itemActions.inCollection') : t('itemActions.addToCollection')
                }}
              </button>
            }
            @if (wishlistEnabled()) {
              <button mat-stroked-button class="hc-labelled" (click)="toggleWishlist()">
                @if (s.inWishlist) {
                  <mat-icon animate.enter="hc-heart-in">favorite</mat-icon>
                } @else {
                  <mat-icon animate.enter="hc-swap-in">favorite_border</mat-icon>
                }
                {{ s.inWishlist ? t('itemActions.inWishlist') : t('itemActions.addToWishlist') }}
              </button>
            }
            @if (upcoming()) {
              @let on = reminders.has(itemId());
              <button
                mat-stroked-button
                class="hc-labelled remind"
                [class.reminding]="on"
                [attr.aria-pressed]="on"
                (click)="reminders.toggle(itemId(), { hobby: hobby(), date: releaseDate() })"
              >
                <mat-icon>{{ on ? 'notifications_active' : 'notification_add' }}</mat-icon>{{
                  t(on ? 'reminder.active' : 'reminder.add')
                }}
              </button>
            }
            @if (listsEnabled()) {
              <button
                mat-stroked-button
                class="hc-labelled"
                [matMenuTriggerFor]="listMenu"
                (menuOpened)="loadLists()"
              >
                <mat-icon>playlist_add</mat-icon>{{ t('itemActions.lists') }}
              </button>
              <mat-menu #listMenu="matMenu">
                @for (l of lists(); track l.id) {
                  <button mat-menu-item (click)="$event.stopPropagation(); toggleList(l)">
                    <mat-icon>{{
                      l.containsItem ? 'check_box' : 'check_box_outline_blank'
                    }}</mat-icon>{{ l.name }}{{ l.ownerUsername ? ' · @' + l.ownerUsername : '' }}
                  </button>
                }
                <button mat-menu-item (click)="newList()">
                  <mat-icon>add</mat-icon>{{ t('itemActions.newList') }}
                </button>
              </mat-menu>
            }
          </div>

          <!-- Seguimiento, prioridad y aviso, uno al lado de otro mientras quepan (ADR-175) -->
          <div class="fields">
            @if (trackingEnabled() && states().length) {
              <div class="row">
                <!-- A la vista y de un toque; tocar el puesto lo quita (ADR-299) -->
                <div class="status" role="group" [attr.aria-label]="t('itemActions.tracking')">
                  @for (st of choices(); track st.code) {
                    <button
                      type="button"
                      class="hc-pill"
                      [attr.aria-pressed]="s.trackingStatus === st.code"
                      (click)="
                        save({ trackingStatus: s.trackingStatus === st.code ? null : st.code })
                      "
                    >
                      {{ st.label }}
                    </button>
                  }
                </div>
                @if (upcoming()) {
                  <p class="soon">{{ t('reminder.soon', { date: releaseDay() }) }}</p>
                }
                <!-- En los juegos, los logros: los pone Steam (ADR-303) -->
                @if (achievements(s); as won) {
                  <div class="progress">
                    <span
                      ><span
                        ><mat-icon inline>emoji_events</mat-icon
                        >{{ t('progress.achievements') }}</span
                      >
                      <strong>{{ won.unlocked }} / {{ won.total }}</strong></span
                    >
                    <mat-progress-bar
                      [value]="percent(s)"
                      [attr.aria-label]="t('progress.achievements')"
                    />
                  </div>
                }
                @for (u of upcoming() ? [] : s.units; track u.key) {
                  @let value = reached(s, u.key);
                  <div class="unit">
                    @if (u.parts) {
                      <button
                        mat-icon-button
                        [disabled]="value === 0"
                        (click)="setProgress(u.key, value - 1)"
                        [attr.aria-label]="t('itemActions.unitLess', { label: u.label })"
                      >
                        <mat-icon>remove</mat-icon>
                      </button>
                    }
                    <mat-form-field subscriptSizing="dynamic" class="count">
                      <mat-label>{{ u.label }}</mat-label>
                      <input
                        matInput
                        type="number"
                        inputmode="numeric"
                        min="0"
                        [max]="u.total ?? 20000"
                        [value]="value || ''"
                        (change)="setProgress(u.key, +$any($event.target).value || 0)"
                      />
                      @if (u.total) {
                        <span matTextSuffix>/ {{ u.total }}</span>
                      }
                    </mat-form-field>
                    @if (u.parts) {
                      <button
                        mat-stroked-button
                        [disabled]="value === (u.total ?? 20000)"
                        (click)="setProgress(u.key, value + 1)"
                        [attr.aria-label]="t('itemActions.unitMore', { label: u.label })"
                      >
                        +1
                      </button>
                    }
                  </div>
                }
                @if (s.trackingStatus && !upcoming()) {
                  <hc-date-pill
                    [label]="t('itemActions.startedAt')"
                    [value]="s.startedAt"
                    (changed)="save({ startedAt: $event })"
                  />
                  <hc-date-pill
                    [label]="t('itemActions.finishedAt')"
                    [value]="s.finishedAt"
                    (changed)="save({ finishedAt: $event })"
                  />
                }
              </div>
            }

            @if (s.inWishlist) {
              <div class="row">
                <mat-form-field subscriptSizing="dynamic" class="small">
                  <mat-label>{{ t('itemActions.priority') }}</mat-label>
                  <mat-select
                    [value]="s.wishlistPriority ?? null"
                    (selectionChange)="save({ wishlistPriority: $event.value })"
                  >
                    <mat-option [value]="null">—</mat-option>
                    @for (p of [5, 4, 3, 2, 1]; track p) {
                      <mat-option [value]="p">{{ t('itemActions.priorities.' + p) }}</mat-option>
                    }
                  </mat-select>
                </mat-form-field>
              </div>
              <hc-wishlist-alert [itemId]="itemId()" />
            }
          </div>

          @if (s.inCollection) {
            @if (myItems.toReview().has(itemId())) {
              <p class="scanned">
                <mat-icon>document_scanner</mat-icon>
                <span>{{ t('scan.markLong') }}</span>
                <button mat-stroked-button (click)="reviewed()">
                  <mat-icon>check</mat-icon>{{ t('scan.review.ok') }}
                </button>
              </p>
            }
            <!-- Cuántas copias y vender, sin abrir los detalles (ADR-296) -->
            <div class="mine">
              <div class="copies" role="group" [attr.aria-label]="t('itemActions.quantity')">
                <button
                  mat-icon-button
                  [disabled]="s.quantity <= 1"
                  (click)="save({ quantity: s.quantity - 1 })"
                  [attr.aria-label]="t('quickAdd.lessShort')"
                >
                  <mat-icon>remove</mat-icon>
                </button>
                <span>{{ t('itemActions.copiesCount', { count: s.quantity }) }}</span>
                <button
                  mat-icon-button
                  (click)="save({ quantity: s.quantity + 1 })"
                  [attr.aria-label]="t('quickAdd.moreShort')"
                >
                  <mat-icon>add</mat-icon>
                </button>
              </div>
              <button mat-stroked-button class="hc-labelled" (click)="sell()">
                <mat-icon>payments</mat-icon>{{ t('ledger.sell') }}
              </button>
            </div>
            @if (s.languageOptions.length) {
              <hc-card-languages
                [quantity]="s.quantity"
                [value]="s.languages"
                [options]="s.languageOptions"
                (changed)="save({ languages: $event })"
              />
            }
            <hc-item-copies
              [itemId]="itemId()"
              [title]="s.item?.title ?? ''"
              [quantity]="s.quantity"
              [currency]="s.currency ?? preferences.value().currency"
            />
            <button mat-button class="toggle" (click)="toggleDetails()">
              <mat-icon>{{ details() ? 'expand_less' : 'expand_more' }}</mat-icon>{{
                t('itemActions.details')
              }}
            </button>
            @if (details()) {
              <hc-edition-select
                [quiet]="!!s.languageOptions.length"
                [itemId]="itemId()"
                [value]="s.editionId"
                (changed)="$event ? save({ editionId: $event }) : save({ clearEdition: true })"
              />
              <mat-checkbox
                class="trade"
                [checked]="s.forTrade"
                (change)="save({ forTrade: $event.checked })"
                >{{ t('itemActions.forTrade') }}</mat-checkbox
              >
              <div class="details">
                <mat-form-field>
                  <mat-label>{{ t('itemActions.condition') }}</mat-label>
                  <mat-select [value]="s.condition ?? null" #cond>
                    <mat-option [value]="null">—</mat-option>
                    @for (c of conditions; track c) {
                      <mat-option [value]="c">{{ t('itemActions.conditions.' + c) }}</mat-option>
                    }
                  </mat-select>
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('itemActions.price') }}</mat-label>
                  <input
                    matInput
                    type="number"
                    min="0"
                    step="0.01"
                    [value]="s.purchasePriceCents != null ? s.purchasePriceCents / 100 : ''"
                    #price
                  />
                </mat-form-field>
                <mat-form-field class="currency">
                  <mat-label>{{ t('attributeForm.currency') }}</mat-label>
                  <input
                    matInput
                    maxlength="3"
                    [value]="s.currency ?? preferences.value().currency"
                    #currency
                  />
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('itemActions.acquiredAt') }}</mat-label>
                  <input matInput type="date" [value]="s.acquiredAt ?? ''" #acquired />
                </mat-form-field>
                <div class="my-rating">
                  <span aria-hidden="true">{{ t('itemActions.rating') }}</span>
                  <hc-rating
                    #rating
                    class="medium"
                    [pickable]="true"
                    [label]="t('itemActions.rating')"
                    [value]="s.personalRating"
                  />
                  @if (rating.value()) {
                    <button
                      mat-icon-button
                      type="button"
                      (click)="rating.value.set(null)"
                      [attr.aria-label]="t('stars.clear')"
                    >
                      <mat-icon>close</mat-icon>
                    </button>
                  }
                </div>
                <mat-form-field>
                  <mat-label>{{ t('location.label') }}</mat-label>
                  <input
                    matInput
                    maxlength="60"
                    [value]="s.location ?? ''"
                    list="hc-places"
                    #place
                  />
                </mat-form-field>
                <datalist id="hc-places">
                  @for (l of locations.names(); track l) {
                    <option [value]="l"></option>
                  }
                </datalist>
                <mat-form-field class="wide">
                  <mat-label>{{ t('itemActions.notes') }}</mat-label>
                  <textarea matInput rows="2" maxlength="5000" #notes>{{ s.notes ?? '' }}</textarea>
                </mat-form-field>
                <div class="wide custom">
                  <span class="label">{{ t('itemActions.custom') }}</span>
                  @for (c of custom(); track $index; let i = $index) {
                    <div class="pair">
                      <mat-form-field subscriptSizing="dynamic">
                        <mat-label>{{ t('itemActions.customName') }}</mat-label>
                        <input
                          matInput
                          maxlength="50"
                          [value]="c.name"
                          (input)="setCustom(i, 'name', $any($event.target).value)"
                        />
                      </mat-form-field>
                      <mat-form-field subscriptSizing="dynamic">
                        <mat-label>{{ t('itemActions.customValue') }}</mat-label>
                        <input
                          matInput
                          maxlength="500"
                          [value]="c.value"
                          (input)="setCustom(i, 'value', $any($event.target).value)"
                        />
                      </mat-form-field>
                      <button
                        mat-icon-button
                        (click)="removeCustom(i)"
                        [attr.aria-label]="t('common.delete')"
                      >
                        <mat-icon>close</mat-icon>
                      </button>
                    </div>
                  }
                  @if (custom().length < 20) {
                    <button mat-button (click)="addCustom()">
                      <mat-icon>add</mat-icon>{{ t('itemActions.customAdd') }}
                    </button>
                  }
                </div>
                <mat-checkbox class="wide" [checked]="s.visibility === 'PRIVATE'" #priv>{{
                  t('itemActions.private')
                }}</mat-checkbox>
                <div class="wide">
                  <button
                    mat-flat-button
                    (click)="
                      save({
                        condition: cond.value,
                        purchasePriceCents: price.value === '' ? null : round(+price.value * 100),
                        currency: currency.value || null,
                        acquiredAt: acquired.value || null,
                        personalRating: rating.value() ?? null,
                        notes: notes.value,
                        location: place.value,
                        visibility: priv.checked ? 'PRIVATE' : null,
                        customAttributes: customMap(),
                      })
                    "
                  >
                    {{ t('common.save') }}
                  </button>
                </div>
              </div>
            }
          }
        }
      </div>
    </div>
  `,
  styles: `
    .scanned {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;
      margin: 8px 0;
      padding: 8px 12px;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
      span {
        flex: 1 1 180px;
      }
    }
    .actions {
      margin: 16px 0;
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: 12px 8px;
      align-items: center;
      margin-bottom: 8px;
    }
    /* Las acciones principales, a todo lo ancho de la ficha y grandes; con su texto aunque se
       hayan elegido botones de solo icono (hc-labelled, ADR-175) */
    .row.main {
      display: flex;
      flex-wrap: wrap;
      gap: 12px;
      > .mat-mdc-button-base {
        flex: 1 1 auto;
        height: 52px;
      }
    }
    /* El seguimiento, separado de los botones: la etiqueta del campo no se pega a ellos */
    .fields {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 12px 16px;
      margin-top: 20px;
      .row {
        flex: 0 1 auto;
        margin: 0;
      }
      hc-wishlist-alert {
        flex: 1 1 340px;
      }
    }
    .on {
      background: var(--mat-sys-tertiary);
      color: var(--mat-sys-on-tertiary);
    }
    .status {
      display: flex;
      flex: 1 1 100%;
      flex-wrap: wrap;
      gap: 8px;
    }
    .progress {
      flex: 1 1 100%;
      span {
        display: flex;
        align-items: center;
        gap: 6px;
        justify-content: space-between;
        color: var(--mat-sys-on-surface-variant);
        font: var(--mat-sys-label-large);
      }
      strong {
        color: var(--mat-sys-on-surface);
        font-variant-numeric: tabular-nums;
      }
      mat-icon {
        vertical-align: middle;
        color: var(--hc-star);
      }
      mat-progress-bar {
        margin-top: 8px;
      }
    }
    hc-date-pill {
      flex: 1 1 180px;
    }
    .my-rating {
      display: flex;
      grid-column: 1 / -1;
      flex: 1 1 100%;
      flex-wrap: wrap;
      align-items: center;
      gap: 4px 12px;
      min-height: 48px;
      margin-bottom: 8px;
    }
    .soon {
      flex: 1 1 220px;
      margin: 0;
      color: var(--mat-sys-on-surface-variant);
    }
    .reminding {
      background: var(--mat-sys-secondary-container);
      --mdc-outlined-button-label-text-color: var(--mat-sys-on-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
    .custom {
      display: flex;
      flex-direction: column;
      gap: 6px;
      .label {
        font: var(--mat-sys-label-large);
      }
      .pair {
        display: flex;
        gap: 8px;
        align-items: center;
        flex-wrap: wrap;
      }
    }
    .small {
      width: 140px;
    }
    .unit {
      display: flex;
      align-items: center;
      gap: 4px;
    }
    .count {
      width: 160px;
      [matTextSuffix] {
        white-space: nowrap;
      }
    }
    .mine {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin-top: 12px;
      > * {
        flex: 1 1 auto;
      }
    }
    .copies {
      display: flex;
      align-items: center;
      justify-content: space-between;
      border-radius: var(--hc-control-radius);
      background: var(--hc-piece);
      box-shadow: var(--hc-piece-edge);
      font: var(--mat-sys-label-large);
    }
    .toggle {
      margin-left: -12px;
    }
    /* Detalles de mi ejemplar: cada parte en su línea, con aire */
    hc-edition-select {
      display: block;
      margin: 12px 0 4px;
    }
    .trade {
      display: block;
      margin: 0 0 16px -8px;
    }
    .details {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(160px, 1fr));
      gap: 0 12px;
    }
    .wide {
      grid-column: 1 / -1;
    }
    .login {
      margin: 0;
    }
    /* Móvil (ADR-170): «Añadir a la colección» a lo ancho y los demás repartidos debajo */
    @media (max-width: 599.98px) {
      .row.main {
        gap: 8px;
        > .mat-mdc-button-base {
          flex-basis: 120px;
          height: 48px;
        }
        > .mat-mdc-unelevated-button,
        > .remind {
          flex-basis: 100%;
        }
      }
      /* El estado a lo ancho y lo demás de dos en dos, sin huecos (ADR-291) */
      .fields > .row {
        display: grid;
        grid-template-columns: repeat(2, minmax(0, 1fr));
        flex: 1 1 100%;
        gap: 10px;
        > * {
          width: auto;
          min-width: 0;
        }
        > :is(.status, .unit, .soon, .small, .progress) {
          grid-column: 1 / -1;
        }
        .count {
          flex: 1;
        }
      }
      .details {
        grid-template-columns: repeat(2, minmax(0, 1fr));
      }
    }
  `,
})
export class ItemActions {
  protected readonly myItems = inject(MyItems);
  protected readonly preferences = inject(RecordPreferences);
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  private readonly language = inject(LanguageService);
  private readonly dialogs = inject(Dialogs);
  private readonly saved = inject(SavedCopies);
  protected readonly auth = inject(AuthService);

  readonly itemId = input.required<string>();
  readonly hobby = input.required<string>();
  /** Módulos habilitados en el hobby. */
  readonly modules = input<string[]>([]);
  readonly collectible = input(true);
  readonly trackable = input(false);
  /** Código de su tipo: solo sus estados, con sus nombres («Viendo» en un anime, ADR-163). */
  readonly contentType = input<string | null>(null);
  readonly releaseDate = input<string | null | undefined>(null);
  protected readonly reminders = inject(ReleaseReminders);
  /** Aún no ha salido: se puede dejar pendiente o pedir que avise, no empezarlo ni terminarlo (ADR-178). */
  protected readonly upcoming = computed(() => isUpcoming(this.releaseDate()));
  protected readonly choices = computed(() => {
    const now = this.state()?.trackingStatus;
    return this.upcoming()
      ? this.states().filter((s) => isPlanned(s.code) || s.code === now)
      : this.states();
  });
  protected readonly releaseDay = computed(() =>
    new Date(`${this.releaseDate()}T00:00:00`).toLocaleDateString(this.language.current(), {
      day: 'numeric',
      month: 'long',
      year: 'numeric',
    }),
  );
  /** Por qué episodio o capítulo va; null si este item no se sigue así (ADR-121). */
  readonly progressed = output<number | null>();

  protected readonly conditions = CONDITIONS;
  protected readonly state = signal<UserItemView | null>(null);
  protected readonly states = signal<TrackingStateView[]>([]);
  protected readonly lists = signal<ListSummaryView[]>([]);
  protected readonly achievements = achievementsOf;
  protected readonly percent = percentOf;
  protected readonly details = signal(false);
  protected readonly locations = inject(MyLocations);
  /** Lo último que ha confirmado el servidor: a lo que se vuelve si algo falla. */
  private confirmed: UserItemView | null = null;
  private readonly waiting: Change[] = [];
  private sending = false;
  private readonly unsent = new Map<string, { changes?: Changes; forget: () => void }>();
  private readonly outbox = inject(OutboxStatus);

  protected readonly collectionEnabled = computed(
    () => this.modules().includes('COLLECTION') && this.collectible(),
  );
  protected readonly wishlistEnabled = computed(() => this.modules().includes('WISHLIST'));
  protected readonly trackingEnabled = computed(
    () => this.modules().includes('TRACKING') && this.trackable(),
  );
  protected readonly listsEnabled = computed(() => this.modules().includes('LISTS'));
  protected readonly returnUrl = computed(() => `/h/${this.hobby()}/items/${this.itemId()}`);

  constructor() {
    void this.preferences.load();
    effect(() => {
      const itemId = this.itemId();
      const hobby = this.hobby();
      const type = this.contentType() ?? undefined;
      const logged = this.auth.isAuthenticated();
      this.language.current();
      this.outbox.sent();
      untracked(() => {
        if (!logged) return;
        const mine = () => this.itemId() === itemId;
        this.saved
          .load(getMyItem, { itemId }, (s) => {
            // Lo que se acaba de cambiar aquí manda sobre una respuesta de antes
            const newer = this.confirmed?.itemId === itemId && this.confirmed.version > s.version;
            if (!mine() || this.sending || newer) return;
            this.confirmed = s;
            this.show(s);
          })
          .catch(() => undefined);
        this.api
          .invoke(listTrackingStates, { slug: hobby, type })
          .then((s) => this.states.set(s))
          .catch(() => this.states.set([]));
      });
    });
  }

  /** Vender sin salir de la ficha (ADR-295). */
  protected async sell(): Promise<void> {
    const itemId = this.itemId();
    const { openSellDialog } = await import('../ledger/sell-dialog');
    const sold = await openSellDialog(this.dialog, [itemId]);
    if (!sold) return;
    this.snack.open(this.transloco.translate(soldKey(sold), soldParams(sold)), undefined, {
      duration: 5000,
    });
    const now = await this.api.invoke(getMyItem, { itemId });
    if (this.itemId() !== itemId) return;
    this.confirmed = now;
    this.show(now);
  }

  private show(s: UserItemView): void {
    const before = this.state()?.customAttributes;
    this.state.set(s);
    // Sin tocar lo que se esté escribiendo si no ha cambiado
    if (JSON.stringify(before) !== JSON.stringify(s.customAttributes)) {
      this.syncCustom(s.customAttributes);
    }
    this.progressed.emit(
      this.trackingEnabled() && s.units.length ? this.reached(s, s.units[0].key) : null,
    );
  }

  protected reached(s: UserItemView, unit: string): number {
    return Number(s.progress[unit] ?? 0);
  }

  /** Voy por este episodio o capítulo (el principal del item). */
  reach(value: number): void {
    const unit = this.state()?.units[0];
    if (unit) this.setProgress(unit.key, value);
  }

  protected setProgress(unit: string, value: number): void {
    const s = this.state();
    if (!s) return;
    const reached = Math.max(0, Math.min(20000, Math.round(value)));
    this.preview({ ...s, progress: { ...s.progress, [unit]: reached } });
    this.enqueue({
      itemId: s.itemId,
      key: 'progress ' + unit,
      unsent: {
        method: 'PUT',
        url: `/api/v1/me/items/${s.itemId}/progress`,
        body: { unit, value: reached },
      },
      send: (itemId) =>
        this.api.invoke(saveMyItemProgress, { itemId, body: { unit, value: reached } }),
      done: (next, before) => {
        if (next.trackingStatus === 'COMPLETED' && before?.trackingStatus !== 'COMPLETED') {
          this.say('itemActions.finished', 4000);
        }
      },
    });
  }

  protected round(value: number): number {
    return Math.round(value);
  }

  /** Añadida con el escáner y ya comprobada (ADR-214). */
  protected async reviewed(): Promise<void> {
    const itemId = this.itemId();
    try {
      await this.api.invoke(reviewCardScans, { body: { itemId } });
      this.myItems.setToReview(itemId, false);
    } catch (e) {
      this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 });
    }
  }

  protected toggleDetails(): void {
    this.details.set(!this.details());
    if (this.details()) void this.locations.load();
  }

  protected toggleCollection(): void {
    this.save({ inCollection: !this.state()?.inCollection });
  }

  protected toggleWishlist(): void {
    this.save({ inWishlist: !this.state()?.inWishlist });
  }

  /** Datos propios (pares nombre-valor) que se editan en «Detalles de mi ejemplar». */
  protected readonly custom = signal<{ name: string; value: string }[]>([]);

  protected addCustom(): void {
    this.custom.update((list) => [...list, { name: '', value: '' }]);
  }

  protected removeCustom(index: number): void {
    this.custom.update((list) => list.filter((_, i) => i !== index));
  }

  protected setCustom(index: number, field: 'name' | 'value', value: string): void {
    this.custom.update((list) => list.map((c, i) => (i === index ? { ...c, [field]: value } : c)));
  }

  protected customMap(): Record<string, string> {
    const map: Record<string, string> = {};
    for (const c of this.custom()) {
      if (c.name.trim()) map[c.name.trim()] = c.value;
    }
    return map;
  }

  /** PUT con el estado actual más los cambios (los null borran el campo). */
  protected save(changes: Changes, base: UserItemView | null = this.state()): void {
    const s = this.state();
    if (!s || !base) return;
    // Quitar de colección o wishlist borra estado, notas y nota: se ofrece deshacer
    const removed =
      (changes.inCollection === false && s.inCollection) ||
      (changes.inWishlist === false && s.inWishlist);
    // Al entrar en la colección sale sola de la lista de deseos (ADR-155)
    const granted = !!changes.inCollection && !s.inCollection && s.inWishlist;
    const { clearEdition, ...rest } = changes;
    this.preview({
      ...base,
      ...(rest as Partial<UserItemView>),
      ...(clearEdition ? { editionId: undefined } : {}),
      quantity: Math.max(
        1,
        changes.quantity ?? base.quantity,
        // Más idiomas que copias: hay más copias
        Object.values(changes.languages ?? {}).reduce((n, x) => n + x, 0),
      ),
      ...(granted ? { inWishlist: false } : {}),
    });
    this.enqueue({
      itemId: s.itemId,
      key: 'item',
      // Deshacer lo deja todo como estaba, no solo lo cambiado
      changes: base === s ? changes : { ...toRequest(base), ...changes },
      send: (itemId, all) => {
        const now = this.confirmed?.itemId === itemId ? this.confirmed : base;
        return this.api.invoke(saveMyItem, { itemId, body: withChanges(toRequest(now), all) });
      },
      done: () => {
        if (!removed) this.say(granted ? 'itemActions.wishGranted' : 'common.saved', 2000);
      },
    });
    if (removed) {
      this.snack
        .open(
          this.transloco.translate(
            changes.inCollection === false
              ? 'itemActions.removedFromCollection'
              : 'itemActions.removedFromWishlist',
          ),
          this.transloco.translate('common.undo'),
          { duration: 8000 },
        )
        .onAction()
        .subscribe(() => this.save({ location: s.location ?? null }, s));
    }
  }

  /** Se ve ya como quedará, aquí y en las tarjetas; se guarda por detrás (ADR-281). */
  private preview(next: UserItemView): void {
    this.show({ ...next, exists: true });
    this.myItems.apply(next);
  }

  /** De uno en uno y en orden; varios cambios seguidos de lo mismo se envían juntos. */
  private enqueue(change: Change): void {
    const i = this.waiting.findIndex((w) => w.key === change.key && w.itemId === change.itemId);
    if (i >= 0) {
      const [old] = this.waiting.splice(i, 1);
      change.changes = merge(old.changes, change.changes);
    }
    this.waiting.push(change);
    this.remember(change);
    void this.flush();
  }

  /** Un solo apunte por cosa cambiada, con todo lo que aún no ha confirmado el servidor. */
  private remember({ itemId, key, unsent, changes }: Change): void {
    const id = itemId + ' ' + key;
    const all = merge(this.unsent.get(id)?.changes, changes);
    this.unsent.get(id)?.forget();
    const s = this.state();
    if (!unsent && !s) return;
    this.unsent.set(id, {
      changes: all,
      forget: keepUnsent(
        unsent ?? {
          method: 'PUT',
          url: `/api/v1/me/items/${itemId}`,
          body: withChanges(toRequest(s!), all),
        },
      ),
    });
  }

  private forget({ itemId, key }: Change): void {
    if (this.waiting.some((w) => w.itemId === itemId && w.key === key)) return;
    this.unsent.get(itemId + ' ' + key)?.forget();
    this.unsent.delete(itemId + ' ' + key);
  }

  private async flush(): Promise<void> {
    if (this.sending) return;
    this.sending = true;
    try {
      for (let change = this.waiting.shift(); change; change = this.waiting.shift()) {
        const itemId = change.itemId;
        // Al cambiar de ficha se acaba de enviar, pero ya no se pinta aquí
        const here = () => this.itemId() === itemId;
        const before = this.confirmed?.itemId === itemId ? this.confirmed : null;
        try {
          const next = await change.send(itemId, change.changes);
          if (here()) this.confirmed = next;
          if (this.waiting.length) continue;
          if (here()) this.show(next);
          this.myItems.apply(next);
          change.done(next, before);
        } catch (e) {
          // Guardado en el dispositivo (ADR-251): se queda como se ve
          if (isSavedForLater(e)) {
            if (here()) this.confirmed = this.state();
          } else if (!this.waiting.length && before) {
            if (here()) this.show(before);
            this.myItems.apply(before);
          }
          this.say(problemKey(e), 5000);
        } finally {
          this.forget(change);
        }
      }
    } finally {
      this.sending = false;
    }
  }

  private say(key: string, duration: number): void {
    this.snack.open(this.transloco.translate(key), undefined, { duration });
  }

  private syncCustom(attrs: { [key: string]: unknown } | undefined): void {
    this.custom.set(
      Object.entries(attrs ?? {}).map(([name, value]) => ({
        name,
        value: value == null ? '' : String(value),
      })),
    );
  }

  protected loadLists(): void {
    const itemId = this.itemId();
    // Las mías y las que otros comparten conmigo para editar (ADR-141)
    void Promise.all([
      this.api.invoke(listMyLists, { itemId }),
      this.api.invoke(listSharedLists, { itemId }).catch(() => []),
    ]).then(([mine, shared]) => this.lists.set([...mine, ...shared.filter((l) => l.canEdit)]));
  }

  protected toggleList(list: ListSummaryView): void {
    const request = list.containsItem
      ? this.api.invoke(removeListItem, { id: list.id, itemId: this.itemId() })
      : this.api.invoke(addListItem, { id: list.id, itemId: this.itemId() });
    request
      .then(() => this.loadLists())
      .catch((e) =>
        this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 }),
      );
  }

  protected async newList(): Promise<void> {
    const name = await this.dialogs.prompt({
      label: this.transloco.translate('itemActions.newListName'),
      maxLength: 100,
      confirmKey: 'common.create',
    });
    if (!name) return;
    this.api
      .invoke(createList, { body: { name, ranked: false } })
      .then((l) => this.api.invoke(addListItem, { id: l.id, itemId: this.itemId() }))
      .then(() => {
        this.loadLists();
        this.snack.open(this.transloco.translate('itemActions.addedToList', { name }), undefined, {
          duration: 3000,
        });
      })
      .catch((e) =>
        this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 }),
      );
  }
}

/** Lo último manda, y elegir edición anula haberla quitado antes. */
function merge(old?: Changes, next?: Changes): Changes {
  const all = { ...old, ...next };
  if (next?.editionId) delete all.clearEdition;
  return all;
}

/** Los null borran el campo. */
function withChanges(base: UserItemRequest, changes?: Changes): UserItemRequest {
  const body = { ...base } as Record<string, unknown>;
  for (const [key, value] of Object.entries(changes ?? {})) {
    body[key] = value === null ? undefined : value;
  }
  return body as UserItemRequest;
}

/** Todo lo apuntado: el PUT lo reemplaza entero, y lo que falte se perdería. */
function toRequest(s: UserItemView): UserItemRequest {
  return {
    inCollection: s.inCollection,
    inWishlist: s.inWishlist,
    wishlistPriority: s.wishlistPriority ?? undefined,
    trackingStatus: s.trackingStatus ?? undefined,
    progress: s.progress,
    quantity: s.quantity,
    condition: (s.condition ?? undefined) as UserItemRequest['condition'],
    acquiredAt: s.acquiredAt ?? undefined,
    purchasePriceCents: s.purchasePriceCents ?? undefined,
    currency: s.currency ?? undefined,
    personalRating: s.personalRating ?? undefined,
    notes: s.notes ?? undefined,
    visibility: (s.visibility ?? undefined) as UserItemRequest['visibility'],
    startedAt: s.startedAt ?? undefined,
    finishedAt: s.finishedAt ?? undefined,
    customAttributes: s.customAttributes,
    editionId: s.editionId ?? undefined,
    forTrade: s.forTrade,
  };
}
