import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { searchUsers } from '../../api/fn/admin-user-controller/search-users';
import { AdminUserView } from '../../api/models/admin-user-view';
import { LanguageService } from '../../core/i18n/language.service';
import { AdminUserDialog } from './admin-user-dialog';
import { problemCode } from '../../core/errors/problem';

type Status = AdminUserView['status'];

@Component({
  selector: 'hc-admin-users',
  imports: [
    DatePipe,
    FormsModule,
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatPaginatorModule,
    MatSelectModule,
    MatTableModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.users.title') }}</h1>
      @if (error(); as code) {
        <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
      }
      <div class="filters">
        <mat-form-field class="hc-search search">
          <mat-label>{{ t('admin.users.search') }}</mat-label>
          <mat-icon matPrefix>search</mat-icon>
          <input matInput [(ngModel)]="query" (keyup.enter)="load(0)" />
        </mat-form-field>
        <mat-form-field>
          <mat-label>{{ t('admin.users.status') }}</mat-label>
          <mat-select [(ngModel)]="status" (selectionChange)="load(0)">
            <mat-option [value]="null">{{ t('admin.users.all') }}</mat-option>
            @for (s of statuses; track s) {
              <mat-option [value]="s">{{ t('status.' + s) }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
      </div>

      <div class="table-wrap">
        <table mat-table [dataSource]="rows()">
          <ng-container matColumnDef="username">
            <th mat-header-cell *matHeaderCellDef>{{ t('auth.fields.username') }}</th>
            <td mat-cell *matCellDef="let u">&#64;{{ u.username }}</td>
          </ng-container>
          <ng-container matColumnDef="email">
            <th mat-header-cell *matHeaderCellDef>{{ t('auth.fields.email') }}</th>
            <td mat-cell *matCellDef="let u">{{ u.email }}</td>
          </ng-container>
          <ng-container matColumnDef="status">
            <th mat-header-cell *matHeaderCellDef>{{ t('admin.users.status') }}</th>
            <td mat-cell *matCellDef="let u">
              <span class="status" [class]="u.status">{{ t('status.' + u.status) }}</span>
            </td>
          </ng-container>
          <ng-container matColumnDef="roles">
            <th mat-header-cell *matHeaderCellDef>{{ t('admin.users.roles') }}</th>
            <td mat-cell *matCellDef="let u">{{ u.roles.join(', ') }}</td>
          </ng-container>
          <ng-container matColumnDef="createdAt">
            <th mat-header-cell *matHeaderCellDef>{{ t('admin.users.createdAt') }}</th>
            <td mat-cell *matCellDef="let u">
              {{ u.createdAt | date: 'short' : undefined : language.current() }}
            </td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr mat-row *matRowDef="let u; columns: columns" class="clickable" (click)="open(u)"></tr>
          <tr class="mat-mdc-row" *matNoDataRow>
            <td class="mat-mdc-cell empty" [attr.colspan]="columns.length">
              {{ t('admin.users.empty') }}
            </td>
          </tr>
        </table>
      </div>
      <mat-paginator
        [length]="total()"
        [pageIndex]="page()"
        [pageSize]="size"
        [hidePageSize]="true"
        (page)="onPage($event)"
      />
    </ng-container>
  `,
  styles: `
    .filters {
      display: flex;
      gap: 12px;
      flex-wrap: wrap;
    }
    .search {
      flex: 1;
      min-width: 220px;
    }
    .table-wrap {
      overflow-x: auto;
    }
    .clickable {
      cursor: pointer;
    }
    .clickable:hover {
      background: var(--mat-sys-surface-container-high);
    }
    .empty {
      padding: 24px;
      color: var(--mat-sys-on-surface-variant);
    }
    .status {
      padding: 2px 8px;
      border-radius: 8px;
      font: var(--mat-sys-label-medium);
      background: var(--mat-sys-surface-container-highest);
      &.ACTIVE {
        background: var(--mat-sys-primary-container);
        color: var(--mat-sys-on-primary-container);
      }
      &.SUSPENDED,
      &.DELETED {
        background: var(--mat-sys-error-container);
        color: var(--mat-sys-on-error-container);
      }
    }
  `,
})
export class AdminUsers {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  protected readonly language = inject(LanguageService);

  protected readonly columns = ['username', 'email', 'status', 'roles', 'createdAt'];
  protected readonly statuses: Status[] = [
    'PENDING_VERIFICATION',
    'ACTIVE',
    'SUSPENDED',
    'DELETED',
  ];
  protected readonly size = 20;
  protected query = '';
  protected status: Status | null = null;
  protected readonly rows = signal<AdminUserView[]>([]);
  protected readonly total = signal(0);
  protected readonly page = signal(0);
  protected readonly error = signal<string | null>(null);

  /** Búsqueda inicial desde la URL (?q=, p. ej. desde el buscador del panel). */
  readonly q = input<string | undefined>();

  constructor() {
    effect(() => {
      const q = this.q();
      untracked(() => {
        this.query = q ?? '';
        void this.load(0);
      });
    });
  }

  async load(page: number): Promise<void> {
    this.error.set(null);
    try {
      const res = await this.api.invoke(searchUsers, {
        q: this.query || undefined,
        status: this.status ?? undefined,
        page,
        size: this.size,
      });
      this.rows.set(res.content ?? []);
      this.total.set(res.totalElements ?? 0);
      this.page.set(page);
    } catch (e) {
      this.rows.set([]);
      this.error.set(problemCode(e));
    }
  }

  onPage(event: PageEvent): void {
    void this.load(event.pageIndex);
  }

  open(user: AdminUserView): void {
    this.dialog
      .open(AdminUserDialog, { data: user, width: '640px', maxWidth: '95vw' })
      .afterClosed()
      .subscribe((changed) => changed && this.load(this.page()));
  }
}
