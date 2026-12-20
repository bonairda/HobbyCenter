import { computed, Component, inject, OnInit, signal } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { GENERAL, HobbyChips, hobbyFilter, tallyBy } from '../../shared/hobby-filter';
import { Api } from '../../api/api';
import { createAchievement } from '../../api/fn/engagement-controller/create-achievement';
import { deleteAchievement } from '../../api/fn/engagement-controller/delete-achievement';
import { listAchievements } from '../../api/fn/engagement-controller/list-achievements';
import { listActiveHobbies } from '../../api/fn/public-config-controller/list-active-hobbies';
import { updateAchievement } from '../../api/fn/engagement-controller/update-achievement';
import { AchievementAdminView } from '../../api/models/achievement-admin-view';
import { AchievementRequest } from '../../api/models/achievement-request';
import { HobbyView } from '../../api/models/hobby-view';
import { problemKey } from '../../core/errors/problem';
import { I18nInput } from '../../shared/i18n-input';
import { Dialogs } from '../../shared/dialogs';

type Metric = AchievementAdminView['metric'];

interface AchievementForm {
  code: string;
  hobby: string;
  name: { [key: string]: string };
  description: { [key: string]: string };
  icon: string;
  metric: Metric;
  threshold: number;
  points: number;
  active: boolean;
  sortOrder: number;
}

const METRICS: Metric[] = [
  'COLLECTION_SIZE',
  'WISHLIST_SIZE',
  'COMPLETED',
  'REVIEWS',
  'COMMUNITY_POSTS',
  'GOALS_REACHED',
  'SETS_COMPLETED',
];

function empty(): AchievementForm {
  return {
    code: '',
    hobby: '',
    name: {},
    description: {},
    icon: 'emoji_events',
    metric: 'COLLECTION_SIZE',
    threshold: 10,
    points: 10,
    active: true,
    sortOrder: 100,
  };
}

/**
 * Logros (/admin/achievements, ADR-049): regla = métrica + umbral, en un hobby o en
 * todos; puntos, icono, activar y orden. Un logro nuevo se concede a quien ya cumple la
 * regla en su siguiente evento o al ver sus logros.
 */
@Component({
  selector: 'hc-admin-achievements',
  imports: [
    HobbyChips,
    NgTemplateOutlet,
    FormsModule,
    MatButtonModule,
    MatCardModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatSlideToggleModule,
    TranslocoDirective,
    I18nInput,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.achievements.title') }}</h1>
      <p class="muted">{{ t('admin.achievements.lead') }}</p>

      <ng-template #fields let-f let-isNew="isNew">
        <div class="row">
          @if (isNew) {
            <mat-form-field>
              <mat-label>{{ t('admin.achievements.code') }}</mat-label>
              <input
                matInput
                [(ngModel)]="f.code"
                maxlength="40"
                (ngModelChange)="f.code = $event.toUpperCase()"
              />
              <mat-hint>{{ t('admin.achievements.codeHint') }}</mat-hint>
            </mat-form-field>
          }
          <mat-form-field>
            <mat-label>{{ t('admin.achievements.icon') }}</mat-label>
            <input matInput [(ngModel)]="f.icon" maxlength="40" />
            <mat-icon matSuffix>{{ f.icon || 'emoji_events' }}</mat-icon>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('admin.achievements.hobby') }}</mat-label>
            <mat-select [(ngModel)]="f.hobby">
              <mat-option value="">{{ t('admin.achievements.allHobbies') }}</mat-option>
              @for (h of hobbies(); track h.slug) {
                <mat-option [value]="h.slug">{{ h.name }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
        </div>
        <hc-i18n-input
          [label]="t('admin.achievements.name')"
          [(value)]="f.name"
          [required]="true"
        />
        <hc-i18n-input
          [label]="t('admin.achievements.description')"
          [(value)]="f.description"
          [required]="false"
          [multiline]="true"
        />
        <div class="row">
          <mat-form-field>
            <mat-label>{{ t('admin.achievements.metric') }}</mat-label>
            <mat-select [(ngModel)]="f.metric">
              @for (m of metrics; track m) {
                <mat-option [value]="m">{{ t('admin.achievements.metrics.' + m) }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field class="num">
            <mat-label>{{ t('admin.achievements.threshold') }}</mat-label>
            <input matInput type="number" min="1" max="100000" [(ngModel)]="f.threshold" />
          </mat-form-field>
          <mat-form-field class="num">
            <mat-label>{{ t('admin.achievements.points') }}</mat-label>
            <input matInput type="number" min="0" max="1000" [(ngModel)]="f.points" />
          </mat-form-field>
          <mat-form-field class="num">
            <mat-label>{{ t('admin.achievements.order') }}</mat-label>
            <input matInput type="number" [(ngModel)]="f.sortOrder" />
          </mat-form-field>
          <mat-slide-toggle [(ngModel)]="f.active">{{
            t('admin.achievements.active')
          }}</mat-slide-toggle>
        </div>
      </ng-template>

      <hc-hobby-chips [filter]="filter" general="admin.achievements.allHobbies" />

      @if (adding()) {
        <mat-card appearance="outlined" class="card">
          <mat-card-header>
            <mat-icon matCardAvatar>add</mat-icon>
            <mat-card-title>{{ t('admin.achievements.new') }}</mat-card-title>
          </mat-card-header>
          <mat-card-content>
            <ng-container *ngTemplateOutlet="fields; context: { $implicit: draft, isNew: true }" />
            <div class="actions">
              <button mat-flat-button (click)="create()" [disabled]="!valid(draft, true)">
                {{ t('admin.achievements.add') }}
              </button>
              <button mat-button (click)="adding.set(false)">{{ t('common.cancel') }}</button>
            </div>
          </mat-card-content>
        </mat-card>
      } @else {
        <button mat-stroked-button class="new" (click)="add()">
          <mat-icon>add</mat-icon>{{ t('admin.achievements.new') }}
        </button>
      }

      @for (a of shown(); track a.id) {
        <mat-card appearance="outlined" class="card">
          <mat-card-header>
            <mat-icon matCardAvatar>{{ a.icon }}</mat-icon>
            <mat-card-title>{{ a.name['es'] || a.code }}</mat-card-title>
            <mat-card-subtitle>
              {{ a.code }} ·
              {{ t('admin.achievements.unlockedBy', { count: a.unlockedCount }) }}
            </mat-card-subtitle>
          </mat-card-header>
          <mat-card-content>
            @if (editing() === a.id) {
              <ng-container
                *ngTemplateOutlet="fields; context: { $implicit: edit, isNew: false }"
              />
              <div class="save-bar">
                <button mat-flat-button (click)="save(a)" [disabled]="!valid(edit, false)">
                  {{ t('common.save') }}
                </button>
                <button mat-button (click)="editing.set(null)">{{ t('common.cancel') }}</button>
              </div>
            } @else {
              <p>
                <span class="tag" [class.ok]="a.active">{{
                  t(a.active ? 'admin.achievements.on' : 'admin.achievements.off')
                }}</span>
                {{
                  t('admin.achievements.rule', {
                    metric: t('admin.achievements.metrics.' + a.metric),
                    threshold: a.threshold,
                  })
                }}
                · {{ t('stats.pointsShort', { points: a.points }) }}
              </p>
              <div class="actions">
                <button mat-button (click)="startEdit(a)">
                  <mat-icon>edit</mat-icon>{{ t('common.edit') }}
                </button>
                <button mat-button class="danger" (click)="remove(a)">
                  <mat-icon>delete</mat-icon>{{ t('common.delete') }}
                </button>
              </div>
            }
          </mat-card-content>
        </mat-card>
      } @empty {
        @if (list()) {
          <p class="muted">{{ t('admin.achievements.none') }}</p>
        }
      }
    </ng-container>
  `,
  styles: `
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .new {
      margin-bottom: 16px;
    }
    .card {
      margin-bottom: 16px;
      max-width: 860px;
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: 8px 16px;
      align-items: center;
    }
    .num {
      width: 130px;
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin-top: 12px;
    }
    .tag {
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      margin-right: 8px;
      background: var(--mat-sys-surface-container-high);
      font: var(--mat-sys-label-medium);
    }
    .tag.ok {
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
    .danger {
      color: var(--mat-sys-error);
    }
  `,
})
export class AdminAchievements implements OnInit {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);
  protected readonly list = signal<AchievementAdminView[] | null>(null);
  /** Los de un hobby, o los que valen para todos (ADR-192). */
  protected readonly filter = hobbyFilter({
    remember: 'admin',
    counts: computed(() => {
      const all = this.list();
      return all && tallyBy(all, (a) => a.hobby);
    }),
    all: true,
    general: 'always',
  });
  protected readonly shown = computed(() => this.filter.only(this.list() ?? [], (a) => a.hobby));
  protected readonly hobbies = signal<HobbyView[]>([]);
  protected readonly editing = signal<string | null>(null);
  /** El formulario de alta, abierto. */
  protected readonly adding = signal(false);
  protected readonly metrics = METRICS;
  protected draft: AchievementForm = empty();
  protected edit: AchievementForm = empty();

  ngOnInit(): void {
    this.api.invoke(listActiveHobbies).then((h) => this.hobbies.set(h));
    this.load();
  }

  private load(): void {
    this.api.invoke(listAchievements).then((l) => this.list.set(l));
  }

  protected valid(f: AchievementForm, isNew: boolean): boolean {
    const threshold = Number(f.threshold);
    return (
      (!isNew || /^[A-Z0-9_]{2,40}$/.test(f.code)) &&
      !!(f.name['es'] || '').trim() &&
      threshold >= 1 &&
      threshold <= 100000 &&
      Number(f.points) >= 0 &&
      Number(f.points) <= 1000
    );
  }

  private body(f: AchievementForm, isNew: boolean): AchievementRequest {
    return {
      code: isNew ? f.code : undefined,
      hobby: f.hobby || undefined,
      name: f.name,
      description: f.description,
      icon: f.icon.trim() || undefined,
      metric: f.metric,
      threshold: Number(f.threshold),
      points: Number(f.points),
      active: f.active,
      sortOrder: Number(f.sortOrder),
    };
  }

  /** Abre el alta para el hobby que se está mirando. */
  protected add(): void {
    const hobby = this.filter.hobby();
    this.draft = { ...empty(), hobby: hobby && hobby !== GENERAL ? hobby : '' };
    this.adding.set(true);
  }

  protected create(): void {
    this.api
      .invoke(createAchievement, { body: this.body(this.draft, true) })
      .then(() => {
        this.adding.set(false);
        this.filter.pick(this.draft.hobby || GENERAL);
        this.load();
        this.snack.open(this.i18n.translate('admin.achievements.created'), undefined, {
          duration: 2500,
        });
      })
      .catch((e) => this.error(e));
  }

  protected startEdit(a: AchievementAdminView): void {
    this.edit = {
      code: a.code,
      hobby: a.hobby ?? '',
      name: { ...a.name },
      description: { ...a.description },
      icon: a.icon,
      metric: a.metric,
      threshold: a.threshold,
      points: a.points,
      active: a.active,
      sortOrder: a.sortOrder,
    };
    this.editing.set(a.id);
  }

  protected save(a: AchievementAdminView): void {
    this.api
      .invoke(updateAchievement, { id: a.id, body: this.body(this.edit, false) })
      .then(() => {
        this.editing.set(null);
        this.load();
        this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2000 });
      })
      .catch((e) => this.error(e));
  }

  protected async remove(a: AchievementAdminView): Promise<void> {
    if (
      !(await this.dialogs.confirm(
        this.i18n.translate('admin.achievements.deleteConfirm', { count: a.unlockedCount }),
        { danger: true },
      ))
    )
      return;
    this.api
      .invoke(deleteAchievement, { id: a.id })
      .then(() => this.load())
      .catch((e) => this.error(e));
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
  }
}
