import { Component, computed, inject, signal } from '@angular/core';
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
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';
import { Api } from '../../api/api';
import { searchItems } from '../../api/fn/items-controller/search-items';
import { exploreSets } from '../../api/fn/sets-controller/explore-sets';
import { getSet } from '../../api/fn/sets-controller/get-set';
import { SetSummaryView } from '../../api/models/set-summary-view';
import { problemKey } from '../../core/errors/problem';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { Loading } from '../../shared/loading';
import { PickCard } from './pick-card';
import { memberNumber, pickNumbers } from './set-card';

export interface SetAddData {
  hobby: string;
  name: string;
  /** La expansión a la que se añade. */
  key: string;
  /** Si es de cartas, se puede añadir otra expansión entera o parte de ella. */
  cards: boolean;
  have: Set<string>;
}

interface Option {
  id: string;
  title: string;
  hobby: string;
  coverUrl?: string;
  number: string | null;
}

const WAIT_MS = 250;

/**
 * Añadir a una expansión o a una serie del catálogo (ADR-379): se busca por nombre o número, o se abre
 * otra expansión (las promos tienen la suya) y se marcan varias, por números o todas. Lo elegido se
 * conserva entre búsquedas. Devuelve los ids.
 */
@Component({
  selector: 'hc-set-add-dialog',
  imports: [
    Loading,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    PickCard,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('sets.edit.addTo', { name: data.name }) }}</h2>
      <mat-dialog-content class="content">
        <mat-form-field subscriptSizing="dynamic">
          <mat-label>{{ t(data.cards ? 'sets.edit.find' : 'sets.edit.findItem') }}</mat-label>
          <mat-icon matPrefix>search</mat-icon>
          <input
            matInput
            type="search"
            #q
            [value]="query()"
            (input)="search(q.value)"
            cdkFocusInitial
          />
        </mat-form-field>

        @if (sets().length && !open()) {
          <div class="sets" role="group" [attr.aria-label]="t('sets.edit.expansions')">
            @for (s of sets(); track s.key) {
              <button mat-stroked-button type="button" (click)="openSet(s)">
                <mat-icon>style</mat-icon>{{ s.name }} · {{ s.total }}
              </button>
            }
          </div>
        }
        @if (open(); as s) {
          <div class="opened">
            <button
              mat-icon-button
              type="button"
              [attr.aria-label]="t('item.back')"
              (click)="search(query())"
            >
              <mat-icon>arrow_back</mat-icon>
            </button>
            <strong>{{ s.name }}</strong>
            <button mat-button type="button" (click)="pickAll()">
              {{ t(allPicked() ? 'sets.edit.none' : 'sets.edit.all') }}
            </button>
            <form (submit)="$event.preventDefault(); byNumbers(nums.value); nums.value = ''">
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('sets.byNumbers') }}</mat-label>
                <input #nums matInput placeholder="1-20, 35" />
                <button
                  mat-icon-button
                  matSuffix
                  type="submit"
                  [attr.aria-label]="t('sets.byNumbers')"
                >
                  <mat-icon>done_all</mat-icon>
                </button>
              </mat-form-field>
            </form>
          </div>
        }

        @if (busy()) {
          <hc-loading />
        } @else if (error(); as e) {
          <p class="error" role="alert">{{ t(e) }}</p>
        } @else {
          <ul class="grid" role="list">
            @for (o of options(); track o.id) {
              <li>
                <button
                  type="button"
                  class="pick"
                  [disabled]="data.have.has(o.id)"
                  [attr.aria-pressed]="picked().has(o.id)"
                  (click)="toggle(o.id)"
                >
                  <hc-pick-card
                    [item]="o"
                    [number]="o.number"
                    [mark]="data.have.has(o.id) ? t('sets.edit.already') : ''"
                    [picked]="picked().has(o.id)"
                  />
                </button>
              </li>
            } @empty {
              @if (query().length > 1) {
                <li class="muted">{{ t('sets.edit.nothing') }}</li>
              }
            }
          </ul>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button mat-dialog-close>{{ t('common.cancel') }}</button>
        <button
          mat-flat-button
          type="button"
          [disabled]="!picked().size"
          (click)="ref.close([...picked()])"
        >
          {{ t(picked().size ? 'sets.edit.addCount' : 'sets.edit.add', { count: picked().size }) }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      gap: 12px;
      height: 70vh;
      padding-top: 8px;
    }
    mat-form-field {
      width: 100%;
    }
    .sets,
    .opened {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;
      strong {
        flex: 1;
        min-width: 0;
        overflow-wrap: anywhere;
      }
      form {
        flex: 1 1 200px;
      }
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(96px, 1fr));
      gap: 10px;
      margin: 0;
      padding: 0;
      list-style: none;
    }
    .muted {
      grid-column: 1 / -1;
      color: var(--mat-sys-on-surface-variant);
    }
    .error {
      color: var(--mat-sys-error);
    }
    .pick {
      width: 100%;
      padding: 4px;
      border: 2px solid transparent;
      border-radius: var(--hc-radius);
      background: none;
      color: inherit;
      font: inherit;
      cursor: pointer;
      &[aria-pressed='true'] {
        border-color: var(--mat-sys-primary);
      }
      &:hover:not(:disabled) {
        background: var(--mat-sys-surface-container-high);
      }
      &:focus-visible {
        outline: 2px solid var(--mat-sys-primary);
      }
      &:disabled {
        opacity: 0.5;
        cursor: default;
      }
    }
  `,
})
export class SetAddDialog {
  protected readonly data = inject<SetAddData>(MAT_DIALOG_DATA);
  protected readonly ref = inject(MatDialogRef<SetAddDialog, string[]>);
  private readonly api = inject(Api);
  private readonly section = inject(HobbySections).current(this.data.hobby);

  protected readonly query = signal('');
  protected readonly sets = signal<SetSummaryView[]>([]);
  protected readonly open = signal<SetSummaryView | null>(null);
  protected readonly options = signal<Option[]>([]);
  protected readonly picked = signal<ReadonlySet<string>>(new Set());
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  private readonly free = computed(() =>
    this.options()
      .map((o) => o.id)
      .filter((id) => !this.data.have.has(id)),
  );
  protected readonly allPicked = computed(
    () => this.free().length > 0 && this.free().every((id) => this.picked().has(id)),
  );
  private timer?: ReturnType<typeof setTimeout>;
  private asked = 0;

  protected search(text: string): void {
    this.query.set(text.trim());
    this.open.set(null);
    clearTimeout(this.timer);
    const q = this.query();
    if (q.length < 2) {
      this.asked++;
      this.sets.set([]);
      this.options.set([]);
      this.busy.set(false);
      return;
    }
    this.timer = setTimeout(
      () =>
        void this.ask(async () => {
          const { hobby } = this.data;
          const section = this.section;
          const [items, sets] = await Promise.all([
            this.api.invoke(searchItems, {
              hobby,
              q,
              type: section?.contentType,
              attr: section ? [`${section.attribute}:${section.code}`] : undefined,
              size: 48,
            }),
            this.data.cards
              ? this.api.invoke(exploreSets, { hobby, q, group: section?.code, size: 7 })
              : null,
          ]);
          return () => {
            this.sets.set((sets?.content ?? []).filter((s) => s.key !== this.data.key));
            // Primero lo que se puede añadir
            const have = (id: string) => Number(this.data.have.has(id));
            this.options.set(
              items.content
                .map((i) => ({ ...i, number: i.detail ?? null }))
                .sort((a, b) => have(a.id) - have(b.id)),
            );
          };
        }),
      WAIT_MS,
    );
  }

  protected openSet(s: SetSummaryView): void {
    void this.ask(async () => {
      const set = await this.api.invoke(getSet, { hobby: this.data.hobby, key: s.key });
      return () => {
        this.open.set(s);
        this.options.set(set.members.map((m, i) => ({ ...m.item, number: memberNumber(m, i) })));
      };
    });
  }

  private async ask(load: () => Promise<() => void>): Promise<void> {
    const asked = ++this.asked;
    this.busy.set(true);
    this.error.set(null);
    try {
      const show = await load();
      if (asked === this.asked) show();
    } catch (e) {
      if (asked === this.asked) this.error.set(problemKey(e));
    } finally {
      if (asked === this.asked) this.busy.set(false);
    }
  }

  protected toggle(id: string): void {
    this.picked.update((p) => {
      const next = new Set(p);
      if (!next.delete(id)) next.add(id);
      return next;
    });
  }

  protected pickAll(): void {
    const all = this.allPicked();
    this.picked.update((p) => {
      const next = new Set(p);
      for (const id of this.free()) {
        if (all) next.delete(id);
        else next.add(id);
      }
      return next;
    });
  }

  protected byNumbers(text: string): void {
    const wanted = pickNumbers(
      text,
      this.options().map((o) => o.number ?? ''),
    );
    this.picked.update((p) => {
      const next = new Set(p);
      for (const o of this.options()) {
        if (o.number && wanted.has(o.number) && !this.data.have.has(o.id)) next.add(o.id);
      }
      return next;
    });
  }
}

export async function openSetAdd(dialog: MatDialog, data: SetAddData): Promise<string[]> {
  const ref = dialog.open<SetAddDialog, SetAddData, string[]>(SetAddDialog, {
    data,
    width: '760px',
    maxWidth: '95vw',
  });
  return (await firstValueFrom(ref.afterClosed())) ?? [];
}
