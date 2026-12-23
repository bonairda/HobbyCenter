import { keepOnBack, keepSignals } from '../../core/navigation/back.service';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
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
import { listMySupportTickets } from '../../api/fn/support-controller/list-my-support-tickets';
import { listSupportIdeas } from '../../api/fn/support-controller/list-support-ideas';
import { unvoteSupportIdea } from '../../api/fn/support-controller/unvote-support-idea';
import { voteSupportIdea } from '../../api/fn/support-controller/vote-support-idea';
import { SupportTicketRow } from '../../api/models/support-ticket-row';
import { problemKey } from '../../core/errors/problem';
import { EmptyState } from '../../shared/states';
import { SupportCard } from './support-bits';

type Tab = 'ideas' | 'mine';

/**
 * Ayuda y sugerencias (/support, ADR-122): las ideas de la gente, con votos, y las solicitudes
 * propias con su estado.
 */
@Component({
  selector: 'hc-support-home',
  imports: [
    FormsModule,
    RouterLink,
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
      <p class="lead">{{ t('support.lead') }}</p>
      <div class="new">
        <a mat-flat-button routerLink="/support/new" [queryParams]="{ kind: 'FEATURE' }">
          <mat-icon>lightbulb</mat-icon>{{ t('support.newIdea') }}
        </a>
        <a mat-stroked-button routerLink="/support/new" [queryParams]="{ kind: 'BUG' }">
          <mat-icon>bug_report</mat-icon>{{ t('support.newBug') }}
        </a>
        <a mat-stroked-button routerLink="/support/new" [queryParams]="{ kind: 'HELP' }">
          <mat-icon>help</mat-icon>{{ t('support.newHelp') }}
        </a>
        <a mat-stroked-button routerLink="/contact">
          <mat-icon>mail</mat-icon>{{ t('contact.title') }}
        </a>
      </div>

      <div class="bar">
        <mat-button-toggle-group
          [value]="current()"
          (change)="go($event.value)"
          [attr.aria-label]="t('support.show')"
          hideSingleSelectionIndicator
        >
          <mat-button-toggle value="ideas">{{ t('support.ideas') }}</mat-button-toggle>
          <mat-button-toggle value="mine">{{ t('support.mine') }}</mat-button-toggle>
        </mat-button-toggle-group>
        @if (current() === 'ideas') {
          <form (ngSubmit)="reload()">
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('support.search') }}</mat-label>
              <input matInput type="search" name="q" [(ngModel)]="q" (search)="q || reload()" />
              <mat-icon matSuffix aria-hidden="true">search</mat-icon>
            </mat-form-field>
          </form>
          <mat-form-field subscriptSizing="dynamic" class="sort">
            <mat-label>{{ t('support.sort') }}</mat-label>
            <mat-select [value]="sort()" (selectionChange)="sort.set($event.value); reload()">
              <mat-option value="VOTES">{{ t('support.sorts.VOTES') }}</mat-option>
              <mat-option value="NEWEST">{{ t('support.sorts.NEWEST') }}</mat-option>
            </mat-select>
          </mat-form-field>
        }
      </div>

      @if (rows(); as list) {
        <ul class="list">
          @for (r of list; track r.id) {
            <li>
              <hc-support-card
                [ticket]="r"
                [votable]="current() === 'ideas'"
                (vote)="vote(r, $event)"
              />
            </li>
          } @empty {
            <li>
              <hc-empty-state
                [icon]="current() === 'ideas' ? 'lightbulb' : 'support_agent'"
                [title]="t('support.empty.' + current())"
                [text]="t('support.emptyText.' + current())"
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
    :host {
      display: block;
      max-width: 860px;
    }
    .lead {
      color: var(--mat-sys-on-surface-variant);
    }
    .new,
    .bar {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 12px;
      margin-bottom: 20px;
    }
    .bar form {
      flex: 1 1 200px;
      mat-form-field {
        width: 100%;
      }
    }
    .sort {
      width: 170px;
    }
    .list {
      list-style: none;
      margin: 0 0 16px;
      padding: 0;
      display: flex;
      flex-direction: column;
      gap: 12px;
    }
  `,
})
export class SupportHome {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);

  /** ?tab=mine */
  readonly tab = input<string | undefined>();
  protected readonly current = signal<Tab>('ideas');
  protected readonly sort = signal<'VOTES' | 'NEWEST'>('VOTES');
  protected readonly rows = signal<SupportTicketRow[] | null>(null);
  protected readonly hasMore = signal(false);
  protected q = '';
  private page = 0;

  constructor() {
    keepSignals('support', { sort: this.sort });
    keepOnBack(
      'support.q',
      () => this.q,
      (q) => (this.q = q),
    );
    effect(() => {
      const tab = this.tab() === 'mine' ? 'mine' : 'ideas';
      untracked(() => {
        this.current.set(tab);
        this.reload();
      });
    });
  }

  protected go(tab: Tab): void {
    void this.router.navigate([], { queryParams: { tab: tab === 'mine' ? tab : null } });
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

  protected async vote(row: SupportTicketRow, on: boolean): Promise<void> {
    try {
      await this.api.invoke(on ? voteSupportIdea : unvoteSupportIdea, { id: row.id });
      this.rows.update(
        (list) =>
          list?.map((r) =>
            r.id === row.id ? { ...r, voted: on, votes: r.votes + (on ? 1 : -1) } : r,
          ) ?? null,
      );
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    }
  }

  private async load(): Promise<void> {
    const tab = this.current();
    const page = this.page;
    try {
      const result =
        tab === 'mine'
          ? await this.api.invoke(listMySupportTickets, { page })
          : await this.api.invoke(listSupportIdeas, {
              page,
              q: this.q.trim() || undefined,
              sort: this.sort(),
            });
      // Se cambió de pestaña o de búsqueda mientras llegaba
      if (tab !== this.current() || page !== this.page) return;
      this.rows.update((list) => [...(page ? (list ?? []) : []), ...result.content]);
      this.hasMore.set(page + 1 < result.totalPages);
    } catch (e) {
      this.rows.update((list) => list ?? []);
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    }
  }
}
