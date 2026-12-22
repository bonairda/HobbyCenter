import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationStart, Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';
import { CardScans, ScanCard, ScanEntry } from '../../shared/scan/card-scans.service';

export interface CardConfirmData {
  id: string;
  languages: { code: string; name: string }[];
  conditions: readonly NonNullable<ScanEntry['condition']>[];
  /** Buscarla por nombre y número. */
  byHand: (entry: ScanEntry) => void;
}

/**
 * La carta recién detectada, en medio de la pantalla (ADR-216): cuál es, su idioma y su estado.
 * Ya está en la colección; confirmarla la da por revisada. Cerrarla sin más la deja por revisar.
 */
@Component({
  selector: 'hc-card-confirm',
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatProgressSpinnerModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (entry(); as e) {
        <div class="top">
          <h2 mat-dialog-title>{{ t('scan.confirm.' + kind()) }}</h2>
          <button mat-icon-button mat-dialog-close [attr.aria-label]="t('scan.confirm.later')">
            <mat-icon>close</mat-icon>
          </button>
        </div>
        <mat-dialog-content>
          @if (e.card; as c) {
            <div class="card">
              @if (c.coverUrl) {
                <img [src]="c.coverUrl" alt="" />
              }
              <div aria-live="polite">
                <strong>{{ c.title }}</strong>
                <span>{{ c.detail }}</span>
                @if (e.copies > 1) {
                  <span>{{ t('scan.cards.copies', { count: e.copies }) }}</span>
                }
                @if (!e.sure) {
                  <span class="doubt">{{ t('scan.cards.reprint') }}</span>
                }
              </div>
            </div>
          }
          @if (kind() === 'unknown') {
            <p>{{ t('scan.popup.failedHint') }}</p>
          }
          @if (options().length > 1 || (options().length && !e.card)) {
            @if (e.card) {
              <p class="label">{{ t('scan.confirm.others') }}</p>
            }
            <div class="options" role="group" [attr.aria-label]="t('scan.confirm.others')">
              @for (c of options(); track c.id) {
                <button
                  type="button"
                  [class.on]="c.id === e.card?.id"
                  [attr.aria-pressed]="c.id === e.card?.id"
                  [disabled]="busy()"
                  (click)="choose(c)"
                >
                  @if (c.coverUrl) {
                    <img [src]="c.coverUrl" alt="" />
                  }
                  <span class="name">{{ c.title }}</span>
                  <small>{{ c.detail }}</small>
                </button>
              }
            </div>
          }
          @if (e.state === 'added') {
            <div class="fields">
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('cardLanguage.label') }}</mat-label>
                <mat-select
                  [value]="e.language"
                  (selectionChange)="scans.setLanguage(e.id, $event.value)"
                >
                  @for (l of data.languages; track l.code) {
                    <mat-option [value]="l.code">{{ l.name }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('itemActions.condition') }}</mat-label>
                <mat-select
                  [value]="e.condition"
                  (selectionChange)="scans.setCondition(e.id, $event.value)"
                >
                  @for (c of data.conditions; track c) {
                    <mat-option [value]="c">{{ t('itemActions.conditions.' + c) }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
            </div>
          }
          @if (e.error; as error) {
            <p class="doubt" role="alert">{{ t(error) }}</p>
          }
        </mat-dialog-content>
        <mat-dialog-actions>
          <button mat-button (click)="remove()" [disabled]="busy()">
            {{ t(e.state === 'added' ? 'scan.confirm.remove' : 'scan.cards.dismiss') }}
          </button>
          <button mat-button (click)="data.byHand(e)" [disabled]="busy()">
            <mat-icon>search</mat-icon>{{ t('scan.confirm.search') }}
          </button>
          @if (kind() === 'repeated') {
            <button mat-flat-button cdkFocusInitial (click)="another()" [disabled]="busy()">
              <mat-icon>plus_one</mat-icon>{{ t('scan.confirm.another') }}
            </button>
          } @else if (kind() !== 'unknown') {
            <button
              mat-flat-button
              cdkFocusInitial
              (click)="confirm()"
              [disabled]="busy() || e.state !== 'added'"
            >
              @if (busy() || e.state === 'reading') {
                <mat-spinner diameter="18" />
              } @else {
                <mat-icon>check</mat-icon>
              }
              {{ t('scan.confirm.ok') }}
            </button>
          }
        </mat-dialog-actions>
      }
    </ng-container>
  `,
  styles: `
    .top {
      display: flex;
      align-items: center;
      justify-content: space-between;
      padding-right: 8px;
    }
    .card {
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 8px;
      text-align: center;
      img {
        height: min(34vh, 280px);
        aspect-ratio: 63 / 88;
        object-fit: contain;
        border-radius: var(--hc-radius-sm);
      }
      div {
        display: flex;
        flex-direction: column;
        color: var(--mat-sys-on-surface-variant);
      }
      strong {
        color: var(--mat-sys-on-surface);
        font: var(--mat-sys-title-medium);
      }
    }
    .label {
      margin: 12px 0 4px;
    }
    .doubt {
      color: var(--mat-sys-tertiary);
    }
    .options {
      display: flex;
      gap: 8px;
      flex-wrap: wrap;
      max-height: 260px;
      overflow: hidden auto;
      padding: 4px 2px 8px;
      button {
        flex: none;
        width: 84px;
        display: flex;
        flex-direction: column;
        gap: 2px;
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
      img {
        width: 100%;
        aspect-ratio: 63 / 88;
        object-fit: contain;
      }
      .name,
      small {
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
        font: var(--mat-sys-label-small);
      }
      small {
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .fields {
      display: flex;
      gap: 8px;
      margin-top: 12px;
      mat-form-field {
        flex: 1 1 0;
        min-width: 0;
      }
    }
    mat-dialog-actions {
      gap: 4px;
      justify-content: space-between;
      button[mat-flat-button] {
        flex: 1 1 140px;
        height: 48px;
      }
    }
    mat-spinner {
      display: inline-block;
      margin-right: 8px;
    }
  `,
})
export class CardConfirm {
  protected readonly data = inject<CardConfirmData>(MAT_DIALOG_DATA);
  protected readonly scans = inject(CardScans);
  private readonly ref = inject<MatDialogRef<CardConfirm>>(MatDialogRef);

  protected readonly entry = computed(() =>
    this.scans.entries().find((e) => e.id === this.data.id),
  );
  protected readonly kind = computed(() => {
    const e = this.entry();
    if (e?.state === 'repeated' || e?.state === 'unknown') return e.state;
    return e?.card ? 'title' : 'choose';
  });
  /** Las posibles, siempre en el mismo orden aunque se elija otra. */
  protected readonly options = signal<ScanCard[]>([]);
  protected readonly busy = signal(false);

  constructor() {
    effect(() => {
      const e = this.entry();
      if (!e) return this.ref.close();
      const seen = [...(e.card ? [e.card] : []), ...e.alternatives];
      untracked(() =>
        this.options.update((all) => {
          const more = seen.filter((c) => !all.some((o) => o.id === c.id));
          return more.length ? [...all, ...more] : all;
        }),
      );
    });
    inject(Router)
      .events.pipe(takeUntilDestroyed())
      .subscribe((e) => {
        if (e instanceof NavigationStart) this.ref.close();
      });
  }

  protected choose(card: ScanCard): Promise<void> {
    if (card.id === this.entry()?.card?.id) return Promise.resolve();
    return this.wait(() => this.scans.choose(this.data.id, card));
  }

  protected confirm(): void {
    this.scans.confirm(this.data.id);
    this.ref.close();
  }

  protected async another(): Promise<void> {
    const e = this.entry();
    if (!e) return;
    await this.wait(() => this.scans.another(e));
    if (this.entry()?.state === 'added') this.confirm();
  }

  protected remove(): Promise<void> {
    return this.wait(() => this.scans.remove(this.data.id));
  }

  private async wait(what: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await what();
    } finally {
      this.busy.set(false);
    }
  }
}
