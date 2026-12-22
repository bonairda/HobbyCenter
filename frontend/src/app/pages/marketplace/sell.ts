import { BackService } from '../../core/navigation/back.service';
import { BackLink } from '../../shared/back-link';
import { EditionSelect } from '../../shared/editions';
import { NativePhoto } from '../../shared/native-photo';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { createListing } from '../../api/fn/marketplace-controller/create-listing';
import { getItem } from '../../api/fn/items-controller/get-item';
import { getListing } from '../../api/fn/marketplace-controller/get-listing';
import { getMyItem } from '../../api/fn/collection-controller/get-my-item';
import { updateListing } from '../../api/fn/marketplace-controller/update-listing';
import { uploadFile } from '../../api/fn/files-controller/upload-file';
import { getItemPriceHistory } from '../../api/fn/collection-controller/get-item-price-history';
import { ValueEstimateView } from '../../api/models/value-estimate-view';
import { LanguageService } from '../../core/i18n/language.service';
import { money } from '../../shared/money';
import { SellPick } from './sell-pick';
import { RecordPreferences } from '../../core/collection/record-preferences.service';
import { problemKey } from '../../core/errors/problem';

type ListingType = 'SALE' | 'TRADE' | 'SALE_OR_TRADE';

/**
 * Crear (/marketplace/sell?item=) o editar (/marketplace/:id/edit) un anuncio de un item de
 * la colección: venta, intercambio o ambos, precio, estado, cantidad, entrega, ubicación,
 * descripción y hasta 6 fotos (ADR-053).
 */
@Component({
  selector: 'hc-sell',
  imports: [
    SellPick,
    BackLink,
    EditionSelect,
    NativePhoto,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t(id() ? 'market.editListing' : 'market.sellTitle') }}</h1>
      @if (!id() && !item()) {
        <hc-sell-pick />
      } @else if (notOwned()) {
        <p class="notice info">{{ t('market.notOwned') }}</p>
        <a mat-stroked-button [routerLink]="itemLink()">{{ t('market.seeItem') }}</a>
      } @else if (title()) {
        <div class="what">
          @if (cover(); as url) {
            <img [src]="url" alt="" />
          }
          <div>
            <strong>{{ title() }}</strong>
            @if (!id()) {
              <a routerLink="/marketplace/sell">{{ t('market.pickOther') }}</a>
            }
          </div>
        </div>
        <form class="form" (submit)="$event.preventDefault(); save()">
          <mat-button-toggle-group
            name="type"
            [(ngModel)]="type"
            [attr.aria-label]="t('market.type')"
          >
            <mat-button-toggle value="SALE">{{ t('market.types.SALE') }}</mat-button-toggle>
            <mat-button-toggle value="TRADE">{{ t('market.types.TRADE') }}</mat-button-toggle>
            <mat-button-toggle value="SALE_OR_TRADE">{{
              t('market.types.SALE_OR_TRADE')
            }}</mat-button-toggle>
          </mat-button-toggle-group>
          @if (type !== 'TRADE' && estimate(); as e) {
            <p class="worth">
              <mat-icon aria-hidden="true">sell</mat-icon>
              <span
                >{{ t('market.worth', { price: money(e.valueCents, e.currency) }) }}
                <small>{{ t('valuation.basis.' + e.basis, { count: e.samples }) }}</small></span
              >
              <button mat-stroked-button type="button" (click)="use(e)">
                {{ t('market.usePrice') }}
              </button>
            </p>
          }
          <div class="row">
            @if (type !== 'TRADE') {
              <mat-form-field>
                <mat-label>{{ t(quantity > 1 ? 'market.priceEach' : 'market.price') }}</mat-label>
                <input
                  matInput
                  type="number"
                  min="0"
                  step="0.01"
                  name="price"
                  [(ngModel)]="price"
                  required
                />
              </mat-form-field>
              <mat-form-field class="currency">
                <mat-label>{{ t('market.currency') }}</mat-label>
                <input matInput name="currency" maxlength="3" [(ngModel)]="currency" />
              </mat-form-field>
            }
            @if (itemId) {
              <hc-edition-select
                [itemId]="itemId"
                [value]="editionId"
                (changed)="editionId = $event"
              />
            }
            <mat-form-field>
              <mat-label>{{ t('market.condition') }}</mat-label>
              <mat-select name="condition" [(ngModel)]="condition">
                <mat-option [value]="null">—</mat-option>
                @for (c of conditions; track c) {
                  <mat-option [value]="c">{{ t('market.conditions.' + c) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field class="qty">
              <mat-label>{{ t('market.quantity') }}</mat-label>
              <input
                matInput
                type="number"
                min="1"
                [max]="maxQuantity()"
                name="quantity"
                [(ngModel)]="quantity"
              />
              <mat-hint [class.bad]="tooMany()">{{
                t('market.youOwn', { count: maxQuantity() })
              }}</mat-hint>
            </mat-form-field>
          </div>
          <div class="row">
            <mat-checkbox name="inPerson" [(ngModel)]="inPerson">{{
              t('market.shippingOptions.IN_PERSON')
            }}</mat-checkbox>
            <mat-checkbox name="shipping" [(ngModel)]="shipping">{{
              t('market.shippingOptions.SHIPPING')
            }}</mat-checkbox>
          </div>
          <mat-form-field>
            <mat-label>{{ t('market.location') }}</mat-label>
            <input
              matInput
              name="location"
              maxlength="100"
              [(ngModel)]="location"
              [placeholder]="t('market.locationHint')"
            />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('market.description') }}</mat-label>
            <textarea
              matInput
              name="description"
              rows="5"
              maxlength="2000"
              [(ngModel)]="description"
            ></textarea>
          </mat-form-field>
          <div class="photos">
            @for (p of photos(); track p.id) {
              <div class="photo">
                <img [src]="p.url" alt="" />
                <button
                  mat-icon-button
                  type="button"
                  (click)="removePhoto(p.id)"
                  [attr.aria-label]="t('market.removePhoto')"
                >
                  <mat-icon>close</mat-icon>
                </button>
              </div>
            }
            @if (photos().length < 6) {
              <button
                mat-stroked-button
                type="button"
                (click)="file.click()"
                [disabled]="uploading()"
              >
                <mat-icon>add_a_photo</mat-icon>{{ t('market.addPhoto') }}
              </button>
              <input
                #file
                type="file"
                hcNativePhoto
                accept="image/png,image/jpeg,image/gif,image/webp"
                hidden
                (change)="upload($event)"
              />
            }
          </div>
          <p class="muted small"><mat-icon inline>info</mat-icon> {{ t('market.disclaimer') }}</p>
          <div class="save-bar">
            <button
              mat-flat-button
              type="submit"
              [disabled]="busy() || tooMany() || (!inPerson && !shipping)"
            >
              {{ t(id() ? 'common.save' : 'market.publish') }}
            </button>
            <a mat-button [hcBack]="id() ? ['/marketplace', id()] : itemLink()">{{
              t('common.cancel')
            }}</a>
          </div>
        </form>
      }
    </ng-container>
  `,
  styles: `
    .what {
      display: flex;
      align-items: center;
      gap: 16px;
      margin-bottom: 16px;
      img {
        width: 72px;
        height: 96px;
        object-fit: contain;
        border-radius: var(--hc-radius-sm);
      }
      strong {
        display: block;
        font: var(--mat-sys-title-medium);
      }
    }
    .worth {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 12px;
      margin: 0;
      padding: 12px 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container);
      span {
        flex: 1 1 200px;
      }
      small {
        display: block;
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .form {
      display: flex;
      flex-direction: column;
      gap: 8px;
      max-width: 720px;
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: 8px 16px;
      align-items: flex-start;
    }
    .currency {
      width: 100px;
    }
    .qty {
      width: 150px;
    }
    .bad {
      color: var(--mat-sys-error);
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .photos {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      align-items: center;
    }
    .photo {
      position: relative;
      img {
        width: 96px;
        height: 96px;
        object-fit: cover;
        border-radius: var(--hc-radius-sm);
      }
      button {
        position: absolute;
        top: -8px;
        right: -8px;
        background: var(--mat-sys-surface-container-high);
      }
    }
    .actions {
      display: flex;
      gap: 8px;
    }
  `,
})
export class Sell {
  private readonly back = inject(BackService);
  private readonly api = inject(Api);
  private readonly preferences = inject(RecordPreferences);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  /** Anuncio a editar (ruta /marketplace/:id/edit). */
  readonly id = input<string>();
  /** Item a vender (?item=). */
  readonly item = input<string>();
  /** Tipo de anuncio (?as=TRADE desde un intercambio sugerido, ADR-104). */
  readonly as = input<string>();
  protected readonly conditions = ['MINT', 'NEAR_MINT', 'GOOD', 'PLAYED', 'POOR'];
  private readonly language = inject(LanguageService);
  protected readonly title = signal('');
  protected readonly cover = signal<string | null>(null);
  /** Lo que vale ahora, para orientar el precio (ADR-179). */
  protected readonly estimate = signal<ValueEstimateView | null>(null);
  protected readonly itemLink = signal<unknown[]>(['/explore']);
  protected readonly notOwned = signal(false);
  protected readonly maxQuantity = signal(1);
  protected readonly photos = signal<{ id: string; url: string }[]>([]);
  protected readonly uploading = signal(false);
  protected readonly busy = signal(false);
  protected itemId = '';
  /** Edición que se vende (ADR-099); al vender desde la colección, la de mi copia. */
  protected editionId: string | null = null;
  protected type: ListingType = 'SALE';
  protected price: number | null = null;
  protected currency = 'EUR';
  protected condition: string | null = null;
  protected quantity = 1;
  protected inPerson = true;
  protected shipping = true;
  protected location = '';
  protected description = '';

  constructor() {
    effect(() => {
      const id = this.id();
      const item = this.item();
      untracked(() => (id ? this.loadListing(id) : item ? this.loadItem(item) : undefined));
    });
  }

  protected money(cents: number, currency: string): string {
    return money(cents, currency, this.language.current());
  }

  /** Más copias de las que se tienen (o ninguna). */
  protected tooMany(): boolean {
    const n = Number(this.quantity);
    return !(n >= 1 && n <= this.maxQuantity());
  }

  protected use(e: ValueEstimateView): void {
    this.price = e.valueCents / 100;
    this.currency = e.currency;
  }

  private loadEstimate(itemId: string): void {
    this.estimate.set(null);
    this.api
      .invoke(getItemPriceHistory, { itemId })
      .then((h) => {
        if (this.itemId === itemId) this.estimate.set(h.estimate ?? null);
      })
      .catch(() => undefined);
  }

  private loadItem(itemId: string): void {
    // Se puede llegar desde otro («Elegir otro»): se empieza de cero
    if (this.itemId !== itemId) {
      this.title.set('');
      this.price = null;
      this.quantity = 1;
    }
    this.itemId = itemId;
    this.notOwned.set(false);
    void this.preferences.load().then((p) => (this.currency = p.currency));
    this.loadEstimate(itemId);
    const as = this.as();
    if (as === 'TRADE' || as === 'SALE_OR_TRADE') this.type = as;
    this.api.invoke(getItem, { id: itemId }).then((i) => {
      this.title.set(i.title);
      this.cover.set(i.coverUrl ?? null);
      this.itemLink.set(['/h', i.hobby, 'items', i.id]);
    });
    this.api
      .invoke(getMyItem, { itemId })
      .then((s) => {
        if (!s.inCollection) {
          this.notOwned.set(true);
          return;
        }
        this.maxQuantity.set(s.quantity ?? 1);
        this.condition = s.condition ?? null;
        this.editionId = s.editionId ?? null;
      })
      .catch(() => this.notOwned.set(true));
  }

  private loadListing(id: string): void {
    this.api.invoke(getListing, { id }).then((l) => {
      this.itemId = l.item.id;
      this.title.set(l.item.title);
      this.cover.set(l.item.coverUrl ?? null);
      this.loadEstimate(l.item.id);
      this.itemLink.set(['/h', l.item.hobby, 'items', l.item.id]);
      this.type = l.type as ListingType;
      this.price = l.priceCents !== null && l.priceCents !== undefined ? l.priceCents / 100 : null;
      this.currency = l.currency;
      this.condition = l.condition ?? null;
      this.editionId = l.editionId ?? null;
      this.quantity = l.quantity;
      this.inPerson = l.shipping.includes('IN_PERSON');
      this.shipping = l.shipping.includes('SHIPPING');
      this.location = l.location ?? '';
      this.description = l.description ?? '';
      this.photos.set(l.photoFileIds.map((fid, i) => ({ id: fid, url: l.photoUrls[i] })));
      this.api
        .invoke(getMyItem, { itemId: l.item.id })
        .then((s) => this.maxQuantity.set(s.quantity ?? 1));
    });
  }

  protected upload(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) return;
    this.uploading.set(true);
    this.api
      .invoke(uploadFile, { purpose: 'LISTING_PHOTO', body: { file } })
      .then((f) => this.photos.update((p) => [...p, { id: f.id, url: f.url }]))
      .catch((e) => this.error(e))
      .finally(() => this.uploading.set(false));
  }

  protected removePhoto(id: string): void {
    this.photos.update((p) => p.filter((x) => x.id !== id));
  }

  protected save(): void {
    const body = {
      itemId: this.itemId,
      type: this.type,
      priceCents:
        this.type === 'TRADE' || this.price === null
          ? undefined
          : Math.round(Number(this.price) * 100),
      currency: this.currency.trim().toUpperCase() || 'EUR',
      condition: this.condition ?? undefined,
      quantity: Number(this.quantity) || 1,
      shipping: [...(this.inPerson ? ['IN_PERSON'] : []), ...(this.shipping ? ['SHIPPING'] : [])],
      location: this.location.trim() || undefined,
      description: this.description.trim() || undefined,
      photoFileIds: this.photos().map((p) => p.id),
      editionId: this.editionId ?? undefined,
    };
    this.busy.set(true);
    const id = this.id();
    const call = id
      ? this.api.invoke(updateListing, { id, body })
      : this.api.invoke(createListing, { body });
    call
      .then((l) => {
        if (this.id()) this.back.leave(['/marketplace', l.id]);
        else void this.router.navigate(['/marketplace', l.id], { replaceUrl: true });
      })
      .catch((e) => this.error(e))
      .finally(() => this.busy.set(false));
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
