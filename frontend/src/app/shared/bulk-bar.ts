import { Component, inject, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../api/api';
import { bulkEditMyItems } from '../api/fn/collection-controller/bulk-edit-my-items';
import { listSharedLists } from '../api/fn/lists-controller/list-shared-lists';
import { listMyLists } from '../api/fn/lists-controller/list-my-lists';
import { BulkEditRequest } from '../api/models/bulk-edit-request';
import { ListSummaryView } from '../api/models/list-summary-view';
import { TrackingStateView } from '../api/models/tracking-state-view';
import { problemKey } from '../core/errors/problem';
import { Dialogs } from './dialogs';

export type BulkChange = Omit<BulkEditRequest, 'itemIds'>;

/**
 * Barra de edición en bloque de la colección o la wishlist (ADR-105): la misma acción sobre los
 * items seleccionados. Al terminar emite {@code done} para recargar.
 */
@Component({
  selector: 'hc-bulk-bar',
  imports: [MatButtonModule, MatIconModule, MatMenuModule, TranslocoDirective],
  template: `
    <div class="bar" role="toolbar" [attr.aria-label]="t('bulk.toolbar')" *transloco="let t">
      <strong aria-live="polite">{{ t('bulk.selected', { count: selected().length }) }}</strong>
      <button mat-button type="button" (click)="all.emit()">{{ t('bulk.all') }}</button>
      <button mat-button type="button" (click)="clear.emit()">{{ t('bulk.none') }}</button>
      <span class="spacer"></span>
      <button
        mat-flat-button
        type="button"
        [matMenuTriggerFor]="actions"
        [disabled]="selected().length === 0 || busy()"
        (menuOpened)="loadLists()"
      >
        <mat-icon>edit_note</mat-icon>{{ t('bulk.actions') }}
      </button>
      <mat-menu #actions="matMenu">
        @if (states().length) {
          <button mat-menu-item [matMenuTriggerFor]="statusMenu">
            <mat-icon>flag</mat-icon>{{ t('bulk.status') }}
          </button>
        }
        <button mat-menu-item [matMenuTriggerFor]="listMenu">
          <mat-icon>playlist_add</mat-icon>{{ t('bulk.addToList') }}
        </button>
        <button mat-menu-item [matMenuTriggerFor]="visibilityMenu">
          <mat-icon>visibility</mat-icon>{{ t('bulk.visibility') }}
        </button>
        @if (shelf() === 'collection') {
          <button mat-menu-item (click)="sell.emit()">
            <mat-icon>payments</mat-icon>{{ t('bulk.sell') }}
          </button>
          @if (market()) {
            <button mat-menu-item (click)="advertise.emit()">
              <mat-icon>storefront</mat-icon>{{ t('bulk.advertise') }}
            </button>
          }
          <button mat-menu-item [matMenuTriggerFor]="tradeMenu">
            <mat-icon>swap_horiz</mat-icon>{{ t('bulk.trade') }}
          </button>
          @if (languages().length) {
            <button mat-menu-item [matMenuTriggerFor]="languageMenu">
              <mat-icon>translate</mat-icon>{{ t('cardLanguage.label') }}
            </button>
          }
          <button mat-menu-item [matMenuTriggerFor]="placeMenu">
            <mat-icon>place</mat-icon>{{ t('location.label') }}
          </button>
          <button mat-menu-item (click)="attribute()">
            <mat-icon>label</mat-icon>{{ t('bulk.attribute') }}
          </button>
          <button mat-menu-item (click)="run({ action: 'REMOVE_FROM_COLLECTION' }, true)">
            <mat-icon>remove_circle_outline</mat-icon>{{ t('bulk.removeCollection') }}
          </button>
        } @else {
          <button mat-menu-item (click)="run({ action: 'REMOVE_FROM_WISHLIST' }, true)">
            <mat-icon>heart_minus</mat-icon>{{ t('bulk.removeWishlist') }}
          </button>
        }
        <button mat-menu-item (click)="run({ action: 'REMOVE' }, true)">
          <mat-icon>delete</mat-icon>{{ t('bulk.remove') }}
        </button>
      </mat-menu>
      <mat-menu #statusMenu="matMenu">
        @for (s of states(); track s.code) {
          <button mat-menu-item (click)="run({ action: 'STATUS', trackingStatus: s.code })">
            {{ s.label }}
          </button>
        }
        <button mat-menu-item (click)="run({ action: 'STATUS', trackingStatus: '' })">
          {{ t('bulk.noStatus') }}
        </button>
      </mat-menu>
      <mat-menu #listMenu="matMenu">
        @for (l of lists(); track l.id) {
          <button mat-menu-item (click)="run({ action: 'ADD_TO_LIST', listId: l.id })">
            {{ l.name }}
          </button>
        } @empty {
          <span class="none" mat-menu-item disabled>{{ t('bulk.noLists') }}</span>
        }
      </mat-menu>
      <mat-menu #visibilityMenu="matMenu">
        <button mat-menu-item (click)="run({ action: 'VISIBILITY', visibility: 'PUBLIC' })">
          <mat-icon>public</mat-icon>{{ t('bulk.public') }}
        </button>
        <button mat-menu-item (click)="run({ action: 'VISIBILITY', visibility: 'PRIVATE' })">
          <mat-icon>lock</mat-icon>{{ t('bulk.private') }}
        </button>
      </mat-menu>
      <mat-menu #languageMenu="matMenu">
        @for (l of languages(); track l.code) {
          <button mat-menu-item (click)="run({ action: 'LANGUAGE', language: l.code })">
            {{ l.name }}
          </button>
        }
        <button mat-menu-item (click)="run({ action: 'LANGUAGE', language: '' })">
          {{ t('cardLanguage.none') }}
        </button>
      </mat-menu>
      <mat-menu #placeMenu="matMenu">
        @for (p of places(); track p) {
          <button mat-menu-item (click)="run({ action: 'LOCATION', location: p })">
            {{ p }}
          </button>
        }
        <button mat-menu-item (click)="newPlace()">
          <mat-icon>add</mat-icon>{{ t('location.new') }}
        </button>
        <button mat-menu-item (click)="run({ action: 'LOCATION', location: '' })">
          {{ t('location.none') }}
        </button>
      </mat-menu>
      <mat-menu #tradeMenu="matMenu">
        <button mat-menu-item (click)="run({ action: 'FOR_TRADE', forTrade: true })">
          {{ t('bulk.tradeOn') }}
        </button>
        <button mat-menu-item (click)="run({ action: 'FOR_TRADE', forTrade: false })">
          {{ t('bulk.tradeOff') }}
        </button>
        <button mat-menu-item (click)="run({ action: 'FOR_SALE', forSale: true })">
          {{ t('bulk.saleOn') }}
        </button>
        <button mat-menu-item (click)="run({ action: 'FOR_SALE', forSale: false })">
          {{ t('bulk.saleOff') }}
        </button>
      </mat-menu>
    </div>
  `,
  styles: `
    .bar {
      position: sticky;
      bottom: calc(var(--hc-bottom-dock, 0px) + 12px);
      z-index: 5;
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 4px 8px;
      padding: 8px 12px;
      margin: 16px 0;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-inverse-surface);
      color: var(--mat-sys-inverse-on-surface);
      box-shadow: var(--mat-sys-level3);
    }
    /* Botones de texto legibles sobre el fondo oscuro de la barra */
    .bar .mat-mdc-button {
      --mat-button-text-label-text-color: var(--mat-sys-inverse-on-surface);
      color: var(--mat-sys-inverse-on-surface);
    }
    /* Sin nada elegido, que se lea sobre el fondo oscuro */
    .bar .mat-mdc-unelevated-button[disabled] {
      background: color-mix(in srgb, var(--mat-sys-inverse-on-surface) 16%, transparent);
      color: color-mix(in srgb, var(--mat-sys-inverse-on-surface) 75%, transparent);
    }
    .spacer {
      flex: 1;
    }
  `,
})
export class BulkBar {
  private readonly api = inject(Api);
  private readonly dialogs = inject(Dialogs);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  readonly selected = input.required<string[]>();
  readonly shelf = input<'collection' | 'wishlist'>('collection');
  readonly states = input<TrackingStateView[]>([]);
  /** Idiomas que se pueden apuntar; vacío si no son cartas (ADR-189). */
  readonly languages = input<{ code: string; name: string }[]>([]);
  /** Sitios donde ya guarda algo (ADR-249). */
  readonly places = input<string[]>([]);
  readonly done = output<void>();
  readonly all = output<void>();
  /** Venderlas todas juntas (ADR-295). */
  readonly sell = output<void>();
  /** Si el hobby tiene mercado, anunciarlas todas (ADR-338). */
  readonly market = input(false);
  readonly advertise = output<void>();
  readonly clear = output<void>();
  protected readonly lists = signal<ListSummaryView[]>([]);
  protected readonly busy = signal(false);
  private listsLoaded = false;

  protected loadLists(): void {
    if (this.listsLoaded) return;
    this.listsLoaded = true;
    Promise.all([
      this.api.invoke(listMyLists, {}),
      this.api.invoke(listSharedLists, {}).catch(() => []),
    ])
      .then(([mine, shared]) => this.lists.set([...mine, ...shared.filter((l) => l.canEdit)]))
      .catch(() => (this.listsLoaded = false));
  }

  protected async newPlace(): Promise<void> {
    const location = await this.dialogs.prompt({
      title: this.i18n.translate('location.new'),
      label: this.i18n.translate('location.label'),
      maxLength: 60,
    });
    if (location) await this.run({ action: 'LOCATION', location });
  }

  protected async attribute(): Promise<void> {
    const name = await this.dialogs.prompt({
      title: this.i18n.translate('bulk.attribute'),
      label: this.i18n.translate('bulk.attributeName'),
      maxLength: 60,
    });
    if (!name) return;
    const value = await this.dialogs.prompt({
      title: this.i18n.translate('bulk.attribute'),
      label: this.i18n.translate('bulk.attributeValue', { name }),
      maxLength: 500,
    });
    if (value === null) return;
    await this.run({ action: 'ATTRIBUTE', attributeName: name, attributeValue: value });
  }

  protected async run(change: BulkChange, confirm = false): Promise<void> {
    const count = this.selected().length;
    if (
      confirm &&
      !(await this.dialogs.confirm(
        this.i18n.translate('bulk.confirm.' + change.action, { count }),
        { danger: true, confirmKey: 'common.confirm' },
      ))
    ) {
      return;
    }
    this.busy.set(true);
    try {
      const r = await this.api.invoke(bulkEditMyItems, {
        body: { ...change, itemIds: this.selected() },
      });
      const message = r.failures.length
        ? this.i18n.translate('bulk.partial', { done: r.done, failed: r.failures.length })
        : this.i18n.translate('bulk.done', { done: r.done });
      this.snack.open(message, undefined, { duration: 4000 });
      this.done.emit();
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    } finally {
      this.busy.set(false);
    }
  }
}
