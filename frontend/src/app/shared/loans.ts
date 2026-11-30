import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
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
import { MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';
import { Api } from '../api/api';
import { createLoan } from '../api/fn/trades-controller/create-loan';
import { listMyLoans } from '../api/fn/trades-controller/list-my-loans';
import { returnLoan } from '../api/fn/trades-controller/return-loan';
import { LoanView } from '../api/models/loan-view';
import { problemCode, problemKey } from '../core/errors/problem';
import { MyItems } from '../core/collection/my-items.service';
import { todayIso } from './journal';

/** Nombre de quien tiene el préstamo: la persona de la app o el nombre escrito. */
export function borrowerOf(l: LoanView): string {
  return l.borrower ? l.borrower.displayName || '@' + l.borrower.username : (l.borrowerName ?? '');
}

/** ¿Ha pasado el plazo sin devolverse? */
export function overdue(l: LoanView, today = todayIso()): boolean {
  return !l.returnedOn && !!l.dueOn && l.dueOn < today;
}

export interface LendDialogData {
  itemId: string;
  itemTitle: string;
}

/** Prestar mi copia de un item (ADR-104). */
@Component({
  selector: 'hc-lend-dialog',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('loans.lendTitle', { title: data.itemTitle }) }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="grid">
          @if (error(); as code) {
            <div class="notice error full" role="alert">{{ t('errors.' + code) }}</div>
          }
          <mat-button-toggle-group
            class="full"
            formControlName="who"
            [attr.aria-label]="t('loans.who')"
            hideSingleSelectionIndicator
          >
            <mat-button-toggle value="user">{{ t('loans.someoneHere') }}</mat-button-toggle>
            <mat-button-toggle value="name">{{ t('loans.someoneElse') }}</mat-button-toggle>
          </mat-button-toggle-group>
          @if (form.controls.who.value === 'user') {
            <mat-form-field class="full">
              <mat-label>{{ t('loans.username') }}</mat-label>
              <span matTextPrefix>&#64;</span>
              <input matInput formControlName="username" maxlength="40" />
            </mat-form-field>
          } @else {
            <mat-form-field class="full">
              <mat-label>{{ t('loans.name') }}</mat-label>
              <input matInput formControlName="name" maxlength="80" />
            </mat-form-field>
          }
          <mat-form-field>
            <mat-label>{{ t('loans.lentOn') }}</mat-label>
            <input matInput type="date" formControlName="lentOn" [max]="today" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('loans.dueOn') }}</mat-label>
            <input
              matInput
              type="date"
              formControlName="dueOn"
              [min]="form.controls.lentOn.value"
            />
          </mat-form-field>
          @if (form.controls.dueOn.value) {
            <mat-checkbox class="full" formControlName="remind">{{
              t('loans.remind')
            }}</mat-checkbox>
          }
          <mat-form-field class="full">
            <mat-label>{{ t('loans.notes') }}</mat-label>
            <textarea matInput formControlName="notes" rows="2" maxlength="1000"></textarea>
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button mat-button type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button mat-flat-button type="submit" [disabled]="saving() || !valid()">
            {{ t('loans.lend') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(160px, 1fr));
      gap: 0 12px;
    }
    .full {
      grid-column: 1 / -1;
    }
    mat-button-toggle-group {
      margin-bottom: 16px;
    }
  `,
})
export class LendDialog {
  private readonly api = inject(Api);
  private readonly ref = inject(MatDialogRef<LendDialog, LoanView>);
  protected readonly data = inject<LendDialogData>(MAT_DIALOG_DATA);
  protected readonly today = todayIso();
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    who: ['user' as 'user' | 'name'],
    username: [''],
    name: [''],
    lentOn: [this.today],
    dueOn: [''],
    remind: [true],
    notes: [''],
  });

  protected valid(): boolean {
    const v = this.form.getRawValue();
    return v.who === 'user' ? !!v.username.trim() : !!v.name.trim();
  }

  protected async save(): Promise<void> {
    const v = this.form.getRawValue();
    this.saving.set(true);
    this.error.set(null);
    try {
      const loan = await this.api.invoke(createLoan, {
        body: {
          itemId: this.data.itemId,
          borrowerUsername: v.who === 'user' ? v.username.trim() : undefined,
          borrowerName: v.who === 'name' ? v.name.trim() : undefined,
          lentOn: v.lentOn || undefined,
          dueOn: v.dueOn || undefined,
          remind: !!v.dueOn && v.remind,
          notes: v.notes.trim() || undefined,
        },
      });
      this.ref.close(loan);
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.saving.set(false);
    }
  }
}

export function openLendDialog(dialog: MatDialog, data: LendDialogData): Promise<LoanView | null> {
  const ref = dialog.open<LendDialog, LendDialogData, LoanView>(LendDialog, {
    data,
    width: '520px',
    maxWidth: '95vw',
  });
  return firstValueFrom(ref.afterClosed()).then((r) => r ?? null);
}

/** «Préstamo» en la ficha de un item que tengo: a quién se lo dejé, o el botón para prestarlo. */
@Component({
  selector: 'hc-item-loans',
  imports: [MatButtonModule, MatIconModule, RouterLink, TranslocoDirective],
  template: `
    @if (mine.collection().has(itemId())) {
      <ng-container *transloco="let t">
        <h2>{{ t('loans.title') }}</h2>
        @if (active(); as l) {
          <p [class.late]="isLate(l)">
            <mat-icon class="tiny">handshake</mat-icon>
            {{ t('loans.lentTo', { who: who(l), since: l.lentOn }) }}
            @if (l.dueOn) {
              · {{ t('loans.until', { day: l.dueOn }) }}
            }
          </p>
          <div class="actions">
            <button mat-stroked-button type="button" (click)="back(l)">
              <mat-icon>assignment_return</mat-icon>{{ t('loans.returned') }}
            </button>
            <a mat-button routerLink="/loans">{{ t('loans.all') }}</a>
          </div>
        } @else {
          <p class="muted">{{ t('loans.atHome') }}</p>
          <button mat-stroked-button type="button" (click)="lend()">
            <mat-icon>handshake</mat-icon>{{ t('loans.lend') }}
          </button>
        }
      </ng-container>
    }
  `,
  styles: `
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .late {
      color: var(--mat-sys-error);
    }
    .tiny {
      font-size: 18px;
      width: 18px;
      height: 18px;
      vertical-align: -3px;
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
  `,
})
export class ItemLoans {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly mine = inject(MyItems);
  readonly itemId = input.required<string>();
  readonly itemTitle = input.required<string>();
  protected readonly active = signal<LoanView | null>(null);
  protected readonly who = borrowerOf;

  constructor() {
    effect(() => {
      const id = this.itemId();
      const owned = this.mine.collection().has(id);
      untracked(() => (owned ? this.load(id) : this.active.set(null)));
    });
  }

  protected isLate(l: LoanView): boolean {
    return overdue(l);
  }

  protected async lend(): Promise<void> {
    const loan = await openLendDialog(this.dialog, {
      itemId: this.itemId(),
      itemTitle: this.itemTitle(),
    });
    if (loan) this.active.set(loan);
  }

  protected async back(l: LoanView): Promise<void> {
    try {
      await this.api.invoke(returnLoan, { id: l.id });
      this.active.set(null);
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    }
  }

  private async load(itemId: string): Promise<void> {
    try {
      const r = await this.api.invoke(listMyLoans, { itemId });
      this.active.set(r.lent.find((l) => !l.returnedOn) ?? null);
    } catch {
      this.active.set(null);
    }
  }
}
