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
import { MatMenuModule } from '@angular/material/menu';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { countGoal } from '../../api/fn/engagement-controller/count-goal';
import { createGoal } from '../../api/fn/engagement-controller/create-goal';
import { deleteGoal } from '../../api/fn/engagement-controller/delete-goal';
import { getUserGoals } from '../../api/fn/engagement-controller/get-user-goals';
import { listGoalKinds } from '../../api/fn/engagement-controller/list-goal-kinds';
import { listMyGoals } from '../../api/fn/engagement-controller/list-my-goals';
import { updateGoal } from '../../api/fn/engagement-controller/update-goal';
import { GoalRequest } from '../../api/models/goal-request';
import { GoalView } from '../../api/models/goal-view';
import { problemCode, problemKey } from '../../core/errors/problem';
import { Dialogs } from '../../shared/dialogs';
import { GENERAL, HobbyChips, hobbyFilter, HobbyTally, tallyBy } from '../../shared/hobby-filter';
import { EmptyState, SkeletonGrid } from '../../shared/states';

export type GoalMetric = GoalRequest['metric'];
/** Los que se ofrecen en un hobby que no tiene los suyos (ADR-316). */
const GENERIC: GoalMetric[] = ['FINISHED', 'ADDED', 'SESSIONS'];

interface Choice {
  code: string;
  metric: GoalMetric;
  kind?: string;
  name: string;
}

/** Porcentaje de un reto (0–100, sin pasar de 100). */
export function goalPercent(g: { progress: number; target: number }): number {
  return g.target > 0 ? Math.min(100, Math.round((g.progress / g.target) * 100)) : 0;
}

/** Lista de retos con su progreso (la usan Mis retos y el perfil). */
@Component({
  selector: 'hc-goal-list',
  imports: [
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    MatProgressBarModule,
    TranslocoDirective,
  ],
  template: `
    <ul class="goals" *transloco="let t">
      @for (g of goals(); track g.id) {
        <li [class.done]="g.reachedAt">
          <div class="row">
            <span class="name">
              @if (g.reachedAt) {
                <mat-icon class="tiny">emoji_events</mat-icon>
              }
              {{ g.label || t('goals.metric.' + g.metric, { count: g.target }) }}
              @if (mixed() && g.hobbyName) {
                <span class="hobby">· {{ g.hobbyName }}</span>
              }
            </span>
            <span class="count">{{ g.progress }} / {{ g.target }}</span>
            @if (editable()) {
              @if (g.metric === 'CUSTOM') {
                <button
                  mat-icon-button
                  type="button"
                  [disabled]="!g.progress"
                  (click)="count.emit({ goal: g, done: g.progress - 1 })"
                  [attr.aria-label]="t('goals.less')"
                >
                  <mat-icon>remove</mat-icon>
                </button>
                <button
                  mat-icon-button
                  type="button"
                  (click)="count.emit({ goal: g, done: g.progress + 1 })"
                  [attr.aria-label]="t('goals.more')"
                >
                  <mat-icon>add</mat-icon>
                </button>
              }
              <button
                mat-icon-button
                type="button"
                [matMenuTriggerFor]="menu"
                [attr.aria-label]="t('goals.options')"
              >
                <mat-icon>more_vert</mat-icon>
              </button>
              <mat-menu #menu="matMenu">
                <button mat-menu-item (click)="edit.emit(g)">
                  <mat-icon>edit</mat-icon>{{ t('goals.editTarget') }}
                </button>
                <button mat-menu-item (click)="remove.emit(g)">
                  <mat-icon>delete</mat-icon>{{ t('goals.delete') }}
                </button>
              </mat-menu>
            }
          </div>
          <mat-progress-bar
            mode="determinate"
            [value]="percent(g)"
            [attr.aria-label]="g.label || t('goals.metric.' + g.metric, { count: g.target })"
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
      min-width: 0;
      overflow-wrap: anywhere;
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
  /** Por dónde va uno propio. */
  readonly count = output<{ goal: GoalView; done: number }>();
  protected readonly percent = goalPercent;
  /** El hobby de cada uno solo se dice si los hay de varios. */
  protected readonly mixed = computed(() => new Set(this.goals().map((g) => g.hobby)).size > 1);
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
              <mat-select formControlName="what">
                @for (c of choices(); track c.code) {
                  <mat-option [value]="c.code">{{ c.name }}</mat-option>
                }
                <mat-option [value]="own">{{ t('goals.own') }}</mat-option>
              </mat-select>
            </mat-form-field>
            @if (form.controls.what.value === own) {
              <mat-form-field class="title">
                <mat-label>{{ t('goals.ownTitle') }}</mat-label>
                <input
                  matInput
                  formControlName="title"
                  maxlength="80"
                  autocomplete="off"
                  aria-required="true"
                />
              </mat-form-field>
            }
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
            <button
              mat-flat-button
              type="submit"
              [disabled]="saving() || form.invalid || missingTitle()"
            >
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
          (count)="count($event.goal, $event.done)"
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
      padding: 12px 16px;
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
  /** Uno propio, contado a mano. */
  protected readonly own = 'OWN';
  protected readonly choices = signal<Choice[]>([]);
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
    what: ['', Validators.required],
    title: [''],
    target: [12, [Validators.required, Validators.min(1), Validators.max(100000)]],
  });

  constructor() {
    void this.load();
    effect(() => {
      const hobby = this.filter.hobby();
      if (hobby && hobby !== GENERAL) untracked(() => void this.offer(hobby));
    });
  }

  /** Los retos de ese hobby: no es lo mismo terminar un juego que pintar una miniatura. */
  private async offer(hobby: string): Promise<void> {
    const kinds = await this.api.invoke(listGoalKinds, { hobby }).catch(() => []);
    if (this.filter.hobby() !== hobby) return;
    this.choices.set(
      kinds.length
        ? kinds.map((k) => ({ code: k.code, metric: k.metric, kind: k.code, name: k.name }))
        : GENERIC.map((m) => ({
            code: m,
            metric: m,
            name: this.i18n.translate('goals.metricName.' + m),
          })),
    );
    this.form.controls.what.setValue(this.choices()[0].code);
  }

  protected missingTitle(): boolean {
    const { what, title } = this.form.getRawValue();
    return what === this.own && !title.trim();
  }

  protected async count(g: GoalView, done: number): Promise<void> {
    try {
      const next = await this.api.invoke(countGoal, { id: g.id, body: { done } });
      this.goals.update((list) => list.map((x) => (x.id === g.id ? next : x)));
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    }
  }

  protected async add(): Promise<void> {
    this.saving.set(true);
    this.error.set(null);
    const v = this.form.getRawValue();
    const choice = this.choices().find((c) => c.code === v.what);
    try {
      await this.api.invoke(createGoal, {
        body: {
          metric: choice?.metric ?? 'CUSTOM',
          kind: choice?.kind,
          title: choice ? undefined : v.title.trim(),
          target: v.target,
          hobby: this.filter.hobby() ?? undefined,
        },
      });
      this.form.controls.title.reset();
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
