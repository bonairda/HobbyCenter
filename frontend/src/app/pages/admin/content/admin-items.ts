import { Component, inject, OnInit, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../../api/api';
import { listActiveHobbies } from '../../../api/fn/public-config-controller/list-active-hobbies';
import { listAdminItems } from '../../../api/fn/admin-items-controller/list-admin-items';
import { HobbyView } from '../../../api/models/hobby-view';
import { ItemCardView } from '../../../api/models/item-card-view';
import { LanguageService } from '../../../core/i18n/language.service';
import { problemCode } from '../../../core/errors/problem';

type Status = 'PENDING_REVIEW' | 'PUBLISHED' | 'REJECTED' | 'MERGED';

/** Catálogo completo para administración (/admin/items): todos los estados. */
@Component({
  selector: 'hc-admin-items',
  imports: [
    DatePipe,
    FormsModule,
    MatButtonModule,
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
      <div class="head">
        <h1 class="page-title">{{ t('admin.items.title') }}</h1>
        @if (hobby) {
          <button mat-flat-button (click)="create()">
            <mat-icon>add</mat-icon>{{ t('admin.items.new') }}
          </button>
        }
      </div>
      @if (error(); as code) {
        <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
      }
      <div class="filters">
        <mat-form-field class="hc-search search">
          <mat-label>{{ t('catalog.search') }}</mat-label>
          <mat-icon matPrefix>search</mat-icon>
          <input matInput [(ngModel)]="query" (keyup.enter)="load(0)" />
        </mat-form-field>
        <mat-form-field>
          <mat-label>{{ t('admin.items.hobby') }}</mat-label>
          <mat-select [(ngModel)]="hobby" (selectionChange)="load(0)">
            <mat-option [value]="null">{{ t('admin.users.all') }}</mat-option>
            @for (h of hobbies(); track h.slug) {
              <mat-option [value]="h.slug">{{ h.name }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <mat-form-field>
          <mat-label>{{ t('admin.users.status') }}</mat-label>
          <mat-select [(ngModel)]="status" (selectionChange)="load(0)">
            <mat-option [value]="null">{{ t('admin.users.all') }}</mat-option>
            @for (s of statuses; track s) {
              <mat-option [value]="s">{{ t('items.status.' + s) }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
      </div>

      <div class="table-wrap">
        <table mat-table [dataSource]="rows()">
          <ng-container matColumnDef="title">
            <th mat-header-cell *matHeaderCellDef>{{ t('itemForm.title') }}</th>
            <td mat-cell *matCellDef="let i">{{ i.title }}</td>
          </ng-container>
          <ng-container matColumnDef="type">
            <th mat-header-cell *matHeaderCellDef>{{ t('itemForm.type') }}</th>
            <td mat-cell *matCellDef="let i">{{ i.hobby }} · {{ i.contentTypeName }}</td>
          </ng-container>
          <ng-container matColumnDef="status">
            <th mat-header-cell *matHeaderCellDef>{{ t('admin.users.status') }}</th>
            <td mat-cell *matCellDef="let i">
              <span class="status" [class]="i.status">{{ t('items.status.' + i.status) }}</span>
            </td>
          </ng-container>
          <ng-container matColumnDef="createdAt">
            <th mat-header-cell *matHeaderCellDef>{{ t('admin.users.createdAt') }}</th>
            <td mat-cell *matCellDef="let i">
              {{ i.createdAt | date: 'short' : undefined : language.current() }}
            </td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr mat-row *matRowDef="let i; columns: columns" class="clickable" (click)="open(i)"></tr>
          <tr class="mat-mdc-row" *matNoDataRow>
            <td class="mat-mdc-cell empty" [attr.colspan]="columns.length">
              {{ t('catalog.empty') }}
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
      &.PUBLISHED {
        background: var(--mat-sys-primary-container);
        color: var(--mat-sys-on-primary-container);
      }
      &.REJECTED {
        background: var(--mat-sys-error-container);
        color: var(--mat-sys-on-error-container);
      }
    }
  `,
})
export class AdminItems implements OnInit {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  protected readonly language = inject(LanguageService);

  protected readonly columns = ['title', 'type', 'status', 'createdAt'];
  protected readonly statuses: Status[] = ['PENDING_REVIEW', 'PUBLISHED', 'REJECTED', 'MERGED'];
  protected readonly size = 20;
  protected query = '';
  protected hobby: string | null = null;
  protected status: Status | null = null;
  protected readonly hobbies = signal<HobbyView[]>([]);
  protected readonly rows = signal<ItemCardView[]>([]);
  protected readonly total = signal(0);
  protected readonly page = signal(0);
  protected readonly error = signal<string | null>(null);

  ngOnInit(): void {
    this.api.invoke(listActiveHobbies).then((h) => this.hobbies.set(h));
    this.load(0);
  }

  protected load(page: number): void {
    this.error.set(null);
    this.api
      .invoke(listAdminItems, {
        q: this.query.trim() || undefined,
        hobby: this.hobby ?? undefined,
        status: this.status ? [this.status] : undefined,
        page,
        size: this.size,
      })
      .then((p) => {
        this.rows.set(p.content);
        this.total.set(p.totalElements);
        this.page.set(p.page);
      })
      .catch((e) => this.error.set(problemCode(e)));
  }

  protected onPage(e: PageEvent): void {
    this.load(e.pageIndex);
  }

  protected open(item: ItemCardView): void {
    this.router.navigate(['/h', item.hobby, 'items', item.id]);
  }

  protected create(): void {
    this.router.navigate(['/h', this.hobby, 'items', 'new']);
  }
}
