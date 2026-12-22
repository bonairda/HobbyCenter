import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';
import { Api } from '../api/api';
import { listItemCopies } from '../api/fn/copies-controller/list-item-copies';
import { CopyView } from '../api/models/copy-view';
import { LanguageService } from '../core/i18n/language.service';
import { CopyDialog, CopyDialogData } from './copy-dialog';
import { ImageViewerService } from './image-viewer';
import { money } from './money';

/** Las copias con ficha propia de algo que se tiene: graduadas, con fotos o con su valor (ADR-248). */
@Component({
  selector: 'hc-item-copies',
  imports: [MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    <div class="copies" *transloco="let t">
      @for (c of copies(); track c.id) {
        <div class="copy">
          @if (c.photos[0]; as p) {
            <button
              type="button"
              class="photo"
              (click)="look(c)"
              [attr.aria-label]="t('copies.look', { count: c.photos.length })"
            >
              <img [src]="p.thumbUrl" alt="" loading="lazy" />
              @if (c.photos.length > 1) {
                <span>{{ c.photos.length }}</span>
              }
            </button>
          }
          <div class="text">
            <strong>{{
              c.company
                ? (c.company === 'OTHER' ? t('copies.graded') : c.company) + ' ' + (c.grade ?? '')
                : t('copies.ungraded')
            }}</strong>
            <small>{{ facts(c) }}</small>
          </div>
          <button mat-icon-button (click)="open(c)" [attr.aria-label]="t('copies.edit')">
            <mat-icon>edit</mat-icon>
          </button>
        </div>
      }
      @if (copies().length < quantity()) {
        <button mat-button class="add" (click)="open()">
          <mat-icon>workspace_premium</mat-icon>{{ t('copies.addLong') }}
        </button>
      }
    </div>
  `,
  styles: `
    .copies {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      align-items: center;
      margin: 8px 0;
    }
    .copy {
      display: flex;
      align-items: center;
      gap: 10px;
      padding: 6px 6px 6px 10px;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface-container-high);
      min-width: 0;
    }
    .photo {
      position: relative;
      padding: 0;
      border: 0;
      background: none;
      cursor: zoom-in;
      img {
        display: block;
        width: 42px;
        height: 56px;
        object-fit: contain;
      }
      span {
        position: absolute;
        right: 0;
        bottom: 0;
        padding: 0 4px;
        border-radius: var(--hc-control-radius);
        background: var(--mat-sys-inverse-surface);
        color: var(--mat-sys-inverse-on-surface);
        font: var(--mat-sys-label-small);
      }
    }
    .text {
      display: grid;
      min-width: 0;
      small {
        color: var(--mat-sys-on-surface-variant);
        overflow-wrap: anywhere;
      }
    }
    .add {
      margin-left: -12px;
    }
  `,
})
export class ItemCopies {
  readonly itemId = input.required<string>();
  readonly title = input('');
  readonly quantity = input.required<number>();
  readonly currency = input.required<string>();
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly viewer = inject(ImageViewerService);
  private readonly language = inject(LanguageService);
  protected readonly copies = signal<CopyView[]>([]);

  constructor() {
    effect(() => {
      this.itemId();
      untracked(() => void this.load());
    });
  }

  protected facts(c: CopyView): string {
    return [
      c.certificate && 'N.º ' + c.certificate,
      c.valueCents != null && money(c.valueCents, c.currency ?? 'EUR', this.language.current()),
      c.location,
      c.notes,
    ]
      .filter(Boolean)
      .join(' · ');
  }

  protected look(c: CopyView): void {
    const urls = c.photos.map((p) => p.url);
    this.viewer.open(urls, urls[0], this.title());
  }

  protected async open(copy?: CopyView): Promise<void> {
    const data: CopyDialogData = { itemId: this.itemId(), currency: this.currency(), copy };
    const ref = this.dialog.open<CopyDialog, CopyDialogData, boolean>(CopyDialog, { data });
    if (await firstValueFrom(ref.afterClosed())) void this.load();
  }

  private async load(): Promise<void> {
    const itemId = this.itemId();
    const copies = await this.api.invoke(listItemCopies, { itemId }).catch(() => []);
    if (itemId === this.itemId()) this.copies.set(copies);
  }
}
