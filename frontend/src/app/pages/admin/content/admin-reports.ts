import { Component, inject, OnInit, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../../api/api';
import { dismissReport, listReports, resolveReport } from '../../../api/functions';
import { ReportView } from '../../../api/models/report-view';
import { LanguageService } from '../../../core/i18n/language.service';
import { problemKey } from '../../../core/errors/problem';
import { Dialogs } from '../../../shared/dialogs';

type Filter = 'open' | 'closed';

/** Reportes de usuarios (/admin/reports): revisar el contenido y resolver o descartar. */
@Component({
  selector: 'hc-admin-reports',
  imports: [
    DatePipe,
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatCardModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.reports.title') }}</h1>
      <mat-button-toggle-group [value]="filter()" (change)="filter.set($event.value); load()">
        <mat-button-toggle value="open">{{ t('admin.reports.open') }}</mat-button-toggle>
        <mat-button-toggle value="closed">{{ t('admin.reports.closed') }}</mat-button-toggle>
      </mat-button-toggle-group>
      @if (loaded() && reports().length === 0) {
        <p class="notice info">{{ t('admin.reports.empty') }}</p>
      }
      @for (r of reports(); track r.id) {
        <mat-card appearance="outlined" class="report">
          <mat-card-content>
            <div class="top">
              <span class="chip">{{ t('admin.reports.types.' + r.targetType) }}</span>
              @switch (r.targetType) {
                @case ('ITEM') {
                  @if (r.targetHobby) {
                    <a [routerLink]="['/h', r.targetHobby, 'items', r.targetId]">{{ r.targetLabel || r.targetId }}</a>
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
                  @if (r.targetPath) {
                    <a [routerLink]="r.targetPath.split('#')[0]" [fragment]="r.targetPath.split('#')[1]">«{{ r.targetLabel }}»</a>
                  } @else {
                    <span>{{ r.targetId }}</span>
                  }
                }
                @case ('LISTING') {
                  @if (r.targetPath) {
                    <a [routerLink]="r.targetPath">«{{ r.targetLabel }}»</a>
                  } @else {
                    <span>{{ r.targetId }}</span>
                  }
                }
                @case ('REVIEW') {
                  @if (r.targetPath) {
                    <a [routerLink]="r.targetPath.split('#')[0]" [fragment]="r.targetPath.split('#')[1]">«{{ r.targetLabel }}»</a>
                  } @else {
                    <span>{{ r.targetId }}</span>
                  }
                }
                @case ('ACTIVITY') {
                  <a [routerLink]="['/activity', r.targetId]">{{ r.targetLabel || r.targetId }}</a>
                }
                @case ('COMMENT') {
                  @if (r.targetParentId) {
                    <a [routerLink]="['/activity', r.targetParentId]">«{{ r.targetLabel }}»</a>
                  } @else {
                    <span>{{ r.targetId }}</span>
                  }
                }
              }
              <span class="spacer"></span>
              <span class="meta">{{ r.createdAt | date: 'short' : undefined : language.current() }}</span>
            </div>
            <p>
              <strong>{{ t('report.reasons.' + r.reason) }}</strong>
              @if (r.reporter) {
                · {{ t('admin.reports.by', { user: r.reporter }) }}
              }
            </p>
            @if (r.details) {
              <p class="details">{{ r.details }}</p>
            }
            @if (filter() === 'open') {
              <div class="actions">
                <mat-form-field subscriptSizing="dynamic" class="note">
                  <mat-label>{{ t('admin.reports.resolution') }}</mat-label>
                  <input #note matInput maxlength="1000" />
                </mat-form-field>
                <button mat-flat-button (click)="close(r, true, note.value)"><mat-icon>check</mat-icon>{{ t('admin.reports.resolve') }}</button>
                @if (removable.includes(r.targetType) && r.targetLabel) {
                  <button mat-stroked-button class="danger" (click)="close(r, true, note.value, true)">
                    <mat-icon>delete</mat-icon>{{ t('admin.reports.resolveAndRemove') }}
                  </button>
                }
                <button mat-button (click)="close(r, false, note.value)"><mat-icon>close</mat-icon>{{ t('admin.reports.dismiss') }}</button>
              </div>
            } @else {
              <p class="meta">{{ t('admin.reports.statuses.' + r.status) }}{{ r.resolution ? ' — ' + r.resolution : '' }}</p>
            }
          </mat-card-content>
        </mat-card>
      }
    </ng-container>
  `,
  styles: `
    mat-button-toggle-group {
      margin-bottom: 16px;
    }
    .report {
      margin-bottom: 12px;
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
      border-radius: 8px;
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
export class AdminReports implements OnInit {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  protected readonly language = inject(LanguageService);
  private readonly dialogs = inject(Dialogs);

  protected readonly filter = signal<Filter>('open');
  protected readonly reports = signal<ReportView[]>([]);
  protected readonly loaded = signal(false);

  ngOnInit(): void {
    this.load();
  }

  protected load(): void {
    const status: ('OPEN' | 'IN_REVIEW' | 'RESOLVED' | 'DISMISSED')[] =
      this.filter() === 'open' ? ['OPEN', 'IN_REVIEW'] : ['RESOLVED', 'DISMISSED'];
    this.api.invoke(listReports, { status, size: 50 }).then((p) => {
      this.reports.set(p.content);
      this.loaded.set(true);
    });
  }

  /** Tipos cuyo contenido se puede borrar al resolver el reporte. */
  protected readonly removable = ['ACTIVITY', 'COMMENT', 'POST', 'REVIEW', 'LISTING'];

  protected async close(report: ReportView, resolved: boolean, resolution: string, removeContent = false): Promise<void> {
    if (removeContent && !(await this.dialogs.confirm(this.transloco.translate('admin.reports.removeConfirm'), { danger: true }))) return;
    const body = { resolution: resolution.trim() || undefined, removeContent: removeContent || undefined };
    (resolved
      ? this.api.invoke(resolveReport, { id: report.id, body })
      : this.api.invoke(dismissReport, { id: report.id, body })
    )
      .then(() => {
        this.snack.open(this.transloco.translate(resolved ? 'admin.reports.resolved' : 'admin.reports.dismissed'), undefined, {
          duration: 3000,
        });
        this.load();
      })
      .catch((e) => this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 }));
  }
}
