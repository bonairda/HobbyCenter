import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { CdkDragDrop, DragDropModule, moveItemInArray } from '@angular/cdk/drag-drop';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { deleteList } from '../../api/fn/lists-controller/delete-list';
import { getList } from '../../api/fn/lists-controller/get-list';
import { removeListItem } from '../../api/fn/lists-controller/remove-list-item';
import { reorderList } from '../../api/fn/lists-controller/reorder-list';
import { updateList } from '../../api/fn/lists-controller/update-list';
import { ListDetailView } from '../../api/models/list-detail-view';
import { LanguageService } from '../../core/i18n/language.service';
import { problemKey } from '../../core/errors/problem';
import { ReportButton } from '../../shared/report-button';
import { Dialogs } from '../../shared/dialogs';

/** Lista (/lists/:id): pública para todos; su dueño la edita, reordena y vacía. */
import { EmptyState } from '../../shared/states';
@Component({
  selector: 'hc-list-detail',
  imports: [
    EmptyState,
    RouterLink,
    DragDropModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
    ReportButton,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (notFound()) {
        <h1>{{ t('notFound.title') }}</h1>
        <p>{{ t('notFound.text') }}</p>
      } @else if (list(); as l) {
        @if (editing()) {
          <form
            class="edit"
            (submit)="
              $event.preventDefault(); save(name.value, desc.value, priv.checked, ranked.checked)
            "
          >
            <mat-form-field>
              <mat-label>{{ t('lists.name') }}</mat-label>
              <input #name matInput maxlength="100" [value]="l.name" required />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('lists.description') }}</mat-label>
              <textarea #desc matInput rows="2" maxlength="1000">{{
                l.description ?? ''
              }}</textarea>
            </mat-form-field>
            <mat-checkbox #priv [checked]="l.visibility === 'PRIVATE'">{{
              t('lists.private')
            }}</mat-checkbox>
            <mat-checkbox #ranked [checked]="l.ranked">{{ t('lists.rankedHelp') }}</mat-checkbox>
            <div class="buttons">
              <button mat-flat-button type="submit">{{ t('common.save') }}</button>
              <button mat-button type="button" (click)="editing.set(false)">
                {{ t('common.cancel') }}
              </button>
              <button mat-button type="button" class="danger" (click)="remove()">
                <mat-icon>delete</mat-icon>{{ t('lists.delete') }}
              </button>
            </div>
          </form>
        } @else {
          <header class="head">
            <div>
              <h1 class="page-title">
                @if (l.visibility === 'PRIVATE') {
                  <mat-icon>lock</mat-icon>
                }
                {{ l.name }}
              </h1>
              <p class="by">
                {{ t('lists.by') }}
                <a [routerLink]="['/u', l.ownerUsername]">{{
                  l.ownerDisplayName || '@' + l.ownerUsername
                }}</a>
              </p>
              @if (l.description) {
                <p class="desc">{{ l.description }}</p>
              }
            </div>
            @if (l.mine) {
              <button mat-stroked-button (click)="editing.set(true)">
                <mat-icon>edit</mat-icon>{{ t('common.edit') }}
              </button>
            } @else {
              <hc-report-button targetType="LIST" [targetId]="l.id" />
            }
          </header>
        }

        @if (l.items.length === 0) {
          <hc-empty-state
            icon="playlist_add"
            [title]="t('lists.emptyOther')"
            [text]="l.mine ? t('lists.emptyMine') : undefined"
          />
        }
        <ol
          class="entries"
          cdkDropList
          [cdkDropListDisabled]="!l.mine"
          (cdkDropListDropped)="drop($event)"
        >
          @for (e of l.items; track e.item.id; let i = $index) {
            <li class="entry" cdkDrag>
              @if (l.mine) {
                <mat-icon class="handle" cdkDragHandle>drag_indicator</mat-icon>
              }
              @if (l.ranked) {
                <span class="rank">{{ i + 1 }}</span>
              }
              @if (e.item.coverUrl) {
                <img [src]="e.item.coverUrl" alt="" />
              }
              <div class="text">
                <a [routerLink]="['/h', e.item.hobby, 'items', e.item.id]">{{ e.item.title }}</a>
                <span class="meta">{{ e.item.contentTypeName }}</span>
                @if (e.note) {
                  <span class="note">{{ e.note }}</span>
                }
              </div>
              @if (l.mine) {
                <button
                  mat-icon-button
                  (click)="removeItem(e.item.id)"
                  [attr.aria-label]="t('common.delete')"
                >
                  <mat-icon>close</mat-icon>
                </button>
              }
            </li>
          }
        </ol>
      }
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      justify-content: space-between;
      gap: 12px;
      align-items: flex-start;
    }
    .page-title {
      display: flex;
      align-items: center;
      gap: 8px;
    }
    .by,
    .desc {
      color: var(--mat-sys-on-surface-variant);
      margin: -8px 0 8px;
    }
    .desc {
      margin-top: 4px;
      white-space: pre-line;
    }
    .edit {
      display: flex;
      flex-direction: column;
      max-width: 560px;
      margin-bottom: 16px;
    }
    .buttons {
      display: flex;
      gap: 8px;
      margin-top: 8px;
    }
    .danger {
      color: var(--mat-sys-error);
      margin-left: auto;
    }
    .entries {
      list-style: none;
      padding: 0;
      margin: 16px 0;
      max-width: 720px;
    }
    .entry {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 8px;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      background: var(--mat-sys-surface);
      img {
        width: 40px;
        height: 52px;
        object-fit: contain;
        border-radius: var(--hc-radius-sm);
      }
    }
    .handle {
      cursor: grab;
      color: var(--mat-sys-on-surface-variant);
    }
    .rank {
      font: var(--mat-sys-title-large);
      width: 32px;
      text-align: center;
      color: var(--mat-sys-primary);
    }
    .text {
      flex: 1;
      display: flex;
      flex-direction: column;
      a {
        font: var(--mat-sys-title-small);
        color: inherit;
      }
    }
    .meta,
    .note {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .note {
      font-style: italic;
    }
    .cdk-drag-placeholder {
      opacity: 0.3;
    }
  `,
})
export class ListDetail {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  private readonly language = inject(LanguageService);
  private readonly dialogs = inject(Dialogs);

  readonly id = input.required<string>();
  protected readonly list = signal<ListDetailView | null>(null);
  protected readonly notFound = signal(false);
  protected readonly editing = signal(false);

  constructor() {
    effect(() => {
      const id = this.id();
      this.language.current();
      untracked(() => this.load(id));
    });
  }

  private load(id: string): void {
    this.notFound.set(false);
    this.api
      .invoke(getList, { id })
      .then((l) => this.list.set(l))
      .catch(() => this.notFound.set(true));
  }

  protected drop(event: CdkDragDrop<unknown>): void {
    const l = this.list();
    if (!l || event.previousIndex === event.currentIndex) return;
    const items = [...l.items];
    moveItemInArray(items, event.previousIndex, event.currentIndex);
    this.list.set({ ...l, items });
    this.api
      .invoke(reorderList, { id: l.id, body: { itemIds: items.map((e) => e.item.id) } })
      .catch((e) => {
        this.list.set(l);
        this.error(e);
      });
  }

  protected removeItem(itemId: string): void {
    this.api
      .invoke(removeListItem, { id: this.id(), itemId })
      .then(() => this.load(this.id()))
      .catch((e) => this.error(e));
  }

  protected save(name: string, description: string, isPrivate: boolean, ranked: boolean): void {
    this.api
      .invoke(updateList, {
        id: this.id(),
        body: {
          name,
          description,
          ranked,
          visibility: isPrivate ? 'PRIVATE' : 'PUBLIC',
          hobby: this.list()?.hobby ?? undefined,
        },
      })
      .then(() => {
        this.editing.set(false);
        this.load(this.id());
      })
      .catch((e) => this.error(e));
  }

  protected async remove(): Promise<void> {
    if (
      !(await this.dialogs.confirm(this.transloco.translate('lists.deleteConfirm'), {
        danger: true,
      }))
    )
      return;
    this.api
      .invoke(deleteList, { id: this.id() })
      .then(() => this.router.navigate(['/lists']))
      .catch((e) => this.error(e));
  }

  private error(e: unknown): void {
    this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 });
  }
}
