import { keepOnBack, keepSignals } from '../../core/navigation/back.service';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listSupportTickets } from '../../api/fn/support-controller/list-support-tickets';
import { AdminSupportTicketRow } from '../../api/models/admin-support-ticket-row';
import { problemKey } from '../../core/errors/problem';
import { EmptyState } from '../../shared/states';
import { SUPPORT_KINDS, SupportCard, SupportKind } from '../support/support-bits';

/** Cola de ideas, errores y ayuda (/admin/support, ADR-122): lo que espera al equipo, primero. */
@Component({
  selector: 'hc-admin-support',
  imports: [
    FormsModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    TranslocoDirective,
    EmptyState,
    SupportCard,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('support.title') }}</h1>
      <form class="bar" (ngSubmit)="reload()">
        <mat-button-toggle-group
          name="closed"
          [value]="closed()"
          (change)="closed.set($event.value); reload()"
          [attr.aria-label]="t('support.show')"
          hideSingleSelectionIndicator
        >
          <mat-button-toggle [value]="false">{{ t('support.admin.open') }}</mat-button-toggle>
          <mat-button-toggle [value]="true">{{ t('support.admin.closed') }}</mat-button-toggle>
        </mat-button-toggle-group>
        <mat-form-field subscriptSizing="dynamic">
          <mat-label>{{ t('support.kind') }}</mat-label>
          <mat-select name="kind" [value]="kind()" (selectionChange)="filter($event.value)">
            <mat-option value="">{{ t('support.admin.all') }}</mat-option>
            @for (k of kinds; track k) {
              <mat-option [value]="k">{{ t('support.kinds.' + k) }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <mat-form-field subscriptSizing="dynamic" class="q">
          <mat-label>{{ t('support.admin.search') }}</mat-label>
          <input matInput type="search" name="q" [(ngModel)]="q" (search)="q || reload()" />
        </mat-form-field>
      </form>
      @if (rows(); as list) {
        <ul>
          @for (r of list; track r.ticket.id) {
            <li>
              <hc-support-card [ticket]="r.ticket" [author]="r.author" base="/admin/support">
                @if (r.ticket.votes) {
                  <span>{{ t('support.vote', { count: r.ticket.votes }) }}</span>
                }
                @if (r.awaitingStaff) {
                  <strong class="awaiting">{{ t('support.admin.awaiting') }}</strong>
                }
              </hc-support-card>
            </li>
          } @empty {
            <li>
              <hc-empty-state
                icon="support_agent"
                [title]="t('support.admin.empty')"
                [text]="t('support.admin.emptyText')"
              />
            </li>
          }
        </ul>
        @if (hasMore()) {
          <button mat-stroked-button type="button" (click)="more()">
            {{ t('support.more') }}
          </button>
        }
      } @else {
        <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
      }
    </ng-container>
  `,
  styles: `
    .bar {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 12px;
      margin-bottom: 16px;
    }
    .q {
      flex: 1 1 200px;
    }
    ul {
      list-style: none;
      margin: 0 0 16px;
      padding: 0;
      display: flex;
      flex-direction: column;
      gap: 12px;
    }
    .awaiting {
      color: var(--mat-sys-error);
    }
  `,
})
export class AdminSupport implements OnInit {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly kinds = SUPPORT_KINDS;
  protected readonly closed = signal(false);
  protected readonly kind = signal<SupportKind | ''>('');
  protected readonly rows = signal<AdminSupportTicketRow[] | null>(null);
  protected readonly hasMore = signal(false);
  protected q = '';
  private page = 0;

  constructor() {
    keepSignals('admin.support', { closed: this.closed, kind: this.kind });
    keepOnBack(
      'admin.support.q',
      () => this.q,
      (q) => (this.q = q),
    );
  }

  ngOnInit(): void {
    this.reload();
  }

  protected filter(kind: SupportKind | ''): void {
    this.kind.set(kind);
    this.reload();
  }

  protected reload(): void {
    this.rows.set(null);
    this.page = 0;
    void this.load();
  }

  protected more(): void {
    this.page++;
    void this.load();
  }

  private async load(): Promise<void> {
    const page = this.page;
    try {
      const result = await this.api.invoke(listSupportTickets, {
        closed: this.closed(),
        kind: this.kind() || undefined,
        q: this.q.trim() || undefined,
        page,
      });
      this.rows.update((list) => [...(page ? (list ?? []) : []), ...result.content]);
      this.hasMore.set(page + 1 < result.totalPages);
    } catch (e) {
      this.rows.update((list) => list ?? []);
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    }
  }
}
