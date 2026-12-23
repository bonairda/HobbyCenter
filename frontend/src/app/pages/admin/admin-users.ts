import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { bulkUpdateUsers } from '../../api/fn/admin-user-controller/bulk-update-users';
import { searchUsers } from '../../api/fn/admin-user-controller/search-users';
import { AdminUserView } from '../../api/models/admin-user-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemCode } from '../../core/errors/problem';
import { Dialogs } from '../../shared/dialogs';
import { AdminAction, AdminColumn, AdminTable, allPages } from './admin-table';
import { bulkSummary } from './bulk-summary';

type Status = AdminUserView['status'];
const SIZE = 25;

/**
 * Personas (/admin/users?q=&status=&sort=&page=): búsqueda por email o usuario, orden por
 * columna, exportar y suspender o reactivar varias cuentas a la vez (ADR-088).
 */
@Component({
  selector: 'hc-admin-users',
  imports: [
    FormsModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
    AdminTable,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.users.title') }}</h1>
      @if (error(); as code) {
        <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
      }
      <div class="filters">
        <mat-form-field class="hc-search search" subscriptSizing="dynamic">
          <mat-label>{{ t('admin.users.search') }}</mat-label>
          <mat-icon matPrefix>search</mat-icon>
          <input
            matInput
            [ngModel]="q() ?? ''"
            (keyup.enter)="go({ q: $any($event.target).value || null })"
          />
        </mat-form-field>
        <mat-form-field subscriptSizing="dynamic">
          <mat-label>{{ t('admin.users.status') }}</mat-label>
          <mat-select [value]="status() ?? null" (selectionChange)="go({ status: $event.value })">
            <mat-option [value]="null">{{ t('admin.users.all') }}</mat-option>
            @for (s of statuses; track s) {
              <mat-option [value]="s">{{ t('status.' + s) }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <mat-checkbox
          [checked]="onlyStaffWithoutMfa()"
          (change)="go({ staffWithoutMfa: $event.checked ? 'true' : null })"
          >{{ t('admin.users.staffWithoutMfa') }}</mat-checkbox
        >
      </div>
      @if (onlyStaffWithoutMfa()) {
        <p class="hint">{{ t('admin.users.staffWithoutMfaHint') }}</p>
      }

      <hc-admin-table
        #table
        name="users"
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
    .filters {
      display: flex;
      gap: 12px;
      flex-wrap: wrap;
      align-items: center;
      margin-bottom: 8px;
    }
    .search {
      flex: 1;
      min-width: 220px;
    }
  `,
})
export class AdminUsers {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly dialogs = inject(Dialogs);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly canWrite = inject(AuthService).hasPermission('admin.user.write');

  /** Filtros, orden y página en la URL (p. ej. ?q= desde el buscador del panel). */
  readonly q = input<string | undefined>();
  readonly status = input<Status | undefined>();
  /** Solo el equipo que no puede entrar en el panel por no tener la verificación (ADR-093). */
  readonly staffWithoutMfa = input<string | undefined>();
  protected readonly onlyStaffWithoutMfa = computed(() => this.staffWithoutMfa() === 'true');
  readonly sort = input<string | undefined>();
  readonly page = input<string | undefined>();

  protected readonly size = SIZE;
  protected readonly statuses: Status[] = [
    'PENDING_VERIFICATION',
    'ACTIVE',
    'SUSPENDED',
    'DELETED',
  ];
  protected readonly rows = signal<AdminUserView[]>([]);
  protected readonly total = signal(0);
  protected readonly pageIndex = signal(0);
  protected readonly loading = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly columns: AdminColumn<AdminUserView>[] = [
    {
      key: 'username',
      label: 'admin.users.username',
      sortable: true,
      value: (u) => '@' + u.username,
      fixed: true,
    },
    { key: 'email', label: 'admin.users.email', sortable: true, value: (u) => u.email },
    {
      key: 'status',
      label: 'admin.users.status',
      sortable: true,
      value: (u) => u.status,
      kind: 'chip',
      chipLabel: 'status.',
    },
    { key: 'roles', label: 'admin.users.roles', value: (u) => [...u.roles].sort().join(', ') },
    {
      key: 'createdAt',
      label: 'admin.users.createdAt',
      sortable: true,
      value: (u) => u.createdAt,
      kind: 'date',
    },
    {
      key: 'lastLoginAt',
      label: 'admin.users.lastLogin',
      sortable: true,
      value: (u) => u.lastLoginAt,
      kind: 'date',
    },
    { key: 'id', label: 'admin.items.id', value: (u) => u.id, kind: 'mono' },
  ];
  protected readonly actions: AdminAction[] = this.canWrite
    ? [
        { key: 'SUSPEND', label: 'admin.users.bulk.suspend', icon: 'block', danger: true },
        { key: 'REACTIVATE', label: 'admin.users.bulk.reactivate', icon: 'check_circle' },
      ]
    : [];
  protected readonly rowName = (u: AdminUserView) => '@' + u.username;
  protected readonly fetchAll = () =>
    allPages((page) => this.api.invoke(searchUsers, { ...this.filters(), page, size: 100 }));

  constructor() {
    effect(() => {
      this.q();
      this.status();
      this.onlyStaffWithoutMfa();
      this.sort();
      const page = Number(this.page() ?? 0) || 0;
      untracked(() => void this.load(page));
    });
  }

  private filters() {
    return {
      q: this.q()?.trim() || undefined,
      status: this.status() ?? undefined,
      staffWithoutMfa: this.onlyStaffWithoutMfa() || undefined,
      sort: this.sort() || 'createdAt,desc',
    };
  }

  async load(page: number): Promise<void> {
    this.error.set(null);
    this.loading.set(true);
    try {
      const res = await this.api.invoke(searchUsers, { ...this.filters(), page, size: SIZE });
      this.rows.set(res.content ?? []);
      this.total.set(res.totalElements ?? 0);
      this.pageIndex.set(page);
    } catch (e) {
      this.rows.set([]);
      this.error.set(problemCode(e));
    } finally {
      this.loading.set(false);
    }
  }

  protected go(params: Record<string, string | number | null>): void {
    const reset = 'page' in params ? {} : { page: null };
    void this.router.navigate([], {
      queryParams: { ...reset, ...params },
      queryParamsHandling: 'merge',
    });
  }

  protected async bulk(action: string, rows: AdminUserView[]): Promise<void> {
    const ok = await this.dialogs.confirm(
      this.i18n.translate(
        action === 'SUSPEND'
          ? 'admin.users.bulk.suspendConfirm'
          : 'admin.users.bulk.reactivateConfirm',
        { count: rows.length },
      ),
      { danger: action === 'SUSPEND' },
    );
    if (!ok) return;
    this.busy.set(true);
    try {
      const results = await this.api.invoke(bulkUpdateUsers, {
        body: { ids: rows.map((r) => r.id), action: action as 'SUSPEND' | 'REACTIVATE' },
      });
      this.snack.open(bulkSummary(this.i18n, results), undefined, { duration: 5000 });
      await this.load(this.pageIndex());
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.busy.set(false);
    }
  }

  /** Abre la ficha de la persona (ADR-089). */
  open(user: AdminUserView): void {
    void this.router.navigate(['/admin/users', user.id]);
  }
}
