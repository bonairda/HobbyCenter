import { SmallImage } from './small-image';
import { Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';
import { Api } from '../api/api';
import { listListPeople } from '../api/fn/lists-controller/list-list-people';
import { shareList } from '../api/fn/lists-controller/share-list';
import { unshareList } from '../api/fn/lists-controller/unshare-list';
import { listMyFriends } from '../api/fn/social-controller/list-my-friends';
import { searchPeople } from '../api/fn/social-controller/search-people';
import { ListPersonView } from '../api/models/list-person-view';
import { UserSummaryView } from '../api/models/user-summary-view';
import { problemKey } from '../core/errors/problem';
import { shareLink } from './files';

export interface SharedListData {
  id: string;
  name: string;
  /** Ruta de la lista en la web, para el enlace. */
  path: string;
  isPublic: boolean;
}

/**
 * Compartir una lista mía (ADR-141): elegir a quién (amigos o buscando) y si puede editarla, y
 * quitar el acceso. Si es pública, también el enlace.
 */
@Component({
  selector: 'hc-list-share-dialog',
  imports: [
    SmallImage,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('listShare.title', { name: data.name }) }}</h2>
      <mat-dialog-content class="content">
        <p class="muted">{{ t(data.isPublic ? 'listShare.public' : 'listShare.private') }}</p>
        @if (data.isPublic) {
          <button mat-stroked-button type="button" (click)="link()">
            <mat-icon>link</mat-icon>{{ t('listShare.link') }}
          </button>
        }
        <mat-form-field class="hc-search" subscriptSizing="dynamic">
          <mat-label>{{ t('listShare.find') }}</mat-label>
          <mat-icon matPrefix>person_search</mat-icon>
          <input
            matInput
            autocomplete="off"
            [value]="query()"
            (input)="find($any($event.target).value)"
          />
        </mat-form-field>
        @if (error(); as e) {
          <p class="error" role="alert">{{ t(e) }}</p>
        }
        <ul class="candidates">
          @for (u of candidates(); track u.username) {
            <li>
              <span class="who">
                @if (u.avatarUrl) {
                  <img [src]="u.avatarUrl | smallImage" alt="" />
                } @else {
                  <mat-icon class="avatar">person</mat-icon>
                }
                <span class="name"
                  >{{ u.displayName || u.username }}<small>{{ '@' + u.username }}</small></span
                >
              </span>
              <button
                mat-stroked-button
                type="button"
                [disabled]="busy()"
                (click)="set(u.username, false)"
                [attr.aria-label]="t('listShare.addPerson', { user: u.username })"
              >
                <mat-icon>person_add</mat-icon>{{ t('listShare.add') }}
              </button>
            </li>
          } @empty {
            @if (query().trim().length >= 2 && searched()) {
              <li class="muted">{{ t('friends.noResults') }}</li>
            }
          }
        </ul>

        <h3>{{ t('listShare.people') }}</h3>
        <ul class="people">
          @for (p of people(); track p.username) {
            <li>
              <span class="who">
                @if (p.avatarUrl) {
                  <img [src]="p.avatarUrl | smallImage" alt="" />
                } @else {
                  <mat-icon class="avatar">person</mat-icon>
                }
                <span class="name"
                  >{{ p.displayName || p.username }}<small>{{ '@' + p.username }}</small></span
                >
              </span>
              <span class="access">
                <mat-form-field subscriptSizing="dynamic">
                  <mat-select
                    [value]="p.canEdit"
                    [disabled]="busy()"
                    (selectionChange)="set(p.username, $event.value)"
                    [aria-label]="t('listShare.access', { user: p.username })"
                  >
                    <mat-option [value]="false">{{ t('listShare.canSee') }}</mat-option>
                    <mat-option [value]="true">{{ t('listShare.canEdit') }}</mat-option>
                  </mat-select>
                </mat-form-field>
                <button
                  mat-icon-button
                  type="button"
                  [disabled]="busy()"
                  (click)="remove(p.username)"
                  [attr.aria-label]="t('listShare.remove', { user: p.username })"
                >
                  <mat-icon>close</mat-icon>
                </button>
              </span>
            </li>
          } @empty {
            <li class="muted">{{ t('listShare.nobody') }}</li>
          }
        </ul>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-flat-button mat-dialog-close>{{ t('common.close') }}</button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      align-items: flex-start;
      gap: 12px;
    }
    .hc-search,
    ul {
      width: 100%;
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    li {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 4px 12px;
      padding: 6px 0;
    }
    h3 {
      font: var(--mat-sys-title-small);
      margin: 8px 0 0;
    }
    .who,
    .access {
      display: flex;
      align-items: center;
      gap: 10px;
      min-width: 0;
    }
    .access mat-form-field {
      width: 160px;
    }
    .name {
      display: flex;
      flex-direction: column;
      min-width: 0;
      overflow-wrap: anywhere;
    }
    img,
    .avatar {
      flex: none;
      width: 36px;
      height: 36px;
      border-radius: 50%;
      object-fit: cover;
    }
    .avatar {
      font-size: 36px;
    }
    small,
    .muted {
      color: var(--mat-sys-on-surface-variant);
      margin: 0;
    }
    .error {
      color: var(--mat-sys-error);
      margin: 0;
    }
  `,
})
export class ListShareDialog {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  protected readonly data = inject<SharedListData>(MAT_DIALOG_DATA);
  protected readonly people = signal<ListPersonView[]>([]);
  private readonly friends = signal<UserSummaryView[]>([]);
  private readonly results = signal<UserSummaryView[]>([]);
  protected readonly query = signal('');
  protected readonly searched = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  private timer: ReturnType<typeof setTimeout> | undefined;
  private seq = 0;

  constructor() {
    void this.api
      .invoke(listListPeople, { id: this.data.id })
      .then((p) => this.people.set(p))
      .catch((e) => this.error.set(problemKey(e)));
    void this.api
      .invoke(listMyFriends)
      .then((f) => this.friends.set(f.map((x) => x.user)))
      .catch(() => undefined);
  }

  /** Lo que se ha buscado; sin buscar, los amigos. Los que ya la tienen no salen. */
  protected candidates(): UserSummaryView[] {
    const has = new Set(this.people().map((p) => p.username));
    const from = this.query().trim().length >= 2 ? this.results() : this.friends();
    return from.filter((u) => !has.has(u.username)).slice(0, 6);
  }

  protected find(value: string): void {
    this.query.set(value);
    this.searched.set(false);
    this.error.set(null);
    clearTimeout(this.timer);
    const q = value.trim();
    const n = ++this.seq;
    if (q.length < 2) return;
    this.timer = setTimeout(() => {
      this.api
        .invoke(searchPeople, { q })
        .then((r) => {
          if (n !== this.seq) return;
          this.results.set(r.map((p) => p.user));
          this.searched.set(true);
        })
        .catch((e) => this.error.set(problemKey(e)));
    }, 250);
  }

  protected set(username: string, canEdit: boolean): void {
    void this.run(
      this.api.invoke(shareList, { id: this.data.id, username, body: { canEdit } }),
    ).then((ok) => {
      if (ok && this.query()) this.find('');
    });
  }

  protected remove(username: string): void {
    void this.run(this.api.invoke(unshareList, { id: this.data.id, username }));
  }

  private async run(request: Promise<ListPersonView[]>): Promise<boolean> {
    this.busy.set(true);
    this.error.set(null);
    try {
      this.people.set(await request);
      return true;
    } catch (e) {
      this.error.set(problemKey(e));
      // El desplegable vuelve a lo que hay guardado
      this.people.update((p) => p.map((x) => ({ ...x })));
      return false;
    } finally {
      this.busy.set(false);
    }
  }

  protected async link(): Promise<void> {
    const url = location.origin + this.data.path;
    try {
      if (await shareLink(this.data.name, url)) return;
      await navigator.clipboard.writeText(url);
      this.snack.open(this.transloco.translate('listShare.copied'), undefined, { duration: 3000 });
    } catch {
      // Sin permiso para copiar: nada que hacer
    }
  }
}

export function openListShare(dialog: MatDialog, data: SharedListData): Promise<unknown> {
  return firstValueFrom(
    dialog.open(ListShareDialog, { data, width: '520px', maxWidth: '96vw' }).afterClosed(),
  );
}
