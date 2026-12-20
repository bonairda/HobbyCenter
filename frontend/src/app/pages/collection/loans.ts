import { KeepTab } from '../../shared/back-link';
import { Component, computed, inject, input, linkedSignal, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTabsModule } from '@angular/material/tabs';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { HobbyChips, hobbyFilter, tallyBy } from '../../shared/hobby-filter';
import { Api } from '../../api/api';
import { deleteLoan } from '../../api/fn/trades-controller/delete-loan';
import { listMyLoans } from '../../api/fn/trades-controller/list-my-loans';
import { returnLoan } from '../../api/fn/trades-controller/return-loan';
import { LoanView } from '../../api/models/loan-view';
import { LoansView } from '../../api/models/loans-view';
import { problemKey } from '../../core/errors/problem';
import { Dialogs } from '../../shared/dialogs';
import { LanguageService } from '../../core/i18n/language.service';
import { borrowerOf, overdue } from '../../shared/loans';
import { EmptyState, SkeletonGrid } from '../../shared/states';

/**
 * Préstamos (/loans, ADR-104): lo que he prestado (lo que sigue fuera, y lo devuelto en el último
 * año) y lo que me han prestado otras personas de HobbyCenter. Se presta desde la ficha del item.
 */
@Component({
  selector: 'hc-loans',
  imports: [
    HobbyChips,
    KeepTab,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatTabsModule,
    TranslocoDirective,
    EmptyState,
    SkeletonGrid,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('loans.pageTitle') }}</h1>
      <p class="lead">{{ t('loans.lead') }}</p>
      @if (here(); as l) {
        <hc-hobby-chips [filter]="filter" />
        <mat-tab-group hcKeepTab mat-stretch-tabs="false" [(selectedIndex)]="open">
          <mat-tab [label]="t('loans.lentTab', { count: out(l.lent) })">
            @for (x of l.lent; track x.id) {
              <article class="loan" [class.done]="x.returnedOn" [class.late]="isLate(x)">
                <div class="body">
                  <a [routerLink]="['/h', x.item?.hobby, 'items', x.item?.id]">{{
                    x.item?.title
                  }}</a>
                  <span class="meta">
                    {{ t('loans.lentTo', { who: who(x), since: day(x.lentOn) }) }}
                    @if (x.dueOn) {
                      · {{ t('loans.until', { day: day(x.dueOn) }) }}
                    }
                    @if (x.returnedOn) {
                      · {{ t('loans.returnedOn', { day: day(x.returnedOn) }) }}
                    } @else if (isLate(x)) {
                      · <strong>{{ t('loans.late') }}</strong>
                    }
                  </span>
                  @if (x.notes) {
                    <p class="notes">{{ x.notes }}</p>
                  }
                </div>
                @if (!x.returnedOn) {
                  <button mat-stroked-button type="button" (click)="back(x)">
                    <mat-icon>assignment_return</mat-icon>{{ t('loans.returned') }}
                  </button>
                }
                <button
                  mat-icon-button
                  type="button"
                  (click)="remove(x, true)"
                  [attr.aria-label]="t('loans.delete', { title: x.item?.title })"
                >
                  <mat-icon>delete</mat-icon>
                </button>
              </article>
            } @empty {
              <hc-empty-state
                icon="handshake"
                [title]="t('loans.emptyLent')"
                [text]="t('loans.emptyLentText')"
              >
                <a mat-flat-button routerLink="/explore">{{ t('loans.explore') }}</a>
              </hc-empty-state>
            }
          </mat-tab>
          <mat-tab [label]="t('loans.borrowedTab', { count: l.borrowed.length })">
            @for (x of l.borrowed; track x.id) {
              <article class="loan" [class.late]="isLate(x)">
                <div class="body">
                  <a [routerLink]="['/h', x.item?.hobby, 'items', x.item?.id]">{{
                    x.item?.title
                  }}</a>
                  <span class="meta">
                    {{
                      t('loans.borrowedFrom', {
                        who: x.owner.displayName || '@' + x.owner.username,
                        since: day(x.lentOn),
                      })
                    }}
                    @if (x.dueOn) {
                      · {{ t('loans.until', { day: day(x.dueOn) }) }}
                    }
                  </span>
                </div>
                <button mat-stroked-button type="button" (click)="back(x)">
                  <mat-icon>assignment_return</mat-icon>{{ t('loans.gaveBack') }}
                </button>
                <button
                  mat-icon-button
                  type="button"
                  (click)="remove(x, false)"
                  [attr.aria-label]="t('loans.hide', { title: x.item?.title })"
                >
                  <mat-icon>visibility_off</mat-icon>
                </button>
              </article>
            } @empty {
              <hc-empty-state icon="inventory" [title]="t('loans.emptyBorrowed')" />
            }
          </mat-tab>
        </mat-tab-group>
      } @else {
        <hc-skeleton-grid [count]="3" layout="list" />
      }
    </ng-container>
  `,
  styles: `
    .lead {
      color: var(--mat-sys-on-surface-variant);
      margin: -8px 0 16px;
    }
    .loan {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 12px;
      padding: 12px 4px;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .loan.done {
      opacity: 0.7;
    }
    .loan.late .meta {
      color: var(--mat-sys-error);
    }
    .body {
      flex: 1 1 240px;
      min-width: 0;
    }
    .meta {
      display: block;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .notes {
      margin: 4px 0 0;
    }
  `,
})
export class Loans {
  private readonly api = inject(Api);
  private readonly dialogs = inject(Dialogs);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly loans = signal<LoansView | null>(null);
  private readonly hobbyOf = (l: LoanView) => l.item?.hobby;
  /** Los de un hobby cada vez (ADR-192). */
  protected readonly filter = hobbyFilter({
    remember: 'mine',
    counts: computed(() => {
      const all = this.loans();
      return all && tallyBy([...all.lent, ...all.borrowed], this.hobbyOf);
    }),
    general: 'if-any',
  });
  protected readonly here = computed<LoansView | null>(() => {
    const all = this.loans();
    return (
      all && {
        lent: this.filter.only(all.lent, this.hobbyOf),
        borrowed: this.filter.only(all.borrowed, this.hobbyOf),
      }
    );
  });
  protected readonly who = borrowerOf;
  /** ?tab=borrowed: la que pide un aviso. */
  readonly tab = input<string>();
  /** Sin pedir ninguna: si solo me han prestado a mí, se abre esa. */
  protected readonly open = linkedSignal<number>(() => {
    if (this.tab()) return this.tab() === 'borrowed' ? 1 : 0;
    const l = this.here();
    return l && !l.lent.length && l.borrowed.length ? 1 : 0;
  });
  private readonly language = inject(LanguageService);

  protected day(iso: string): string {
    return new Date(iso + 'T00:00:00').toLocaleDateString(this.language.current(), {
      dateStyle: 'medium',
    });
  }

  constructor() {
    void this.load();
  }

  protected out(list: LoanView[]): number {
    return list.filter((l) => !l.returnedOn).length;
  }

  protected isLate(l: LoanView): boolean {
    return overdue(l);
  }

  protected async back(l: LoanView): Promise<void> {
    try {
      await this.api.invoke(returnLoan, { id: l.id });
      await this.load();
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    }
  }

  protected async remove(l: LoanView, mine: boolean): Promise<void> {
    const ok = await this.dialogs.confirm(
      this.i18n.translate(mine ? 'loans.confirmDelete' : 'loans.confirmHide', {
        title: l.item?.title ?? '',
      }),
      { danger: mine, confirmKey: mine ? 'common.delete' : 'common.confirm' },
    );
    if (!ok) return;
    try {
      await this.api.invoke(deleteLoan, { id: l.id });
      await this.load();
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    }
  }

  private async load(): Promise<void> {
    try {
      this.loans.set(await this.api.invoke(listMyLoans, {}));
    } catch {
      this.loans.set({ lent: [], borrowed: [] });
    }
  }
}
