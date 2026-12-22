import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationStart, Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { findItemsByText } from '../../api/fn/item-scan-controller/find-items-by-text';
import { problemKey } from '../../core/errors/problem';
import { ExternalImport } from '../../shared/external-import';
import { ScanCard, ScanEntry } from '../../shared/scan/card-scans.service';

export interface CardResultData {
  /** Las que pueden ser, la más probable primero; vacío si no se ha leído nada que sirva. */
  items: ScanCard[];
  /** La que es esa misma impresión, si se sabe. */
  exactId: string | null;
  /** Error del lector (clave de texto), si no es que no se haya reconocido. */
  error: string | null;
  hobby: string;
  /** Se abre para buscarla, no porque se acabe de leer: cerrar no vuelve a la cámara. */
  byHand?: boolean;
  search: (name: string, number: string) => Promise<ScanCard[]>;
  /** @returns false si no se ha podido añadir */
  add: (item: ScanCard) => Promise<boolean>;
}

/** El número escrito a mano, como en el pie de una carta para que el servidor lo entienda. */
export function footerOf(number: string): string {
  return /^\d+$/.test(number) ? 'C ' + number : number.toUpperCase();
}

/** `again`: volver a abrir la cámara. */
export type CardResultAnswer = 'again' | undefined;

/**
 * Lo que sale al leer una carta (ADR-157): la carta, las otras que pueden ser y, si no es ninguna o
 * no se ha leído, volver a intentarlo o buscarla a mano.
 */
@Component({
  selector: 'hc-card-result',
  imports: [
    ExternalImport,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('scan.popup.' + kind()) }}</h2>
      <mat-dialog-content>
        @if (chosen(); as c) {
          <div class="chosen">
            @if (c.coverUrl) {
              <img [src]="c.coverUrl" [alt]="c.title" />
            } @else {
              <span class="nocover"><mat-icon>style</mat-icon></span>
            }
            <strong>{{ c.title }}</strong>
            <small>{{ c.detail }}</small>
            @if (c.id === data.exactId) {
              <small class="exact"><mat-icon inline>verified</mat-icon>{{ t('scan.exact') }}</small>
            }
          </div>
          @if (items().length > 1) {
            <p class="muted">{{ t('scan.popup.others') }}</p>
            <div class="others">
              @for (i of items(); track i.id) {
                <button
                  type="button"
                  [class.on]="i.id === c.id"
                  [attr.aria-pressed]="i.id === c.id"
                  [attr.aria-label]="i.title + ' ' + (i.detail ?? '')"
                  (click)="chosen.set(i)"
                >
                  @if (i.coverUrl) {
                    <img [src]="i.coverUrl" alt="" loading="lazy" />
                  } @else {
                    <span class="nocover small">{{ i.title }}</span>
                  }
                  <small>{{ i.detail }}</small>
                </button>
              }
            </div>
          }
        } @else if (!searched() && !data.byHand) {
          <p>{{ t(data.error ?? 'scan.popup.failedHint') }}</p>
        }

        @if (manual()) {
          <form class="manual" (submit)="$event.preventDefault(); find(name.value, number.value)">
            <mat-form-field subscriptSizing="dynamic" class="name">
              <mat-label>{{ t('scan.popup.name') }}</mat-label>
              <input matInput #name maxlength="100" autocomplete="off" />
            </mat-form-field>
            <mat-form-field subscriptSizing="dynamic" class="number">
              <mat-label>{{ t('scan.popup.number') }}</mat-label>
              <input matInput #number maxlength="12" placeholder="25/198" autocomplete="off" />
            </mat-form-field>
            <button mat-stroked-button type="submit" [disabled]="busy()">
              <mat-icon>search</mat-icon>{{ t('scan.search') }}
            </button>
          </form>
          @if (problem(); as p) {
            <p class="muted" role="status">{{ t(p) }}</p>
          } @else if (searched() && !busy() && !items().length) {
            <p class="muted" role="status">{{ t('scan.popup.nothing') }}</p>
            <!-- Puede estar en el catálogo de fuera, y aquí no todavía -->
            <hc-external-import [hobby]="data.hobby" [initialQuery]="asked()" />
          }
        }
        @if (busy()) {
          <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
        }
      </mat-dialog-content>
      <mat-dialog-actions>
        @if (chosen(); as c) {
          <button mat-flat-button [disabled]="busy()" (click)="add(c)">
            <mat-icon>library_add</mat-icon>{{ t(data.byHand ? 'scan.thisOne' : 'scan.add') }}
          </button>
          <button mat-button (click)="open(c)">{{ t('scan.popup.open') }}</button>
        }
        @if (!manual()) {
          <button mat-button (click)="manual.set(true)">{{ t('scan.popup.byHand') }}</button>
        }
        @if (data.byHand) {
          <!-- La cámara sigue detrás -->
        } @else if (chosen()) {
          <button mat-button (click)="ref.close('again')">{{ t('scan.again') }}</button>
        } @else {
          <button mat-flat-button (click)="ref.close('again')">
            <mat-icon>refresh</mat-icon>{{ t('scan.popup.retry') }}
          </button>
        }
        <button mat-button mat-dialog-close>{{ t('common.close') }}</button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .chosen {
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 4px;
      text-align: center;
      img,
      .nocover {
        height: min(44vh, 360px);
        max-width: 100%;
        object-fit: contain;
        border-radius: var(--hc-radius-sm);
      }
      .nocover {
        aspect-ratio: 63 / 88;
      }
    }
    .nocover {
      display: grid;
      place-items: center;
      background: var(--mat-sys-surface-container-high);
    }
    .exact {
      color: var(--mat-sys-primary);
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
      margin: 12px 0 4px;
    }
    .others {
      display: flex;
      gap: 8px;
      flex-wrap: wrap;
      max-height: 260px;
      overflow: hidden auto;
      padding: 4px;
      button {
        flex: 0 0 76px;
        padding: 4px;
        border: 2px solid transparent;
        border-radius: var(--hc-radius-sm);
        background: none;
        color: inherit;
        cursor: pointer;
        &.on {
          border-color: var(--mat-sys-primary);
        }
      }
      img,
      .nocover {
        width: 100%;
        height: 90px;
        object-fit: contain;
      }
      small {
        display: block;
        overflow-wrap: anywhere;
        font: var(--mat-sys-label-small);
      }
    }
    .manual {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;
      margin-top: 12px;
      .name {
        flex: 1 1 180px;
      }
      .number {
        flex: 0 1 120px;
      }
    }
    mat-dialog-actions {
      flex-wrap: wrap;
      gap: 4px;
    }
  `,
})
export class CardResult {
  protected readonly data = inject<CardResultData>(MAT_DIALOG_DATA);
  protected readonly ref = inject<MatDialogRef<CardResult, CardResultAnswer>>(MatDialogRef);
  private readonly router = inject(Router);

  protected readonly items = signal(this.data.items);
  protected readonly chosen = signal<ScanCard | null>(this.data.items[0] ?? null);
  /** Sin nada que enseñar, buscar a mano ya sale abierto. */
  protected readonly manual = signal(this.data.items.length === 0);
  protected readonly searched = signal(false);
  protected readonly busy = signal(false);
  protected readonly problem = signal<string | null>(null);
  /** Lo que se ha buscado a mano. */
  protected readonly asked = signal('');
  protected readonly kind = computed(() => {
    if (this.data.byHand) return 'byHand';
    if (!this.chosen()) return this.searched() ? 'byHand' : 'failed';
    return this.data.exactId || this.items().length === 1 ? 'found' : 'choose';
  });

  constructor() {
    // Ir a la ficha de una recién importada
    this.router.events.pipe(takeUntilDestroyed()).subscribe((e) => {
      if (e instanceof NavigationStart) this.ref.close();
    });
  }

  protected async find(name: string, number: string): Promise<void> {
    if (!name.trim() && !number.trim()) return;
    this.busy.set(true);
    this.problem.set(null);
    this.asked.set(name.trim());
    try {
      const items = await this.data.search(name.trim(), number.trim());
      this.items.set(items);
      this.chosen.set(items[0] ?? null);
    } catch (e) {
      this.problem.set(problemKey(e));
    } finally {
      this.searched.set(true);
      this.busy.set(false);
    }
  }

  /** Añadida, a por la siguiente. */
  protected async add(item: ScanCard): Promise<void> {
    this.busy.set(true);
    const ok = await this.data.add(item);
    this.busy.set(false);
    if (ok) this.ref.close('again');
  }

  protected open(item: ScanCard): void {
    this.ref.close();
    void this.router.navigate(['/h', item.hobby, 'items', item.id]);
  }
}

/** Buscar una carta por nombre y número: para decir cuál es {@code e} o, sin ella, para añadir otra. */
export function openCardSearch(
  dialog: MatDialog,
  api: Api,
  place: { hobby: string; section?: string },
  e: ScanEntry | null,
  add: (card: ScanCard) => Promise<boolean>,
): void {
  dialog.open<CardResult, CardResultData, CardResultAnswer>(CardResult, {
    width: '480px',
    maxWidth: '96vw',
    autoFocus: 'dialog',
    data: {
      items: e ? [...(e.card ? [e.card] : []), ...e.alternatives] : [],
      exactId: e?.sure ? (e.card?.id ?? null) : null,
      byHand: true,
      error: null,
      hobby: place.hobby,
      search: async (name, number) =>
        (
          await api.invoke(findItemsByText, {
            body: { ...place, text: name, footer: footerOf(number) },
          })
        ).items,
      add,
    },
  });
}
