import {
  Component,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { editSetItems } from '../../api/fn/sets-controller/edit-set-items';
import { listRemovedSetItems } from '../../api/fn/sets-controller/list-removed-set-items';
import { CollectionItemRef } from '../../api/models/collection-item-ref';
import { SetMemberView } from '../../api/models/set-member-view';
import { SetSummaryView } from '../../api/models/set-summary-view';
import { problemKey } from '../../core/errors/problem';
import { PickCard } from './pick-card';
import { openSetAdd } from './set-add-dialog';
import { memberNumber } from './set-card';

/**
 * El equipo cambia una expansión o una serie del catálogo (ADR-379): añade lo que la fuente no trae
 * (las promos), quita lo que sobra y devuelve lo quitado.
 */
@Component({
  selector: 'hc-set-editor',
  imports: [MatButtonModule, MatIconModule, PickCard, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <section class="bar" [attr.aria-label]="t('sets.edit.title')">
        <strong>{{ t('sets.edit.count', { count: members().length }) }}</strong>
        <button mat-flat-button type="button" [disabled]="busy()" (click)="add()">
          <mat-icon>add</mat-icon>{{ t('sets.edit.add') }}
        </button>
        <button mat-stroked-button type="button" (click)="closed.emit()">
          {{ t('sets.edit.done') }}
        </button>
      </section>
      <ul class="grid" role="list">
        @for (m of members(); track m.item.id; let i = $index) {
          <li>
            <hc-pick-card
              [item]="m.item"
              [number]="number(m, i)"
              [mark]="m.added ? t('sets.edit.added') : ''"
            />
            <button
              mat-icon-button
              type="button"
              class="drop"
              [disabled]="busy()"
              [attr.aria-label]="t('sets.removeCardNamed', { title: m.item.title })"
              (click)="change([m.item.id], false)"
            >
              <mat-icon>close</mat-icon>
            </button>
          </li>
        }
      </ul>
      @if (removed().length) {
        <h2>{{ t('sets.edit.removed') }}</h2>
        <ul class="grid gone" role="list">
          @for (r of removed(); track r.id) {
            <li>
              <hc-pick-card [item]="r" [number]="r.detail ?? null" />
              <button
                mat-stroked-button
                type="button"
                [disabled]="busy()"
                [attr.aria-label]="t('sets.edit.putBackNamed', { title: r.title })"
                (click)="change([r.id], true)"
              >
                <mat-icon>undo</mat-icon>{{ t('sets.edit.putBack') }}
              </button>
            </li>
          }
        </ul>
      }
    </ng-container>
  `,
  styles: `
    .bar {
      position: sticky;
      top: 8px;
      z-index: 2;
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 12px;
      margin-bottom: 16px;
      padding: 10px 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      strong {
        flex: 1;
        white-space: nowrap;
      }
    }
    h2 {
      margin: 24px 0 8px;
      font: var(--mat-sys-title-medium);
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(104px, 1fr));
      gap: 14px 10px;
      margin: 0;
      padding: 0;
      list-style: none;
    }
    li {
      position: relative;
      min-width: 0;
    }
    .gone hc-pick-card {
      opacity: 0.6;
    }
    .gone button {
      width: 100%;
      margin-top: 4px;
    }
    .drop {
      position: absolute;
      top: 2px;
      right: 2px;
      background: color-mix(in srgb, var(--mat-sys-surface) 85%, transparent);
    }
  `,
})
export class SetEditor {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);

  readonly set = input.required<SetSummaryView>();
  readonly hobby = input.required<string>();
  readonly members = input.required<SetMemberView[]>();
  /** Hay que volver a pedir la lista. */
  readonly changed = output<void>();
  readonly closed = output<void>();

  protected readonly removed = signal<CollectionItemRef[]>([]);
  protected readonly busy = signal(false);
  private readonly key = computed(() => this.set().key);

  constructor() {
    effect(() => {
      this.key();
      untracked(() => void this.loadRemoved());
    });
  }

  protected number(m: SetMemberView, index: number): string {
    return memberNumber(m, index);
  }

  protected async add(): Promise<void> {
    const set = this.set();
    const ids = await openSetAdd(this.dialog, {
      hobby: this.hobby(),
      name: set.name,
      key: set.key,
      cards: set.kind === 'CARD',
      have: new Set(this.members().map((m) => m.item.id)),
    });
    if (ids.length) await this.change(ids, true);
  }

  protected async change(itemIds: string[], included: boolean): Promise<void> {
    this.busy.set(true);
    try {
      await this.api.invoke(editSetItems, { key: this.key(), body: { itemIds, included } });
      this.changed.emit();
      await this.loadRemoved();
      this.say(included ? 'sets.edit.addedToast' : 'sets.edit.removedToast', itemIds.length);
    } catch (e) {
      this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 });
    } finally {
      this.busy.set(false);
    }
  }

  private async loadRemoved(): Promise<void> {
    this.removed.set(
      await this.api.invoke(listRemovedSetItems, { key: this.key() }).catch(() => []),
    );
  }

  private say(key: string, count: number): void {
    this.snack.open(this.transloco.translate(key, { count }), undefined, { duration: 3000 });
  }
}
