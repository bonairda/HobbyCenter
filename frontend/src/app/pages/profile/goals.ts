import {
  Component,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
} from '@angular/core';
import { FormBuilder, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { createGoal } from '../../api/fn/engagement-controller/create-goal';
import { deleteGoal } from '../../api/fn/engagement-controller/delete-goal';
import { getUserGoals } from '../../api/fn/engagement-controller/get-user-goals';
import { listMyGoals } from '../../api/fn/engagement-controller/list-my-goals';
import { updateGoal } from '../../api/fn/engagement-controller/update-goal';
import { GoalRequest } from '../../api/models/goal-request';
import { GoalView } from '../../api/models/goal-view';
import { problemCode, problemKey } from '../../core/errors/problem';
import { Dialogs } from '../../shared/dialogs';
import { GENERAL, HobbyChips, hobbyFilter, HobbyTally, tallyBy } from '../../shared/hobby-filter';
import { EmptyState, SkeletonGrid } from '../../shared/states';

export type GoalMetric = GoalRequest['metric'];
export const GOAL_METRICS: GoalMetric[] = ['COMPLETED', 'ADDED', 'SESSIONS'];

/** Porcentaje de un reto (0–100, sin pasar de 100). */
export function goalPercent(g: { progress: number; target: number }): number {
  return g.target > 0 ? Math.min(100, Math.round((g.progress / g.target) * 100)) : 0;
}

/** Lista de retos con su progreso (la usan Mis retos y el perfil). */
@Component({
  selector: 'hc-goal-list',
  imports: [MatButtonModule, MatIconModule, MatProgressBarModule, TranslocoDirective],
  template: `
    <ul class="goals" *transloco="let t">
      @for (g of goals(); track g.id) {
        <li [class.done]="g.reachedAt">
          <div class="row">
            <span class="name">
              @if (g.reachedAt) {
                <mat-icon class="tiny">emoji_events</mat-icon>
              }
              {{ t('goals.metric.' + g.metric, { count: g.target }) }}
              @if (g.hobbyName) {
                <span class="hobby">· {{ g.hobbyName }}</span>
              }
            </span>
            <span class="count">{{ g.progress }} / {{ g.target }}</span>
            @if (editable()) {
              <button
                mat-icon-button
                type="button"
                (click)="edit.emit(g)"
                [attr.aria-label]="t('goals.editTarget')"
              >
                <mat-icon>edit</mat-icon>
              </button>
              <button
                mat-icon-button
                type="button"
                (click)="remove.emit(g)"
                [attr.aria-label]="t('goals.delete')"
              >
                <mat-icon>delete</mat-icon>
              </button>
            }
          </div>
          <mat-progress-bar
            mode="determinate"
            [value]="percent(g)"
            [attr.aria-label]="t('goals.metric.' + g.metric, { count: g.target })"
          />
        </li>
      }
    </ul>
  `,
  styles: `
    .goals {
      list-style: none;
      padding: 0;
      margin: 0;
      li {
        padding: 10px 0;
      }
    }
    .row {
      display: flex;
      align-items: center;
      gap: 8px;
      margin-bottom: 6px;
    }
    .name {
      flex: 1;
    }
    .hobby,
    .count {
      color: var(--mat-sys-on-surface-variant);
    }
    .count {
      font-variant-numeric: tabular-nums;
    }
    .done .name {
      color: var(--mat-sys-primary);
      font-weight: 500;
    }
    .tiny {
      font-size: 18px;
      width: 18px;
      height: 18px;
      vertical-align: -3px;
    }
  `,
})
export class GoalList {
  readonly goals = input.required<GoalView[]>();
  readonly editable = input(false);
  readonly edit = output<GoalView>();
  readonly remove = output<GoalView>();
  protected readonly percent = goalPercent;
}

/** Retos públicos de una persona en su perfil (solo si tiene alguno este año). */
@Component({
  selector: 'hc-user-goals',
  // Sin retos no hay nada que enmarcar
  host: { '[style.display]': "goals().length ? null : 'none'" },
  imports: [GoalList, TranslocoDirective],
  template: `
    @if (goals().length) {
      <section *transloco="let t">
        <h2>{{ t('goals.profileTitle', { year: year() }) }}</h2>
        <hc-goal-list [goals]="goals()" />
      </section>
    }
  `,
})
export class UserGoals {
  private readonly api = inject(Api);
  readonly username = input.required<string>();
  /** Solo los de un hobby. */
  readonly hobby = input<string | null>();
  private readonly all = signal<GoalView[]>([]);
  protected readonly goals = computed(() =>
    this.hobby() ? this.all().filter((g) => g.hobby === this.hobby()) : this.all(),
  );
  protected readonly year = signal(new Date().getFullYear());

  constructor() {
    effect(() => {
      const username = this.username();
      untracked(() =>
        this.api
          .invoke(getUserGoals, { username })
          .then((r) => {
            this.year.set(r.year);
            this.all.set(r.goals);
          })
          .catch(() => this.all.set([])),
      );
    });
  }
}

/** Mis retos (/goals, ADR-102): ponerse metas para el año y ver cómo van. */
@Component({
  selector: 'hc-goals',
  imports: [
    FormsModule,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
    GoalList,
    HobbyChips,
    EmptyState,
    SkeletonGrid,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('goals.title', { year: year }) }}</h1>
      <p class="lead">{{ t('goals.lead') }}</p>

      <hc-hobby-chips [filter]="filter" />

      @if (filter.hobby() !== general) {
        <form class="new" [formGroup]="form" (ngSubmit)="add()">
          <h2>{{ t('goals.new', { hobby: filter.name() }) }}</h2>
          @if (error(); as code) {
            <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
          }
          <div class="fields">
            <mat-form-field>
              <mat-label>{{ t('goals.what') }}</mat-label>
              <mat-select formControlName="metric">
                @for (m of metrics; track m) {
                  <mat-option [value]="m">{{ t('goals.metricName.' + m) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field class="target">
              <mat-label>{{ t('goals.target') }}</mat-label>
              <input
                matInput
                type="number"
                formControlName="target"
                min="1"
                max="100000"
                required
              />
            </mat-form-field>
            <button mat-flat-button type="submit" [disabled]="saving() || form.invalid">
              <mat-icon>flag</mat-icon>{{ t('goals.create') }}
            </button>
          </div>
        </form>
      }

      @if (loading()) {
        <hc-skeleton-grid [count]="2" layout="list" />
      } @else if (shown().length) {
        <hc-goal-list
          [goals]="shown()"
          [editable]="true"
          (edit)="editTarget($event)"
          (remove)="remove($event)"
        />
      } @else {
        <hc-empty-state icon="flag" [title]="t('goals.emptyTitle')" [text]="t('goals.emptyText')" />
      }
    </ng-container>
  `,
  styles: `
    .lead {
      color: var(--mat-sys-on-surface-variant);
      margin: -8px 0 16px;
    }
    .new {
      background: var(--mat-sys-surface-container-low);
      border-radius: var(--hc-radius);
      padding: 12px 16px 4px;
      margin-bottom: 16px;
      h2 {
        font: var(--mat-sys-title-medium);
        margin: 0 0 8px;
      }
    }
    .fields {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 12px;
      mat-form-field {
        flex: 1 1 180px;
      }
      .target {
        flex: 0 1 120px;
      }
    }
  `,
})
export class Goals {
  private readonly api = inject(Api);
  private readonly fb = inject(FormBuilder);
  private readonly dialogs = inject(Dialogs);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly year = new Date().getFullYear();
  protected readonly metrics = GOAL_METRICS;
  protected readonly goals = signal<GoalView[]>([]);
  /** Los de un hobby cada vez (ADR-297); los que se pusieron para todos siguen en «General». */
  private readonly counts = signal<HobbyTally[] | null>(null);
  protected readonly general = GENERAL;
  protected readonly filter = hobbyFilter({
    remember: 'mine',
    counts: this.counts,
    all: true,
    general: 'if-any',
  });
  protected readonly shown = computed(() => this.filter.only(this.goals(), (g) => g.hobby));
  protected readonly loading = signal(true);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = this.fb.nonNullable.group({
    metric: ['COMPLETED' as GoalMetric, Validators.required],
    target: [12, [Validators.required, Validators.min(1), Validators.max(100000)]],
  });

  constructor() {
    void this.load();
  }

  protected async add(): Promise<void> {
    this.saving.set(true);
    this.error.set(null);
    const v = this.form.getRawValue();
    try {
      await this.api.invoke(createGoal, {
        body: { metric: v.metric, target: v.target, hobby: this.filter.hobby() ?? undefined },
      });
      await this.load();
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.saving.set(false);
    }
  }

  protected async editTarget(g: GoalView): Promise<void> {
    const value = await this.dialogs.prompt({
      label: this.i18n.translate('goals.target'),
      title: this.i18n.translate('goals.editTarget'),
      value: String(g.target),
      type: 'number',
    });
    const target = Number(value);
    if (!value || !Number.isInteger(target) || target < 1) return;
    try {
      await this.api.invoke(updateGoal, { id: g.id, body: { target } });
      await this.load();
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    }
  }

  protected async remove(g: GoalView): Promise<void> {
    const ok = await this.dialogs.confirm(this.i18n.translate('goals.confirmDelete'), {
      danger: true,
      confirmKey: 'common.delete',
    });
    if (!ok) return;
    try {
      await this.api.invoke(deleteGoal, { id: g.id });
      await this.load();
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    }
  }

  private async load(): Promise<void> {
    try {
      this.goals.set((await this.api.invoke(listMyGoals, {})).goals);
    } catch {
      this.goals.set([]);
    } finally {
      this.counts.set(tallyBy(this.goals(), (g) => g.hobby));
      this.loading.set(false);
    }
  }
}
