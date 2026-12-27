import { SmallImage } from '../../shared/small-image';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { Router, RouterLink } from '@angular/router';
import { CdkDragDrop, DragDropModule, moveItemInArray } from '@angular/cdk/drag-drop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { copyList } from '../../api/fn/lists-controller/copy-list';
import { saveOthersList } from '../../api/fn/lists-controller/save-others-list';
import { unsaveOthersList } from '../../api/fn/lists-controller/unsave-others-list';
import { leaveSharedList } from '../../api/fn/lists-controller/leave-shared-list';
import { deleteList } from '../../api/fn/lists-controller/delete-list';
import { getList } from '../../api/fn/lists-controller/get-list';
import { removeListItem } from '../../api/fn/lists-controller/remove-list-item';
import { reorderList } from '../../api/fn/lists-controller/reorder-list';
import { updateList } from '../../api/fn/lists-controller/update-list';
import { ListDetailView } from '../../api/models/list-detail-view';
import { DonationView } from '../../api/models/donation-view';
import { listListDonations } from '../../api/fn/donations-controller/list-list-donations';
import { offerDonation } from '../../api/fn/donations-controller/offer-donation';
import { AuthService } from '../../core/auth/auth.service';
import { MyItems } from '../../core/collection/my-items.service';
import { ListAdd } from '../../shared/list-add';
import { ListDonations } from '../../shared/list-donations';
import { LanguageService } from '../../core/i18n/language.service';
import { problemKey } from '../../core/errors/problem';
import { ReportButton } from '../../shared/report-button';
import { Dialogs } from '../../shared/dialogs';
import { openListFill } from '../../shared/list-fill-dialog';
import { openListShare } from '../../shared/list-share-dialog';

/**
 * Lista (/lists/:id): pública para todos, o privada para su dueño y con quien la comparte (ADR-141).
 * Su dueño la edita y la comparte; con permiso, los demás también añaden, quitan y ordenan.
 */
import { EmptyState } from '../../shared/states';
import { QuickAdd } from '../../shared/quick-add';
import { ShareButton } from '../../shared/share-button';
import { Loading } from '../../shared/loading';
import { ItemFiltering } from '../../shared/item-filtering';
import { ListFilters } from '../../shared/list-filters';
@Component({
  selector: 'hc-list-detail',
  imports: [
    Loading,
    ListFilters,
    NgTemplateOutlet,
    SmallImage,
    QuickAdd,
    EmptyState,
    RouterLink,
    DragDropModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    ShareButton,
    TranslocoDirective,
    ReportButton,
    ListDonations,
    ListAdd,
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
              @if (l.shared) {
                <p class="shared">
                  <mat-icon>group</mat-icon
                  >{{ t(l.canEdit ? 'listShare.youCanEdit' : 'listShare.youCanSee') }}
                </p>
              }
              @if (l.description) {
                <p class="desc">{{ l.description }}</p>
              }
            </div>
            <div class="actions">
              @if (l.visibility !== 'PRIVATE') {
                <hc-share-button [title]="l.name" [path]="'/lists/' + l.id" />
              }
              @if (l.mine) {
                <button mat-flat-button (click)="share(l)">
                  <mat-icon>group_add</mat-icon>{{ t('listShare.share') }}
                </button>
                <button mat-stroked-button (click)="editing.set(true)">
                  <mat-icon>edit</mat-icon>{{ t('common.edit') }}
                </button>
              } @else {
                @if (l.shared) {
                  <!-- Ya está en «Compartidas conmigo» -->
                } @else if (l.saved) {
                  <button mat-stroked-button (click)="toggleSaved(l)" [disabled]="savingList()">
                    <mat-icon>bookmark_added</mat-icon>{{ t('lists.saved') }}
                  </button>
                } @else {
                  <button mat-flat-button (click)="toggleSaved(l)" [disabled]="savingList()">
                    <mat-icon>bookmark_add</mat-icon>{{ t('lists.save') }}
                  </button>
                }
                <button mat-stroked-button (click)="copy()" [disabled]="copying()">
                  <mat-icon>content_copy</mat-icon>{{ t('listShare.copy') }}
                </button>
                @if (l.shared) {
                  <button mat-button (click)="leave()">
                    <mat-icon>logout</mat-icon>{{ t('listShare.leave') }}
                  </button>
                }
                <hc-report-button targetType="LIST" [targetId]="l.id" />
              }
              @if (l.canEdit) {
                <button mat-stroked-button (click)="fill(l, 'bring')">
                  <mat-icon>playlist_add</mat-icon>{{ t('listFill.bring') }}
                </button>
              }
              @if (l.items.length) {
                <button mat-stroked-button (click)="fill(l, 'use')">
                  <mat-icon>playlist_add_check</mat-icon>{{ t('listFill.use') }}
                </button>
              }
            </div>
          </header>
        }

        <hc-list-donations [donations]="donations()" (changed)="loadDonations(l.id)" />

        @if (l.canEdit) {
          <hc-list-add [listId]="l.id" [hobby]="l.hobby" [has]="itemIds()" (added)="load(l.id)" />
        }
        @if (l.items.length === 0) {
          <hc-empty-state
            icon="playlist_add"
            [title]="t('lists.emptyOther')"
            [text]="l.canEdit ? t('lists.emptyMine') : undefined"
          />
        }
        <ng-template #entries>
          <ol
            class="entries"
            cdkDropList
            [cdkDropListDisabled]="!canSort()"
            (cdkDropListDropped)="drop($event)"
          >
            @for (e of filtering.shown(); track e.item.id) {
              <!-- Lo que se quita sale deslizándose (ADR-171) -->
              <li class="entry" cdkDrag animate.leave="hc-leave-row">
                @if (canSort()) {
                  <mat-icon class="handle" cdkDragHandle>drag_indicator</mat-icon>
                }
                @if (l.ranked) {
                  <span class="rank">{{ places().get(e.item.id) }}</span>
                }
                @if (e.item.coverUrl) {
                  <img [src]="e.item.coverUrl | smallImage" alt="" />
                }
                <div class="text">
                  <a [routerLink]="['/h', e.item.hobby, 'items', e.item.id]">{{ e.item.title }}</a>
                  <span class="meta">
                    {{ e.item.contentTypeName }}
                    @if (e.item.detail) {
                      · {{ e.item.detail }}
                    }
                    @if (e.addedBy && e.addedBy !== me()) {
                      · {{ t('lists.addedBy', { user: e.addedBy }) }}
                    }
                  </span>
                  @if (e.note) {
                    <span class="note">{{ e.note }}</span>
                  }
                </div>
                <hc-quick-add
                  [itemId]="e.item.id"
                  [hobby]="e.item.hobby"
                  [contentType]="e.item.contentType"
                  [title]="e.item.title"
                  [releaseDate]="e.item.releaseDate"
                />
                @if (canDonate(l, e.item.id)) {
                  <button mat-stroked-button (click)="donate(l, e.item.id, e.item.title)">
                    <mat-icon>volunteer_activism</mat-icon>{{ t('donations.give') }}
                  </button>
                }
                @if (l.canEdit) {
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
        </ng-template>
        @if (l.items.length > 1) {
          <hc-list-filters [state]="filtering">
            <ng-container [ngTemplateOutlet]="entries" />
          </hc-list-filters>
        } @else {
          <ng-container [ngTemplateOutlet]="entries" />
        }
      } @else {
        <hc-loading />
      }
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 12px;
      align-items: flex-start;
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
    .shared {
      display: flex;
      align-items: center;
      gap: 6px;
      margin: 0 0 8px;
      color: var(--mat-sys-primary);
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
    }
    .entry {
      display: flex;
      flex-wrap: wrap;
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
  private readonly auth = inject(AuthService);
  protected readonly me = computed(() => this.auth.me()?.username);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  private readonly language = inject(LanguageService);
  private readonly dialogs = inject(Dialogs);
  private readonly dialog = inject(MatDialog);
  private readonly myItems = inject(MyItems);

  readonly id = input.required<string>();
  protected readonly list = signal<ListDetailView | null>(null);
  protected readonly itemIds = computed(() => (this.list()?.items ?? []).map((e) => e.item.id));
  protected readonly filtering = new ItemFiltering(
    'list',
    computed(() => this.list()?.items ?? []),
  );
  /** Se ordena a mano viéndola entera y en su orden. */
  protected readonly canSort = computed(
    () => !!this.list()?.canEdit && !this.filtering.narrowed() && !this.filtering.sort(),
  );
  /** Su puesto en la lista, también al filtrar. */
  protected readonly places = computed(() => new Map(this.itemIds().map((id, i) => [id, i + 1])));
  protected readonly notFound = signal(false);
  protected readonly editing = signal(false);
  protected readonly copying = signal(false);
  protected readonly savingList = signal(false);

  constructor() {
    effect(() => {
      const id = this.id();
      this.language.current();
      untracked(() => this.load(id));
    });
  }

  protected load(id: string): void {
    this.notFound.set(false);
    this.api
      .invoke(getList, { id })
      .then((l) => {
        this.list.set(l);
        this.loadDonations(l.id);
      })
      .catch(() => this.notFound.set(true));
  }

  /** Donaciones a esta lista (ADR-168): todas si es mía, las mías si no. */
  protected readonly donations = signal<DonationView[]>([]);

  protected loadDonations(id: string): void {
    this.api
      .invoke(listListDonations, { id })
      .then((d) => this.donations.set(d))
      .catch(() => this.donations.set([]));
  }

  /** Puedo dar lo que tengo en mi colección, si no lo he ofrecido ya. */
  protected canDonate(l: ListDetailView, itemId: string): boolean {
    return (
      !l.mine &&
      this.myItems.collection().has(itemId) &&
      !this.donations().some((d) => d.mine && d.itemId === itemId && d.status === 'PENDING')
    );
  }

  protected async donate(l: ListDetailView, itemId: string, title: string): Promise<void> {
    const ok = await this.dialogs.confirm(
      this.transloco.translate('donations.giveConfirm', {
        title,
        owner: l.ownerDisplayName || '@' + l.ownerUsername,
      }),
      { title: this.transloco.translate('donations.give'), confirmKey: 'donations.give' },
    );
    if (!ok) return;
    try {
      await this.api.invoke(offerDonation, { id: l.id, body: { itemId } });
      this.snack.open(this.transloco.translate('donations.given'), undefined, { duration: 4000 });
      void this.myItems.reload();
      this.loadDonations(l.id);
    } catch (e) {
      this.error(e);
    }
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

  /** Traer aquí lo de otra lista, o llevar esta a otra (ADR-146). */
  protected async fill(l: ListDetailView, mode: 'use' | 'bring'): Promise<void> {
    const done = await openListFill(this.dialog, { id: l.id, name: l.name, mode });
    if (done && mode === 'bring') this.load(l.id);
  }

  protected share(l: ListDetailView): void {
    void openListShare(this.dialog, {
      id: l.id,
      name: l.name,
      path: '/lists/' + l.id,
      isPublic: l.visibility === 'PUBLIC',
    });
  }

  /** Guardar (o quitar) en Mis listas la lista de otra persona, sin copiarla (ADR-160). */
  protected toggleSaved(l: ListDetailView): void {
    this.savingList.set(true);
    const call = l.saved
      ? this.api.invoke(unsaveOthersList, { id: l.id })
      : this.api.invoke(saveOthersList, { id: l.id });
    call
      .then(() => {
        this.list.set({ ...l, saved: !l.saved });
        if (!l.saved) {
          this.snack.open(this.transloco.translate('lists.savedDone'), undefined, {
            duration: 4000,
          });
        }
      })
      .catch((e) => this.error(e))
      .finally(() => this.savingList.set(false));
  }

  /** Copia mía y privada de la lista de otra persona. */
  protected copy(): void {
    this.copying.set(true);
    this.api
      .invoke(copyList, { id: this.id() })
      .then((l) => {
        this.snack.open(this.transloco.translate('listShare.copyDone'), undefined, {
          duration: 4000,
        });
        return this.router.navigate(['/lists', l.id]);
      })
      .catch((e) => this.error(e))
      .finally(() => this.copying.set(false));
  }

  protected async leave(): Promise<void> {
    if (!(await this.dialogs.confirm(this.transloco.translate('listShare.leaveConfirm')))) return;
    this.api
      .invoke(leaveSharedList, { id: this.id() })
      .then(() => this.router.navigate(['/lists']))
      .catch((e) => this.error(e));
  }

  private error(e: unknown): void {
    this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 });
  }
}
