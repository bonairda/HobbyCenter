import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { uploadFile } from '../../api/fn/files-controller/upload-file';
import { saveTransactionShipment } from '../../api/fn/marketplace-controller/save-transaction-shipment';
import { ShipmentView } from '../../api/models/shipment-view';
import { TransactionView } from '../../api/models/transaction-view';
import { problemCode } from '../../core/errors/problem';
import { NativePhoto } from '../../shared/native-photo';

const MAX_PHOTOS = 4;

export interface ShipmentDialogData {
  id: string;
  shipment?: ShipmentView;
}

/** Datos del envío de quien manda algo (ADR-331). Cierra con la transacción guardada. */
@Component({
  selector: 'hc-shipment-dialog',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    NativePhoto,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('market.shipment.title') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content>
          @if (error(); as code) {
            <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
          }
          <mat-form-field>
            <mat-label>{{ t('market.shipment.carrier') }}</mat-label>
            <input matInput maxlength="60" formControlName="carrier" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('market.shipment.tracking') }}</mat-label>
            <input matInput maxlength="60" autocomplete="off" formControlName="tracking" />
            @if (form.controls.tracking.invalid) {
              <mat-error>{{ t('market.shipment.trackingError') }}</mat-error>
            }
          </mat-form-field>
          <div class="photos">
            @for (p of photos(); track p.id) {
              <div class="photo">
                <img [src]="p.thumbUrl" alt="" />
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
            @if (photos().length < max) {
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
          <p class="hint">{{ t('market.shipment.hint') }}</p>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button mat-button type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            mat-flat-button
            type="submit"
            [disabled]="saving() || uploading() || form.invalid"
          >
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    mat-form-field {
      width: 100%;
    }
    .photos {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 12px;
      padding-top: 8px;
    }
    .photo {
      position: relative;
      img {
        display: block;
        width: 72px;
        height: 72px;
        object-fit: contain;
        border-radius: var(--hc-radius-sm);
        background: var(--mat-sys-surface-container-high);
      }
      button {
        position: absolute;
        top: -12px;
        right: -12px;
        background: var(--mat-sys-surface-container-highest);
      }
    }
    .hint {
      margin: 12px 0 0;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
  `,
})
export class ShipmentDialog {
  private readonly api = inject(Api);
  private readonly ref = inject<MatDialogRef<ShipmentDialog, TransactionView>>(MatDialogRef);
  private readonly data = inject<ShipmentDialogData>(MAT_DIALOG_DATA);
  protected readonly max = MAX_PHOTOS;
  protected readonly saving = signal(false);
  protected readonly uploading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly photos = signal(this.data.shipment?.photos ?? []);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    carrier: this.data.shipment?.carrier ?? '',
    tracking: [
      this.data.shipment?.tracking ?? '',
      Validators.pattern(/^\s*[A-Za-z0-9][A-Za-z0-9 ./-]{3,59}\s*$/),
    ],
  });

  protected async upload(event: Event): Promise<void> {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) return;
    this.uploading.set(true);
    this.error.set(null);
    try {
      const f = await this.api.invoke(uploadFile, { purpose: 'PACKAGE_PHOTO', body: { file } });
      this.photos.update((all) => [
        ...all,
        { id: f.id, url: f.url, thumbUrl: f.url + '?size=thumb' },
      ]);
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.uploading.set(false);
    }
  }

  protected removePhoto(id: string): void {
    this.photos.update((all) => all.filter((p) => p.id !== id));
  }

  protected async save(): Promise<void> {
    if (this.saving() || this.form.invalid) return;
    this.saving.set(true);
    this.error.set(null);
    try {
      const v = this.form.getRawValue();
      this.ref.close(
        await this.api.invoke(saveTransactionShipment, {
          id: this.data.id,
          body: {
            carrier: v.carrier.trim() || undefined,
            tracking: v.tracking.trim() || undefined,
            photoFileIds: this.photos().map((p) => p.id),
          },
        }),
      );
    } catch (e) {
      this.error.set(problemCode(e));
      this.saving.set(false);
    }
  }
}
