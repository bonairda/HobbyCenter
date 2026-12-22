import { Component, computed, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../api/api';
import { createItemCopy } from '../api/fn/copies-controller/create-item-copy';
import { deleteItemCopy } from '../api/fn/copies-controller/delete-item-copy';
import { updateItemCopy } from '../api/fn/copies-controller/update-item-copy';
import { uploadFile } from '../api/fn/files-controller/upload-file';
import { CopyView } from '../api/models/copy-view';
import { MyLocations } from '../core/collection/my-locations.service';
import { problemCode } from '../core/errors/problem';
import { NativePhoto } from './native-photo';

export const COMPANIES = [
  'PSA',
  'BGS',
  'CGC',
  'SGC',
  'TAG',
  'ACE',
  'PCA',
  'GRAAD',
  'AFG',
  'CBCS',
  'WATA',
  'VGA',
  'OTHER',
];
const MAX_PHOTOS = 6;

export interface CopyDialogData {
  itemId: string;
  currency: string;
  copy?: CopyView;
}

/** Ficha de una copia: graduación, valor, dónde está y fotos (ADR-248). Cierra con `true` si algo cambia. */
@Component({
  selector: 'hc-copy-dialog',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    NativePhoto,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t(data.copy ? 'copies.edit' : 'copies.add') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="grid">
          @if (error(); as code) {
            <div class="notice error full" role="alert">{{ t('errors.' + code) }}</div>
          }
          <mat-form-field class="full">
            <mat-label>{{ t('copies.company') }}</mat-label>
            <mat-select formControlName="company">
              <mat-option value="">{{ t('copies.ungraded') }}</mat-option>
              @for (c of companies; track c) {
                <mat-option [value]="c">{{ c === 'OTHER' ? t('copies.other') : c }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          @if (graded()) {
            <mat-form-field>
              <mat-label>{{ t('copies.grade') }}</mat-label>
              <input matInput type="number" min="0" max="10" step="0.1" formControlName="grade" />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('copies.certificate') }}</mat-label>
              <input matInput maxlength="40" formControlName="certificate" />
            </mat-form-field>
          }
          <mat-form-field>
            <mat-label>{{ t('copies.value') }}</mat-label>
            <input matInput type="number" min="0" step="0.01" formControlName="value" />
            <span matTextSuffix>{{ currency }}</span>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('location.label') }}</mat-label>
            <input matInput maxlength="60" formControlName="location" list="hc-copy-places" />
          </mat-form-field>
          <datalist id="hc-copy-places">
            @for (l of locations.names(); track l) {
              <option [value]="l"></option>
            }
          </datalist>
          <mat-form-field class="full">
            <mat-label>{{ t('itemActions.notes') }}</mat-label>
            <textarea matInput rows="2" maxlength="1000" formControlName="notes"></textarea>
          </mat-form-field>
          <div class="photos full">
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
          <p class="hint full">{{ t('copies.private') }}</p>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          @if (data.copy) {
            <button
              mat-button
              type="button"
              class="delete"
              [disabled]="saving()"
              (click)="remove()"
            >
              <mat-icon>delete</mat-icon>{{ t('copies.remove') }}
            </button>
          }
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
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(140px, 1fr));
      gap: 0 12px;
    }
    .full {
      grid-column: 1 / -1;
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
        height: 96px;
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
    .delete {
      color: var(--mat-sys-error);
      margin-right: auto;
    }
  `,
})
export class CopyDialog {
  private readonly api = inject(Api);
  private readonly ref = inject<MatDialogRef<CopyDialog, boolean>>(MatDialogRef);
  protected readonly data = inject<CopyDialogData>(MAT_DIALOG_DATA);
  protected readonly locations = inject(MyLocations);
  protected readonly companies = COMPANIES;
  protected readonly max = MAX_PHOTOS;
  protected readonly currency = this.data.copy?.currency ?? this.data.currency;
  protected readonly saving = signal(false);
  protected readonly uploading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly photos = signal(this.data.copy?.photos ?? []);
  protected readonly form = inject(FormBuilder).group({
    company: this.data.copy?.company ?? '',
    grade: [this.data.copy?.grade ?? null, [Validators.min(0), Validators.max(10)]],
    certificate: this.data.copy?.certificate ?? '',
    value: [
      this.data.copy?.valueCents == null ? null : this.data.copy.valueCents / 100,
      Validators.min(0),
    ],
    location: this.data.copy?.location ?? '',
    notes: this.data.copy?.notes ?? '',
  });
  private readonly company = toSignal(this.form.controls.company.valueChanges, {
    initialValue: this.form.controls.company.value,
  });
  protected readonly graded = computed(() => !!this.company());

  constructor() {
    void this.locations.load();
  }

  protected async upload(event: Event): Promise<void> {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) return;
    this.uploading.set(true);
    this.error.set(null);
    try {
      const f = await this.api.invoke(uploadFile, { purpose: 'COPY_PHOTO', body: { file } });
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

  protected save(): Promise<void> {
    const v = this.form.getRawValue();
    const { itemId, copy } = this.data;
    const body = {
      company: v.company || undefined,
      grade: v.grade ?? undefined,
      certificate: v.certificate || undefined,
      valueCents: v.value == null ? undefined : Math.round(v.value * 100),
      currency: this.currency,
      location: v.location || undefined,
      notes: v.notes || undefined,
      photoFileIds: this.photos().map((p) => p.id),
    };
    return this.run(() =>
      copy
        ? this.api.invoke(updateItemCopy, { itemId, id: copy.id, body })
        : this.api.invoke(createItemCopy, { itemId, body }),
    );
  }

  protected remove(): Promise<void> {
    return this.run(() =>
      this.api.invoke(deleteItemCopy, { itemId: this.data.itemId, id: this.data.copy!.id }),
    );
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    if (this.saving()) return;
    this.saving.set(true);
    this.error.set(null);
    try {
      await action();
      this.ref.close(true);
    } catch (e) {
      this.error.set(problemCode(e));
      this.saving.set(false);
    }
  }
}
