import { ShopSales } from './shop-sales';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { createShop } from '../../api/fn/shops-controller/create-shop';
import { getShop } from '../../api/fn/shops-controller/get-shop';
import { updateShop } from '../../api/fn/shops-controller/update-shop';
import { uploadFile } from '../../api/fn/files-controller/upload-file';
import { ShopRequest } from '../../api/models/shop-request';
import { problemKey } from '../../core/errors/problem';
import { ShopContext } from '../../core/shops/shop-context.service';

/**
 * Crear una tienda (/shop/new) o editar sus datos (/shop/:slug/profile): nombre, logo,
 * descripción, ubicación, contacto y horario.
 */
@Component({
  selector: 'hc-shop-form',
  imports: [
    FormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
    ShopSales,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ slug() ? t('shop.form.editTitle') : t('shop.form.newTitle') }}</h1>
      @if (!slug()) {
        <p class="muted">{{ t('shop.form.newLead') }}</p>
      }
      <form class="form" (ngSubmit)="save()">
        <div class="logo">
          <span class="logo-img" aria-hidden="true">
            @if (logoUrl()) {
              <img [src]="logoUrl()" alt="" />
            } @else {
              <mat-icon>storefront</mat-icon>
            }
          </span>
          <button mat-stroked-button type="button" (click)="logoInput.click()">
            <mat-icon>upload</mat-icon>{{ t('shop.form.logo') }}
          </button>
          <input #logoInput type="file" accept="image/*" hidden (change)="upload($event)" />
          @if (logoUrl()) {
            <button
              mat-button
              type="button"
              (click)="model.logoFileId = undefined; logoUrl.set(null)"
            >
              {{ t('shop.form.removeLogo') }}
            </button>
          }
        </div>
        <mat-form-field>
          <mat-label>{{ t('shop.form.name') }}</mat-label>
          <input matInput name="name" [(ngModel)]="model.name" required maxlength="80" />
        </mat-form-field>
        <mat-form-field>
          <mat-label>{{ t('shop.form.description') }}</mat-label>
          <textarea
            matInput
            name="description"
            rows="4"
            [(ngModel)]="model.description"
            maxlength="2000"
          ></textarea>
        </mat-form-field>
        <div class="row">
          <mat-form-field>
            <mat-label>{{ t('shop.form.city') }}</mat-label>
            <input matInput name="city" [(ngModel)]="model.city" maxlength="80" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('shop.form.address') }}</mat-label>
            <input matInput name="address" [(ngModel)]="model.address" maxlength="200" />
          </mat-form-field>
        </div>
        <div class="row">
          <mat-form-field>
            <mat-label>{{ t('shop.form.website') }}</mat-label>
            <input
              matInput
              name="website"
              type="url"
              [(ngModel)]="model.website"
              placeholder="https://"
              maxlength="300"
            />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('shop.form.phone') }}</mat-label>
            <input matInput name="phone" type="tel" [(ngModel)]="model.phone" maxlength="30" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('shop.form.email') }}</mat-label>
            <input matInput name="email" type="email" [(ngModel)]="model.email" maxlength="200" />
          </mat-form-field>
        </div>
        <mat-form-field>
          <mat-label>{{ t('shop.form.hours') }}</mat-label>
          <textarea
            matInput
            name="hours"
            rows="2"
            [(ngModel)]="model.openingHours"
            maxlength="500"
            [placeholder]="t('shop.form.hoursHint')"
          ></textarea>
        </mat-form-field>
        <div class="location">
          <mat-icon>place</mat-icon>
          @if (model.latitude != null) {
            <span>{{ t('shop.form.locationSet') }}</span>
            <button
              mat-button
              type="button"
              (click)="model.latitude = undefined; model.longitude = undefined"
            >
              {{ t('shop.form.locationRemove') }}
            </button>
          } @else {
            <span class="muted">{{ t('shop.form.locationHint') }}</span>
          }
          <button mat-stroked-button type="button" (click)="locate()">
            <mat-icon>my_location</mat-icon>{{ t('shop.form.locationUse') }}
          </button>
        </div>
        <div class="save-bar">
          <button mat-flat-button type="submit" [disabled]="saving() || !model.name.trim()">
            {{ slug() ? t('common.save') : t('shop.form.create') }}
          </button>
        </div>
      </form>
      @if (shopId(); as id) {
        <hc-shop-sales [shopId]="id" />
      }
    </ng-container>
  `,
  styles: `
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .form {
      display: flex;
      flex-direction: column;
      gap: 12px;
      max-width: 760px;
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: 12px;
      mat-form-field {
        flex: 1 1 200px;
      }
    }
    .logo {
      display: flex;
      align-items: center;
      gap: 16px;
    }
    .logo-img {
      width: 72px;
      height: 72px;
      border-radius: var(--hc-radius);
      display: grid;
      place-items: center;
      overflow: hidden;
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
      img {
        width: 100%;
        height: 100%;
        object-fit: cover;
      }
    }
    .upload {
      cursor: pointer;
    }
    .location {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: 8px;
    }
  `,
})
export class ShopForm {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly context = inject(ShopContext);

  /** Tienda a editar (vacío al crear). */
  readonly slug = input<string>();
  protected model: ShopRequest = { name: '' };
  protected readonly logoUrl = signal<string | null>(null);
  protected readonly saving = signal(false);
  protected readonly shopId = signal<string | null>(null);

  constructor() {
    effect(() => {
      const slug = this.slug();
      untracked(() => {
        if (!slug) return;
        this.api.invoke(getShop, { slug }).then((s) => {
          this.shopId.set(s.id);
          this.model = {
            name: s.name,
            description: s.description,
            logoFileId: s.logoFileId,
            city: s.city,
            address: s.address,
            country: s.country,
            website: s.website,
            phone: s.phone,
            email: s.email,
            openingHours: s.openingHours,
            latitude: s.latitude,
            longitude: s.longitude,
          };
          this.logoUrl.set(s.logoUrl ?? null);
        });
      });
    });
  }

  /** La posición del dispositivo, aproximada (~100 m), como ubicación de la tienda. */
  protected locate(): void {
    if (!navigator.geolocation) {
      this.snack.open(this.i18n.translate('shopsDir.noGeo'), undefined, { duration: 4000 });
      return;
    }
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        this.model.latitude = Math.round(pos.coords.latitude * 1000) / 1000;
        this.model.longitude = Math.round(pos.coords.longitude * 1000) / 1000;
      },
      () => this.snack.open(this.i18n.translate('shopsDir.noGeo'), undefined, { duration: 4000 }),
      { timeout: 10_000 },
    );
  }

  protected upload(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) return;
    this.api
      .invoke(uploadFile, { purpose: 'AVATAR', body: { file } })
      .then((f) => {
        this.model.logoFileId = f.id;
        this.logoUrl.set(f.url);
      })
      .catch((e) => this.error(e));
  }

  protected save(): void {
    // «mitienda.es» vale: el https:// lo ponemos nosotros
    const web = this.model.website?.trim();
    if (web && !/^https?:\/\//i.test(web)) this.model.website = 'https://' + web;
    this.saving.set(true);
    const call = this.shopId()
      ? this.api.invoke(updateShop, { id: this.shopId()!, body: this.model })
      : this.api.invoke(createShop, { body: this.model });
    call
      .then(async (shop) => {
        await this.context.reload();
        this.snack.open(
          this.i18n.translate(this.shopId() ? 'common.saved' : 'shop.form.created'),
          undefined,
          {
            duration: 2500,
          },
        );
        if (!this.shopId()) this.context.switchTo(shop.slug);
        else void this.router.navigate(['/shop', shop.slug]);
      })
      .catch((e) => this.error(e))
      .finally(() => this.saving.set(false));
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
