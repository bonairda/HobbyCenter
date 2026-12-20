import { keepSignals } from '../../../core/navigation/back.service';
import { Component, effect, inject, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { HobbyChips, hobbyFilter } from '../../../shared/hobby-filter';
import { Api } from '../../../api/api';
import { dismissReport } from '../../../api/fn/reports-controller/dismiss-report';
import { bulkCloseReports } from '../../../api/fn/reports-controller/bulk-close-reports';
import { countReports } from '../../../api/fn/reports-controller/count-reports';
import { HobbyCount } from '../../../api/models/hobby-count';
import { listReports } from '../../../api/fn/reports-controller/list-reports';
import { bulkSummary } from '../bulk-summary';
import { resolveReport } from '../../../api/fn/reports-controller/resolve-report';
import { ReportView } from '../../../api/models/report-view';
import { LanguageService } from '../../../core/i18n/language.service';
import { problemKey } from '../../../core/errors/problem';
import { Dialogs } from '../../../shared/dialogs';
import { AuthService } from '../../../core/auth/auth.service';
import { MatCheckboxModule } from '@angular/material/checkbox';

type Filter = 'open' | 'closed';

/** Reportes de usuarios (/admin/reports?hobby=&origin=): revisar el contenido y resolver o descartar. */
import { EmptyState } from '../../../shared/states';
@Component({
  selector: 'hc-admin-reports',
  imports: [
    HobbyChips,
    EmptyState,
    DatePipe,
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatCardModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.reports.title') }}</h1>
      <hc-hobby-chips [filter]="scope" general="admin.reports.noHobby" />
      <div class="filters">
        <mat-button-toggle-group
          [attr.aria-label]="t('admin.reports.statusFilter')"
          [value]="filter()"
          (change)="filter.set($event.value); recount()"
        >
          <mat-button-toggle value="open">{{ t('admin.reports.open') }}</mat-button-toggle>
          <mat-button-toggle value="closed">{{ t('admin.reports.closed') }}</mat-button-toggle>
        </mat-button-toggle-group>
        <mat-button-toggle-group
          [attr.aria-label]="t('admin.reports.originFilter')"
          [value]="origin()"
          (change)="origin.set($event.value); recount()"
        >
          <mat-button-toggle value="all">{{ t('admin.reports.origin.all') }}</mat-button-toggle>
          <mat-button-toggle value="people">{{
            t('admin.reports.origin.people')
          }}</mat-button-toggle>
          <mat-button-toggle value="automatic">{{
            t('admin.reports.origin.automatic')
          }}</mat-button-toggle>
        </mat-button-toggle-group>
      </div>
      @if (loaded() && reports().length === 0) {
        <hc-empty-state icon="flag" [title]="t('admin.reports.empty')" />
      }
      @if (filter() === 'open' && reports().length) {
        <div class="bulk-bar">
          <mat-checkbox
            [checked]="marked().size === reports().length"
            [indeterminate]="marked().size > 0 && marked().size < reports().length"
            (change)="markAll($event.checked)"
            >{{ t('admin.table.selectPage') }}</mat-checkbox
          >
          @if (marked().size) {
            <strong>{{ t('admin.table.selected', { count: marked().size }) }}</strong>
            <button mat-stroked-button (click)="bulk('RESOLVE', false)" [disabled]="busy()">
              <mat-icon>check</mat-icon>{{ t('admin.reports.resolve') }}
            </button>
            <button
              mat-stroked-button
              class="danger"
              (click)="bulk('RESOLVE', true)"
              [disabled]="busy()"
            >
              <mat-icon>delete</mat-icon>{{ t('admin.reports.bulkRemove') }}
            </button>
            <button mat-button (click)="bulk('DISMISS', false)" [disabled]="busy()">
              <mat-icon>close</mat-icon>{{ t('admin.reports.dismiss') }}
            </button>
          }
        </div>
      }
      @for (r of reports(); track r.id) {
        <mat-card appearance="outlined" class="report" [class.marked]="marked().has(r.id)">
          <mat-card-content>
            <div class="top">
              @if (filter() === 'open') {
                <mat-checkbox
                  [checked]="marked().has(r.id)"
                  (change)="mark(r.id, $event.checked)"
                  [aria-label]="t('admin.table.selectRow', { name: r.targetLabel || r.targetId })"
                />
              }
              <span class="chip">{{ t('admin.reports.types.' + r.targetType) }}</span>
              @if (r.automatic) {
                <span class="chip auto"
                  ><mat-icon inline>shield</mat-icon> {{ t('admin.reports.automatic') }}</span
                >
              }
              @switch (r.targetType) {
                @case ('ITEM') {
                  @if (r.targetHobby) {
                    <a [routerLink]="['/h', r.targetHobby, 'items', r.targetId]">{{
                      r.targetLabel || r.targetId
                    }}</a>
                  } @else {
                    <span>{{ r.targetLabel || r.targetId }}</span>
                  }
                }
                @case ('USER') {
                  <a [routerLink]="['/u', r.targetLabel]">&#64;{{ r.targetLabel }}</a>
                }
                @case ('LIST') {
                  <a [routerLink]="['/lists', r.targetId]">{{ r.targetLabel || r.targetId }}</a>
                }
                @case ('POST') {
                  @if (r.targetPath && !r.targetGone) {
                    <a
                      [routerLink]="r.targetPath.split('#')[0]"
                      [fragment]="r.targetPath.split('#')[1]"
                      >«{{ r.targetLabel }}»</a
                    >
                  } @else {
                    <span>{{ r.targetLabel ? '«' + r.targetLabel + '»' : r.targetId }}</span>
                  }
                }
                @case ('LISTING') {
                  @if (r.targetPath && !r.targetGone) {
                    <a [routerLink]="r.targetPath">«{{ r.targetLabel }}»</a>
                  } @else {
                    <span>{{ r.targetLabel ? '«' + r.targetLabel + '»' : r.targetId }}</span>
                  }
                }
                @case ('REVIEW') {
                  @if (r.targetPath && !r.targetGone) {
                    <a
                      [routerLink]="r.targetPath.split('#')[0]"
                      [fragment]="r.targetPath.split('#')[1]"
                      >«{{ r.targetLabel }}»</a
                    >
                  } @else {
                    <span>{{ r.targetLabel ? '«' + r.targetLabel + '»' : r.targetId }}</span>
                  }
                }
                @case ('MESSAGE') {
                  <span>{{ r.targetLabel ? '«' + r.targetLabel + '»' : r.targetId }}</span>
                }
                @case ('ACTIVITY') {
                  <a [routerLink]="['/activity', r.targetId]">{{ r.targetLabel || r.targetId }}</a>
                }
                @case ('COMMENT') {
                  @if (r.targetParentId && !r.targetGone) {
                    <a [routerLink]="['/activity', r.targetParentId]">«{{ r.targetLabel }}»</a>
                  } @else {
                    <span>{{ r.targetLabel ? '«' + r.targetLabel + '»' : r.targetId }}</span>
                  }
                }
              }
              @if (r.targetGone) {
                <span class="chip gone">{{ t('admin.reports.gone') }}</span>
              }
              <span class="spacer"></span>
              <span class="meta">{{
                r.createdAt | date: 'short' : undefined : language.current()
              }}</span>
            </div>
            <p>
              <strong>{{ t('report.reasons.' + r.reason) }}</strong>
              @if (r.reporter) {
                · {{ t('admin.reports.by', { user: r.reporter }) }}
              }
              @if (r.targetAuthor && r.targetType !== 'USER') {
                · {{ t('admin.reports.author') }}
                <a [routerLink]="['/u', r.targetAuthor]">&#64;{{ r.targetAuthor }}</a>
              }
            </p>
            @if (r.automatic && filter() === 'open') {
              <p class="meta">{{ t('admin.reports.preventiveHint') }}</p>
            }
            @if (r.details) {
              <p class="details">{{ r.details }}</p>
            }
            @if (filter() === 'open') {
              <div class="actions">
                <mat-form-field subscriptSizing="dynamic" class="note">
                  <mat-label>{{ t('admin.reports.resolution') }}</mat-label>
                  <input #note matInput maxlength="1000" />
                </mat-form-field>
                <button
                  mat-flat-button
                  (click)="close(r, !r.automatic, note.value, false, warn.checked, suspend.checked)"
                >
                  <mat-icon>check</mat-icon
                  >{{ t(r.automatic ? 'admin.reports.keep' : 'admin.reports.resolve') }}
                </button>
                @if (removable.includes(r.targetType) && r.targetLabel && !r.targetGone) {
                  <button
                    mat-stroked-button
                    class="danger"
                    (click)="close(r, true, note.value, true, warn.checked, suspend.checked)"
                  >
                    <mat-icon>{{
                      hides.includes(r.targetType) ? 'visibility_off' : 'delete'
                    }}</mat-icon>
                    {{
                      t(
                        hides.includes(r.targetType)
                          ? 'admin.reports.resolveAndHide.' + r.targetType
                          : r.automatic
                            ? 'admin.reports.remove'
                            : 'admin.reports.resolveAndRemove'
                      )
                    }}
                  </button>
                }
                @if (!r.automatic) {
                  <button mat-button (click)="close(r, false, note.value)">
                    <mat-icon>close</mat-icon>{{ t('admin.reports.dismiss') }}
                  </button>
                }
              </div>
              <div class="author-actions">
                <mat-checkbox #warn [disabled]="!r.targetAuthor">{{
                  t('admin.reports.warnAuthor')
                }}</mat-checkbox>
                <mat-checkbox
                  #suspend
                  [disabled]="!r.targetAuthor"
                  [style.display]="canSuspend ? null : 'none'"
                  >{{ t('admin.reports.suspendAuthor') }}</mat-checkbox
                >
                @if (!r.targetAuthor) {
                  <span class="meta">{{ t('admin.reports.noAuthor') }}</span>
                }
              </div>
            } @else {
              <p class="meta">
                {{ t('admin.reports.statuses.' + r.status)
                }}{{ r.resolution ? ' — ' + r.resolution : '' }}
              </p>
            }
          </mat-card-content>
        </mat-card>
      }
      @if (reports().length < total()) {
        <div class="more">
          <button mat-stroked-button (click)="load(page + 1)" [disabled]="loading()">
            {{ t('catalog.more') }} ({{ reports().length }}/{{ total() }})
          </button>
        </div>
      }
    </ng-container>
  `,
  styles: `
    .more {
      display: flex;
      justify-content: center;
      margin: 16px 0;
    }
    .bulk-bar {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 12px;
      margin-bottom: 12px;
    }
    .report.marked {
      border-color: var(--mat-sys-secondary);
      background: var(--mat-sys-secondary-container);
    }
    .filters {
      display: flex;
      flex-wrap: wrap;
      gap: 12px;
      margin-bottom: 16px;
    }
    .chip.auto {
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
    .chip.gone {
      background: var(--mat-sys-surface-container-highest);
      color: var(--mat-sys-on-surface-variant);
    }
    .report {
      margin-bottom: 12px;
    }
    .author-actions {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 16px;
      margin-top: 8px;
    }
    .top {
      display: flex;
      align-items: center;
      gap: 8px;
      a {
        font: var(--mat-sys-title-medium);
        color: inherit;
      }
    }
    .chip {
      font: var(--mat-sys-label-small);
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
    }
    .spacer {
      flex: 1;
    }
    .meta {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .details {
      white-space: pre-line;
      color: var(--mat-sys-on-surface-variant);
    }
    .actions {
      display: flex;
      gap: 8px;
      align-items: center;
      flex-wrap: wrap;
    }
    .note {
      width: 280px;
    }
    .danger {
      color: var(--mat-sys-error);
    }
  `,
})
export class AdminReports {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  protected readonly language = inject(LanguageService);
  private readonly dialogs = inject(Dialogs);
  /** Suspender cuentas desde un reporte exige gestionar usuarios. */
  protected readonly canSuspend = inject(AuthService).hasPermission('admin.user.write');

  protected readonly filter = signal<Filter>('open');
  /** Todos, solo los de personas o solo la revisión preventiva (ADR-084). */
  protected readonly origin = signal<'all' | 'people' | 'automatic'>('all');
  /** Reportes marcados para una acción en bloque (ADR-088). */
  protected readonly marked = signal<Set<string>>(new Set());
  protected readonly busy = signal(false);
  protected readonly reports = signal<ReportView[]>([]);
  protected readonly total = signal(0);
  protected readonly loaded = signal(false);
  protected readonly loading = signal(false);
  protected page = 0;
  private turn = 0;
  private readonly counts = signal<HobbyCount[] | null>(null);
  /** Hobby de lo reportado; perfiles, mensajes y listas de varios, aparte (ADR-192). */
  protected readonly scope = hobbyFilter({
    remember: 'admin',
    counts: this.counts,
    all: true,
    general: 'always',
  });

  private readonly restored = keepSignals('reports', { filter: this.filter, origin: this.origin });

  constructor() {
    const o = this.restored
      ? undefined
      : inject(ActivatedRoute).snapshot.queryParamMap.get('origin');
    if (o === 'people' || o === 'automatic') this.origin.set(o);
    this.recount();
    effect(() => {
      if (this.scope.hobby()) untracked(() => this.load(0));
    });
  }

  private query() {
    const status: ('OPEN' | 'IN_REVIEW' | 'RESOLVED' | 'DISMISSED')[] =
      this.filter() === 'open' ? ['OPEN', 'IN_REVIEW'] : ['RESOLVED', 'DISMISSED'];
    const origin = this.origin();
    return { status, automatic: origin === 'all' ? undefined : origin === 'automatic' };
  }

  /** Cuenta de nuevo los de cada hobby y recarga los del elegido. */
  protected recount(): void {
    this.api
      .invoke(countReports, this.query())
      .then((c) => this.counts.set(c))
      .catch(() => this.counts.set(this.counts() ?? []));
    // Aunque la primera carga no haya llegado: la suya ya no sirve
    if (this.loading() || this.loaded()) this.load(0);
  }

  protected load(page: number): void {
    const turn = ++this.turn;
    const hobby = this.scope.hobby() ?? undefined;
    const query = this.query();
    this.marked.set(new Set());
    this.loading.set(true);
    this.api
      .invoke(listReports, { ...query, hobby, page, size: 20 })
      .then((p) => {
        // Se ha elegido otra cosa mientras llegaba
        if (turn !== this.turn) return;
        const before = page ? this.reports() : [];
        this.page = page;
        this.reports.set([
          ...before,
          ...p.content.filter((r) => !before.some((b) => b.id === r.id)),
        ]);
        this.total.set(p.totalElements);
        this.loaded.set(true);
      })
      .catch((e) =>
        this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 }),
      )
      .finally(() => turn === this.turn && this.loading.set(false));
  }

  /** Tipos cuyo contenido se puede retirar al resolver el reporte. */
  protected readonly removable = [
    'ACTIVITY',
    'COMMENT',
    'POST',
    'REVIEW',
    'LISTING',
    'ITEM',
    'LIST',
  ];
  /** De estos se oculta en lugar de borrar (items rechazados, listas privadas). */
  protected readonly hides = ['ITEM', 'LIST'];

  protected async close(
    report: ReportView,
    resolved: boolean,
    resolution: string,
    removeContent = false,
    warnAuthor = false,
    suspendAuthor = false,
  ): Promise<void> {
    const hide = this.hides.includes(report.targetType);
    if (
      removeContent &&
      !(await this.dialogs.confirm(
        this.transloco.translate(
          hide ? 'admin.reports.hideConfirm' : 'admin.reports.removeConfirm',
        ),
        { danger: !hide },
      ))
    )
      return;
    if (
      suspendAuthor &&
      !(await this.dialogs.confirm(
        this.transloco.translate('admin.reports.suspendConfirm', { user: report.targetAuthor }),
        { danger: true },
      ))
    )
      return;
    const body = {
      resolution: resolution.trim() || undefined,
      removeContent: removeContent || undefined,
      warnAuthor: resolved && warnAuthor ? true : undefined,
      suspendAuthor: resolved && suspendAuthor ? true : undefined,
    };
    (resolved
      ? this.api.invoke(resolveReport, { id: report.id, body })
      : this.api.invoke(dismissReport, { id: report.id, body })
    )
      .then(() => {
        this.snack.open(
          this.transloco.translate(resolved ? 'admin.reports.resolved' : 'admin.reports.dismissed'),
          undefined,
          {
            duration: 3000,
          },
        );
        this.recount();
      })
      .catch((e) =>
        this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 }),
      );
  }

  protected mark(id: string, on: boolean): void {
    this.marked.update((m) => {
      const next = new Set(m);
      if (on) next.add(id);
      else next.delete(id);
      return next;
    });
  }

  protected markAll(on: boolean): void {
    this.marked.set(on ? new Set(this.reports().map((r) => r.id)) : new Set());
  }

  /** Resolver (y quizá retirar el contenido) o descartar los reportes marcados. */
  protected async bulk(action: 'RESOLVE' | 'DISMISS', removeContent: boolean): Promise<void> {
    const ids = [...this.marked()];
    const key =
      action === 'DISMISS'
        ? 'admin.reports.bulkDismissConfirm'
        : removeContent
          ? 'admin.reports.bulkRemoveConfirm'
          : 'admin.reports.bulkResolveConfirm';
    if (
      !(await this.dialogs.confirm(this.transloco.translate(key, { count: ids.length }), {
        danger: removeContent,
      }))
    )
      return;
    this.busy.set(true);
    try {
      const results = await this.api.invoke(bulkCloseReports, {
        body: { ids, action, removeContent },
      });
      this.snack.open(bulkSummary(this.transloco, results), undefined, { duration: 5000 });
      this.recount();
    } catch (e) {
      this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 });
    } finally {
      this.busy.set(false);
    }
  }
}
