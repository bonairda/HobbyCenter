import { Component, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';
import { Api } from '../api/api';
import { addFromList } from '../api/fn/lists-controller/add-from-list';
import { createList } from '../api/fn/lists-controller/create-list';
import { listMyLists } from '../api/fn/lists-controller/list-my-lists';
import { listSharedLists } from '../api/fn/lists-controller/list-shared-lists';
import { ListSummaryView } from '../api/models/list-summary-view';
import { problemKey } from '../core/errors/problem';

export interface ListFillData {
  id: string;
  name: string;
  /** `use`: llevar esta lista a otra, nueva o mía. `bring`: traer a esta lo de otra. */
  mode: 'use' | 'bring';
}

/** Ruta de una lista: los sets propios se abren en su hobby. */
export function listRoute(l: ListSummaryView): string[] {
  return l.set && l.hobby ? ['/h', l.hobby, 'lists', 'list:' + l.id] : ['/lists', l.id];
}

const NEW = 'new';

/** Volcar una lista entera en otra, nueva o que ya existe (ADR-146). */
@Component({
  selector: 'hc-list-fill-dialog',
  imports: [
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{ t(use ? 'listFill.useTitle' : 'listFill.bringTitle', { name: data.name }) }}
      </h2>
      <mat-dialog-content class="content">
        <p class="muted">{{ t('listFill.lead') }}</p>
        @if (!use && loaded() && options().length === 0) {
          <p>{{ t('listFill.noLists') }}</p>
        } @else {
          <mat-form-field>
            <mat-label>{{ t(use ? 'listFill.where' : 'listFill.which') }}</mat-label>
            <mat-select
              [disabled]="!use && !loaded()"
              [value]="picked()"
              (selectionChange)="picked.set($event.value)"
            >
              @if (use) {
                <mat-option [value]="isNew">{{ t('listFill.newList') }}</mat-option>
              }
              @for (l of options(); track l.id) {
                <mat-option [value]="l.id">
                  {{ l.name }} · {{ t('lists.count', { count: l.itemCount }) }}
                </mat-option>
              }
            </mat-select>
          </mat-form-field>
        }
        @if (use && picked() === isNew) {
          <mat-form-field>
            <mat-label>{{ t('lists.newName') }}</mat-label>
            <input
              matInput
              maxlength="100"
              [value]="name()"
              (input)="name.set($any($event.target).value)"
            />
          </mat-form-field>
          <mat-checkbox [checked]="isPrivate()" (change)="isPrivate.set($event.checked)">{{
            t('lists.private')
          }}</mat-checkbox>
        }
        @if (error(); as e) {
          <p class="error" role="alert">{{ t(e) }}</p>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button mat-dialog-close>{{ t('common.cancel') }}</button>
        <button mat-flat-button type="button" [disabled]="!ready() || busy()" (click)="save()">
          <mat-icon>playlist_add</mat-icon
          >{{ t(use && picked() === isNew ? 'lists.create' : 'listFill.add') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
      margin: 0 0 16px;
    }
    .error {
      color: var(--mat-sys-error);
    }
  `,
})
export class ListFillDialog {
  protected readonly data = inject<ListFillData>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<ListFillDialog, boolean>);
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);

  protected readonly isNew = NEW;
  protected readonly use = this.data.mode === 'use';
  protected readonly options = signal<ListSummaryView[]>([]);
  protected readonly loaded = signal(false);
  protected readonly picked = signal<string | null>(this.use ? NEW : null);
  protected readonly name = signal(this.data.name);
  protected readonly isPrivate = signal(true);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly ready = computed(
    () => !!this.picked() && (this.picked() !== NEW || !!this.name().trim()),
  );

  constructor() {
    void this.load();
  }

  /** Donde puedo añadir, o de donde hay algo que traer. */
  private async load(): Promise<void> {
    const none = () => [] as ListSummaryView[];
    const [mine, shared] = await Promise.all([
      this.api.invoke(listMyLists, {}).catch(none),
      this.api.invoke(listSharedLists, {}).catch(none),
    ]);
    this.options.set(
      [...mine, ...shared].filter(
        (l) => l.id !== this.data.id && (this.use ? l.canEdit : l.itemCount > 0),
      ),
    );
    this.loaded.set(true);
  }

  protected async save(): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      const picked = this.picked()!;
      if (picked === NEW) {
        const created = await this.api.invoke(createList, {
          from: [this.data.id],
          body: {
            name: this.name().trim(),
            ranked: false,
            visibility: this.isPrivate() ? 'PRIVATE' : 'PUBLIC',
          },
        });
        this.done(created.itemCount, 0);
        await this.router.navigate(listRoute(created));
        return;
      }
      const [id, sourceId] = this.use ? [picked, this.data.id] : [this.data.id, picked];
      const r = await this.api.invoke(addFromList, { id, sourceId });
      this.done(r.added, r.skipped);
      if (this.use) await this.router.navigate(listRoute(this.options().find((l) => l.id === id)!));
    } catch (e) {
      this.error.set(problemKey(e));
    } finally {
      this.busy.set(false);
    }
  }

  private done(added: number, skipped: number): void {
    const text =
      this.transloco.translate('listFill.added', { count: added }) +
      (skipped ? ' ' + this.transloco.translate('listFill.skipped', { count: skipped }) : '');
    this.snack.open(text, undefined, { duration: 5000 });
    this.ref.close(true);
  }
}

/** True si se ha añadido algo (para volver a cargar la lista). */
export async function openListFill(dialog: MatDialog, data: ListFillData): Promise<boolean> {
  const ref = dialog.open<ListFillDialog, ListFillData, boolean>(ListFillDialog, {
    data,
    width: '480px',
    maxWidth: '95vw',
  });
  return (await firstValueFrom(ref.afterClosed())) === true;
}
