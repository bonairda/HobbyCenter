import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../../api/api';
import { bulkUpdateItems } from '../../../api/fn/admin-items-controller/bulk-update-items';
import { listAdminItems } from '../../../api/fn/admin-items-controller/list-admin-items';
import { listActiveHobbies } from '../../../api/fn/public-config-controller/list-active-hobbies';
import { HobbyView } from '../../../api/models/hobby-view';
import { ItemCardView } from '../../../api/models/item-card-view';
import { AuthService } from '../../../core/auth/auth.service';
import { problemCode } from '../../../core/errors/problem';
import { Dialogs } from '../../../shared/dialogs';
import { AdminAction, AdminColumn, AdminTable, allPages } from '../admin-table';
import { bulkSummary } from '../bulk-summary';

type Status = 'PENDING_REVIEW' | 'PUBLISHED' | 'REJECTED' | 'MERGED';
const SIZE = 25;

/**
 * Catálogo completo para administración (/admin/items?q=&hobby=&status=&sort=&page=): todos los
 * estados, con orden, columnas a elegir, exportar y acciones en bloque (ADR-088).
 */
@Component({
  selector: 'hc-admin-items',
  imports: [
    FormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
    AdminTable,
  ],
  template: `
    <ng-container *transloco="let t">
      <div class="head">
        <h1 class="page-title">{{ t('admin.items.title') }}</h1>
        @if (hobby()) {
          <button mat-flat-button (click)="create()">
            <mat-icon>add</mat-icon>{{ t('admin.items.new') }}
          </button>
        }
      </div>
      @if (error(); as code) {
        <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
      }
      <div class="filters">
        <mat-form-field class="hc-search search" subscriptSizing="dynamic">
          <mat-label>{{ t('catalog.search') }}</mat-label>
          <mat-icon matPrefix>search</mat-icon>
          <input
            matInput
            [ngModel]="q() ?? ''"
            (keyup.enter)="go({ q: $any($event.target).value || null })"
          />
        </mat-form-field>
        <mat-form-field subscriptSizing="dynamic">
          <mat-label>{{ t('admin.items.hobby') }}</mat-label>
          <mat-select [value]="hobby() ?? null" (selectionChange)="go({ hobby: $event.value })">
            <mat-option [value]="null">{{ t('admin.users.all') }}</mat-option>
            @for (h of hobbies(); track h.slug) {
              <mat-option [value]="h.slug">{{ h.name }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <mat-form-field subscriptSizing="dynamic">
          <mat-label>{{ t('admin.users.status') }}</mat-label>
          <mat-select [value]="status() ?? null" (selectionChange)="go({ status: $event.value })">
            <mat-option [value]="null">{{ t('admin.users.all') }}</mat-option>
            @for (s of statuses; track s) {
              <mat-option [value]="s">{{ t('items.status.' + s) }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
      </div>

      <hc-admin-table
        #table
        name="items"
        [columns]="columns"
        [rows]="rows()"
        [total]="total()"
        [page]="pageIndex()"
        [size]="size"
        [sort]="sort() ?? 'createdAt,desc'"
        [loading]="loading()"
        [busy]="busy()"
        [actions]="actions"
        [clickable]="true"
        [rowName]="rowName"
        [fetchAll]="fetchAll"
        (pageChange)="go({ page: $event || null })"
        (sortChange)="go({ sort: $event })"
        (rowClick)="open($event)"
        (action)="bulk($event.key, $event.rows); table.clear()"
      />
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 12px;
    }
    .filters {
      display: flex;
      gap: 12px;
      flex-wrap: wrap;
      margin-bottom: 8px;
    }
    .search {
      flex: 1;
      min-width: 220px;
    }
  `,
})
export class AdminItems {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly dialogs = inject(Dialogs);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly canModerate = inject(AuthService).hasPermission('content.item.moderate');

  readonly q = input<string | undefined>();
  readonly hobby = input<string | undefined>();
  readonly status = input<Status | undefined>();
  readonly sort = input<string | undefined>();
  readonly page = input<string | undefined>();

  protected readonly size = SIZE;
  protected readonly statuses: Status[] = ['PENDING_REVIEW', 'PUBLISHED', 'REJECTED', 'MERGED'];
  protected readonly hobbies = signal<HobbyView[]>([]);
  protected readonly rows = signal<ItemCardView[]>([]);
  protected readonly total = signal(0);
  protected readonly pageIndex = signal(0);
  protected readonly loading = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly columns: AdminColumn<ItemCardView>[] = [
    { key: 'title', label: 'itemForm.title', sortable: true, value: (i) => i.title, fixed: true },
    { key: 'hobby', label: 'admin.items.hobby', value: (i) => i.hobby },
    { key: 'type', label: 'itemForm.type', value: (i) => i.contentTypeName },
    {
      key: 'status',
      label: 'admin.users.status',
      value: (i) => i.status,
      kind: 'chip',
      chipLabel: 'items.status.',
    },
    { key: 'releaseDate', label: 'admin.items.releaseDate', value: (i) => i.releaseDate },
    { key: 'rating', label: 'admin.items.rating', value: (i) => i.ratingAvg ?? null },
    {
      key: 'createdAt',
      label: 'admin.users.createdAt',
      sortable: true,
      value: (i) => i.createdAt,
      kind: 'date',
    },
    { key: 'id', label: 'admin.items.id', value: (i) => i.id, kind: 'mono' },
  ];
  protected readonly actions: AdminAction[] = this.canModerate
    ? [
        { key: 'PUBLISH', label: 'admin.items.bulk.publish', icon: 'check' },
        { key: 'REJECT', label: 'admin.items.bulk.reject', icon: 'block' },
        { key: 'HIDE', label: 'admin.items.bulk.hide', icon: 'visibility_off', danger: true },
      ]
    : [];
  protected readonly rowName = (i: ItemCardView) => i.title;
  protected readonly fetchAll = () =>
    allPages((page) => this.api.invoke(listAdminItems, { ...this.filters(), page, size: 100 }));

  constructor() {
    this.api
      .invoke(listActiveHobbies)
      .then((h) => this.hobbies.set(h))
      .catch(() => this.hobbies.set([]));
    effect(() => {
      this.q();
      this.hobby();
      this.status();
      this.sort();
      const page = Number(this.page() ?? 0) || 0;
      untracked(() => this.load(page));
    });
  }

  private filters() {
    return {
      q: this.q()?.trim() || undefined,
      hobby: this.hobby() || undefined,
      status: this.status() ? [this.status()!] : undefined,
      sort: this.sort() || 'createdAt,desc',
    };
  }

  private load(page: number): void {
    this.error.set(null);
    this.loading.set(true);
    this.api
      .invoke(listAdminItems, { ...this.filters(), page, size: SIZE })
      .then((p) => {
        this.rows.set(p.content);
        this.total.set(p.totalElements);
        this.pageIndex.set(p.page);
      })
      .catch((e) => this.error.set(problemCode(e)))
      .finally(() => this.loading.set(false));
  }

  protected go(params: Record<string, string | number | null>): void {
    const reset = 'page' in params ? {} : { page: null };
    void this.router.navigate([], {
      queryParams: { ...reset, ...params },
      queryParamsHandling: 'merge',
    });
  }

  protected async bulk(action: string, rows: ItemCardView[]): Promise<void> {
    let reason: string | undefined;
    if (action === 'PUBLISH') {
      const ok = await this.dialogs.confirm(
        this.i18n.translate('admin.items.bulk.publishConfirm', { count: rows.length }),
      );
      if (!ok) return;
    } else {
      const value = await this.dialogs.prompt({
        title: this.i18n.translate(
          action === 'HIDE' ? 'admin.items.bulk.hideConfirm' : 'admin.items.bulk.rejectConfirm',
          { count: rows.length },
        ),
        label: this.i18n.translate('moderation.reason'),
        maxLength: 500,
      });
      if (value === null) return;
      reason = value.trim() || undefined;
    }
    this.busy.set(true);
    try {
      const results = await this.api.invoke(bulkUpdateItems, {
        body: {
          ids: rows.map((r) => r.id),
          action: action as 'PUBLISH' | 'REJECT' | 'HIDE',
          reason,
        },
      });
      this.snack.open(bulkSummary(this.i18n, results), undefined, { duration: 5000 });
      this.load(this.pageIndex());
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.busy.set(false);
    }
  }

  protected open(item: ItemCardView): void {
    void this.router.navigate(['/h', item.hobby, 'items', item.id]);
  }

  protected create(): void {
    void this.router.navigate(['/h', this.hobby(), 'items', 'new']);
  }
}
