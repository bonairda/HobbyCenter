import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatChipsModule } from '@angular/material/chips';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listItemCodes } from '../../api/fn/item-scan-controller/list-item-codes';
import { removeItemCode } from '../../api/fn/item-scan-controller/remove-item-code';
import { problemKey } from '../../core/errors/problem';
import { Dialogs } from '../../shared/dialogs';

/**
 * Códigos de barras que los usuarios han asociado al item al escanearlo (ADR-059). Solo
 * para quien edita el catálogo: puede quitar los que estén mal.
 */
@Component({
  selector: 'hc-item-codes',
  imports: [MatChipsModule, MatIconModule, TranslocoDirective],
  template: `
    @if (codes().length) {
      <section *transloco="let t">
        <h2>{{ t('itemCodes.title') }}</h2>
        <p class="muted">{{ t('itemCodes.lead') }}</p>
        <mat-chip-set>
          @for (c of codes(); track c) {
            <mat-chip (removed)="remove(c)">
              {{ c }}
              <button matChipRemove [attr.aria-label]="t('common.delete')">
                <mat-icon>cancel</mat-icon>
              </button>
            </mat-chip>
          }
        </mat-chip-set>
      </section>
    }
  `,
  styles: `
    h2 {
      font: var(--mat-sys-title-medium);
      margin: 24px 0 4px;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
      margin: 0 0 8px;
    }
  `,
})
export class ItemCodes {
  private readonly api = inject(Api);
  private readonly dialogs = inject(Dialogs);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);

  readonly itemId = input.required<string>();
  protected readonly codes = signal<string[]>([]);

  constructor() {
    effect(() => {
      const id = this.itemId();
      untracked(() => {
        this.api
          .invoke(listItemCodes, { id })
          .then((c) => this.codes.set(c))
          .catch(() => this.codes.set([]));
      });
    });
  }

  protected async remove(code: string): Promise<void> {
    if (
      !(await this.dialogs.confirm(this.i18n.translate('itemCodes.removeConfirm', { code }), {
        danger: true,
      }))
    )
      return;
    try {
      await this.api.invoke(removeItemCode, { id: this.itemId(), code });
      this.codes.update((list) => list.filter((c) => c !== code));
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
    }
  }
}
