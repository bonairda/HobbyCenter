import { itemPatch, keepUnsent } from '../core/network/unsent';
import { inOrder } from '../core/collection/in-order';
import {
  booleanAttribute,
  Component,
  computed,
  inject,
  input,
  OnDestroy,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../api/api';
import { getMyItem } from '../api/fn/collection-controller/get-my-item';
import { patchMyItem } from '../api/fn/collection-controller/patch-my-item';
import { UserItemRequest } from '../api/models/user-item-request';
import { UserItemView } from '../api/models/user-item-view';
import { AuthService } from '../core/auth/auth.service';
import { MyItems } from '../core/collection/my-items.service';
import { isPlanned, QuickTracking } from '../core/collection/quick-tracking.service';
import { problemKey } from '../core/errors/problem';
import { isSavedForLater } from '../core/network/outbox';
import { isUpcoming } from './release';
import { soldKey, soldParams } from './sold';

/** Espera tras la última pulsación de + o − antes de guardar cuántas copias hay. */
const SETTLE_MS = 500;

/**
 * Añadir a la colección, sumar o quitar copias, desear y elegir cualquier estado desde la propia
 * tarjeta (ADR-198). Se ve al momento y se guarda detrás; si falla, vuelve a como estaba.
 */
@Component({
  selector: 'hc-quick-add',
  imports: [
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    MatTooltipModule,
    RouterLink,
    TranslocoDirective,
  ],
  template: `
    @if (offer(); as o) {
      <div
        class="quick"
        [class.bare]="menuOnly()"
        role="group"
        *transloco="let t"
        [attr.aria-label]="t('quickAdd.group')"
      >
        @if (o.collect && !menuOnly()) {
          @if (copies(); as n) {
            <button
              mat-icon-button
              type="button"
              [attr.aria-label]="t(n > 1 ? 'quickAdd.less' : 'quickAdd.remove', { title: title() })"
              [matTooltip]="t(n > 1 ? 'quickAdd.lessShort' : 'quickAdd.removeShort')"
              (click)="add(-1)"
            >
              <mat-icon>{{ n > 1 ? 'remove' : 'delete' }}</mat-icon>
            </button>
            <span class="n" [attr.aria-label]="t('quickAdd.copies', { count: n })">{{ n }}</span>
          }
          @if (copies() || !upcoming()) {
            <button
              mat-icon-button
              type="button"
              [class.main]="!copies()"
              [attr.aria-label]="
                t(copies() ? 'quickAdd.more' : 'quickAdd.collect', { title: title() })
              "
              [matTooltip]="t(copies() ? 'quickAdd.moreShort' : 'quickAdd.collectShort')"
              (click)="add(1)"
            >
              <mat-icon>add</mat-icon>
            </button>
          }
        }
        @if (o.wish && !menuOnly() && (!copies() || wished())) {
          <button
            mat-icon-button
            type="button"
            [class.on]="wished()"
            [attr.aria-pressed]="wished()"
            [attr.aria-label]="t('quickAdd.wish', { title: title() })"
            [matTooltip]="t(wished() ? 'quickAdd.unwishShort' : 'quickAdd.wishShort')"
            (click)="wish(!wished())"
          >
            <mat-icon>favorite</mat-icon>
          </button>
        }
        <button
          mat-icon-button
          type="button"
          [matMenuTriggerFor]="menu"
          [attr.aria-label]="t('quickAdd.moreOf', { title: title() })"
        >
          <mat-icon>more_vert</mat-icon>
        </button>
        <mat-menu #menu="matMenu">
          <ng-template matMenuContent>
            @for (s of states(); track s.code) {
              <button
                mat-menu-item
                role="menuitemradio"
                [attr.aria-checked]="status() === s.code"
                (click)="track(s.code)"
              >
                <mat-icon>{{
                  status() === s.code ? 'radio_button_checked' : 'radio_button_unchecked'
                }}</mat-icon>
                {{ s.label }}
              </button>
            }
            @if (status()) {
              <button mat-menu-item (click)="track(null)">
                <mat-icon>close</mat-icon>{{ t('quickAdd.noStatus') }}
              </button>
            }
            @if (menuOnly() && o.collect && !copies() && !upcoming()) {
              <button mat-menu-item (click)="add(1)">
                <mat-icon>add</mat-icon>{{ t('quickAdd.collectShort') }}
              </button>
            }
            @if (menuOnly() && o.wish && wished()) {
              <button mat-menu-item (click)="wish(false)">
                <mat-icon>heart_minus</mat-icon>{{ t('quickAdd.unwishShort') }}
              </button>
            }
            @if (menuOnly() && o.wish && !copies() && !wished()) {
              <button mat-menu-item (click)="wish(true)">
                <mat-icon>favorite</mat-icon>{{ t('quickAdd.wishShort') }}
              </button>
            }
            @if (o.wish && copies() && !wished()) {
              <button mat-menu-item (click)="wish(true)">
                <mat-icon>favorite</mat-icon>{{ t('quickAdd.wishAnother') }}
              </button>
            }
            @if (copies()) {
              <button mat-menu-item (click)="sell()">
                <mat-icon>sell</mat-icon>{{ t('quickAdd.sold') }}
              </button>
              <a mat-menu-item routerLink="/ledger/trades" [queryParams]="{ give: itemId() }">
                <mat-icon>swap_horiz</mat-icon>{{ t('quickAdd.traded') }}
              </a>
            }
            <a mat-menu-item [routerLink]="['/h', hobby(), 'items', itemId()]">
              <mat-icon>open_in_full</mat-icon>{{ t('quickAdd.open') }}
            </a>
          </ng-template>
        </mat-menu>
      </div>
    }
  `,
  styles: `
    .quick {
      display: flex;
      align-items: center;
      padding: 2px;
      border-radius: var(--hc-control-radius);
      background: color-mix(in srgb, var(--mat-sys-surface) 92%, transparent);
      box-shadow: var(--mat-sys-level1);
    }
    .bare {
      padding: 0;
      background: none;
      box-shadow: none;
    }
    button.mat-mdc-icon-button {
      --mat-icon-button-state-layer-size: 32px;
      width: 32px;
      height: 32px;
      padding: 4px;
      color: var(--mat-sys-on-surface-variant);
      mat-icon {
        font-size: 20px;
        width: 20px;
        height: 20px;
      }
      &.main {
        background: var(--mat-sys-primary);
        color: var(--mat-sys-on-primary);
      }
      &.on {
        color: var(--mat-sys-tertiary);
        mat-icon {
          font-variation-settings: 'FILL' 1;
        }
      }
    }
    .n {
      min-width: 20px;
      text-align: center;
      font: var(--mat-sys-label-large);
      font-variant-numeric: tabular-nums;
    }
  `,
})
export class QuickAdd implements OnDestroy {
  readonly itemId = input.required<string>();
  readonly hobby = input.required<string>();
  readonly contentType = input<string | null | undefined>(null);
  readonly title = input('');
  readonly releaseDate = input<string | null | undefined>(null);
  /** Solo «⋮», con todo dentro: para filas estrechas. */
  readonly menuOnly = input(false, { transform: booleanAttribute });
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly dialog = inject(MatDialog);
  private readonly mine = inject(MyItems);
  private readonly tracking = inject(QuickTracking);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private timer: ReturnType<typeof setTimeout> | null = null;
  private settled: () => void = () => undefined;
  /** Copias guardadas en el servidor: a las que se vuelve si algo falla. */
  private readonly saved = signal<number | null>(null);

  protected readonly offer = computed(() => {
    const type = this.contentType();
    if (!this.auth.isAuthenticated() || !type) return null;
    const o = this.tracking.offer(this.hobby(), type)();
    return o && (o.collect || o.wish || o.states.length) ? o : null;
  });
  protected readonly upcoming = computed(() => isUpcoming(this.releaseDate()));
  protected readonly copies = computed(() => this.mine.quantity(this.itemId()));
  protected readonly wished = computed(() => this.mine.wishlist().has(this.itemId()));
  protected readonly status = computed(() => this.mine.tracking()[this.itemId()] ?? null);
  protected readonly states = computed(() => {
    const all = this.offer()?.states ?? [];
    return this.upcoming() ? all.filter((s) => isPlanned(s.code)) : all;
  });

  ngOnDestroy(): void {
    // Lo último pulsado se guarda aunque la tarjeta desaparezca
    if (this.timer) void this.flush();
  }

  /** Varias pulsaciones seguidas se guardan juntas. */
  protected add(step: 1 | -1): void {
    const now = this.copies();
    const next = Math.min(99_999, now + step);
    if (this.saved() === null) this.saved.set(now);
    if (next === 0) {
      void this.remove();
      return;
    }
    this.mine.setQuantity(this.itemId(), next);
    if (this.timer) clearTimeout(this.timer);
    if (now === 0) {
      void this.flush();
    } else {
      // Por si se cierra antes de enviarlo
      this.settled();
      this.settled = keepUnsent(itemPatch(this.itemId(), { quantity: next }));
      this.timer = setTimeout(() => void this.flush(), SETTLE_MS);
    }
  }

  private async flush(): Promise<void> {
    if (this.timer) clearTimeout(this.timer);
    this.timer = null;
    const itemId = this.itemId();
    const before = this.saved() ?? 0;
    const copies = this.copies();
    this.saved.set(null);
    if (copies === before) {
      this.settled();
      return;
    }
    const wasWished = this.wished();
    if (!before) this.mine.setWished(itemId, false);
    try {
      const body: UserItemRequest = before ? { quantity: copies } : { inCollection: true };
      const sent = this.send(itemId, body);
      this.settled();
      const saved = await sent;
      // Si ya la tenía sin saberlo la tarjeta, las copias de verdad son las del servidor
      if (!before && !this.timer) this.mine.setQuantity(itemId, saved.quantity);
      if (!before) {
        this.say('quickAdd.added', () => this.undo(itemId, { inCollection: false }, 0, wasWished));
      }
    } catch (e) {
      if (!isSavedForLater(e)) {
        this.mine.setQuantity(itemId, before);
        this.mine.setWished(itemId, wasWished);
      }
      this.fail(e);
    }
  }

  /** Quitar la última guarda antes cómo estaba apuntada: así «Deshacer» devuelve precio, notas… */
  private async remove(): Promise<void> {
    if (this.timer) clearTimeout(this.timer);
    this.timer = null;
    const itemId = this.itemId();
    const before = this.saved() ?? 1;
    this.saved.set(null);
    this.settled();
    this.mine.setQuantity(itemId, 0);
    try {
      // Sin conexión no se sabe cómo estaba: se quita igual, sin «Deshacer»
      const was = await this.api.invoke(getMyItem, { itemId }).catch(() => null);
      await this.send(itemId, { inCollection: false });
      this.say(
        'quickAdd.removed',
        was ? () => this.undo(itemId, owned(was), was.quantity, null) : undefined,
      );
    } catch (e) {
      if (!isSavedForLater(e)) this.mine.setQuantity(itemId, before);
      this.fail(e);
    }
  }

  private async undo(
    itemId: string,
    body: UserItemRequest,
    copies: number,
    wished: boolean | null,
  ): Promise<void> {
    try {
      await this.send(itemId, wished ? { ...body, inWishlist: true } : body);
      this.mine.setQuantity(itemId, copies);
      if (wished) this.mine.setWished(itemId, true);
    } catch (e) {
      this.fail(e);
    }
  }

  /** Sin irse de aquí; la ventana se descarga al usarla. */
  protected async sell(): Promise<void> {
    const { openSellDialog } = await import('../pages/ledger/sell-dialog');
    const sold = await openSellDialog(this.dialog, [this.itemId()]);
    if (sold) this.say(soldKey(sold), undefined, soldParams(sold));
  }

  protected async wish(on: boolean): Promise<void> {
    const itemId = this.itemId();
    this.mine.setWished(itemId, on);
    try {
      await this.send(itemId, { inWishlist: on });
      this.say(on ? 'quickAdd.wished' : 'quickAdd.unwished');
    } catch (e) {
      if (!isSavedForLater(e)) this.mine.setWished(itemId, !on);
      this.fail(e);
    }
  }

  protected async track(code: string | null): Promise<void> {
    const itemId = this.itemId();
    const before = this.status();
    if (before === code) return;
    this.mine.setTracking(itemId, code);
    try {
      await this.send(itemId, { trackingStatus: code ?? '' });
      const label = this.states().find((s) => s.code === (code ?? before))?.label ?? '';
      this.say(code ? 'quickTrack.done' : 'quickTrack.cleared', undefined, { state: label });
    } catch (e) {
      if (!isSavedForLater(e)) this.mine.setTracking(itemId, before);
      this.fail(e);
    }
  }

  private send(itemId: string, body: UserItemRequest): Promise<UserItemView> {
    return inOrder(
      itemId,
      () => this.api.invoke(patchMyItem, { itemId, body }),
      itemPatch(itemId, body),
    );
  }

  private say(key: string, undo?: () => void, params?: Record<string, string>): void {
    const ref = this.snack.open(
      this.i18n.translate(key, params),
      undo ? this.i18n.translate('common.undo') : undefined,
      { duration: undo ? 5000 : 2500 },
    );
    if (undo) ref.onAction().subscribe(undo);
  }

  private fail(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
  }
}

/** Lo apuntado de algo que se tiene, para volver a dejarlo igual. */
function owned(was: UserItemView): UserItemRequest {
  return {
    inCollection: true,
    quantity: was.quantity,
    condition: was.condition as UserItemRequest['condition'],
    acquiredAt: was.acquiredAt,
    purchasePriceCents: was.purchasePriceCents,
    currency: was.currency,
    personalRating: was.personalRating,
    notes: was.notes,
    customAttributes: was.customAttributes,
    visibility: was.visibility as UserItemRequest['visibility'],
    editionId: was.editionId,
    forTrade: was.forTrade,
    languages: was.languages,
    location: was.location,
  };
}
