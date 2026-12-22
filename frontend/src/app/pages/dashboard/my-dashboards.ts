import { Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { createDashboard } from '../../api/fn/dashboards-controller/create-dashboard';
import { listActiveHobbies } from '../../api/fn/public-config-controller/list-active-hobbies';
import { listDashboardTemplates } from '../../api/fn/dashboards-controller/list-dashboard-templates';
import { listSharedDashboards } from '../../api/fn/dashboards-controller/list-shared-dashboards';
import { listMyDashboards } from '../../api/fn/dashboards-controller/list-my-dashboards';
import { CreateDashboardRequest } from '../../api/models/create-dashboard-request';
import { SharedDashboardView } from '../../api/models/shared-dashboard-view';
import { DashboardSummaryView } from '../../api/models/dashboard-summary-view';
import { TemplateView } from '../../api/models/template-view';
import { problemKey } from '../../core/errors/problem';
import { NavigationService } from '../../core/navigation/navigation.service';
import { LanguageService } from '../../core/i18n/language.service';

/** Mis dashboards (/dashboards): listado y alta, vacío o desde una plantilla. */
@Component({
  selector: 'hc-my-dashboards',
  imports: [
    DatePipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('dashboard.title') }}</h1>
      <p class="lead">{{ t('dashboard.lead') }}</p>

      <div class="list">
        @for (d of dashboards(); track d.id) {
          <mat-card appearance="outlined">
            <mat-card-content>
              <a class="name" [routerLink]="['/dashboards', d.id]">
                <mat-icon>dashboard</mat-icon>{{ d.name }}
              </a>
              <div class="meta">
                @if (d.isDefault) {
                  <span class="tag">{{ t('dashboard.defaultTag') }}</span>
                }
                <span class="tag">{{
                  t(d.visibility === 'PUBLIC' ? 'dashboard.publicTag' : 'dashboard.privateTag')
                }}</span>
                <span
                  >{{ d.hobbyName || t('dashboard.allHobbies')
                  }}{{ d.partName ? ' · ' + d.partName : '' }}</span
                >
                <span>· {{ t('dashboard.widgetCount', { count: d.widgetCount }) }}</span>
              </div>
              @if (d.updatedAt) {
                <div class="date">
                  {{ d.updatedAt | date: 'mediumDate' : undefined : language.current() }}
                </div>
              }
            </mat-card-content>
            <mat-card-actions>
              <a mat-button [routerLink]="['/d', d.id]">{{ t('dashboard.view') }}</a>
              <a mat-button [routerLink]="['/dashboards', d.id]">{{ t('dashboard.edit') }}</a>
            </mat-card-actions>
          </mat-card>
        } @empty {
          <p class="lead">{{ t('dashboard.none') }}</p>
        }
      </div>

      @if (shared().length) {
        <h2 class="section">{{ t('dashboard.shared') }}</h2>
        <p class="lead under">{{ t('dashboard.sharedLead') }}</p>
        <div class="list">
          @for (d of shared(); track d.id) {
            <mat-card appearance="outlined">
              <mat-card-content>
                <a class="name" [routerLink]="['/d', d.id]">
                  <mat-icon>dashboard_customize</mat-icon>{{ d.name }}
                </a>
                <div class="meta">
                  <a [routerLink]="['/u', d.ownerUsername]">{{ d.ownerDisplayName }}</a>
                  <span>· {{ d.hobbyName || t('dashboard.allHobbies') }}</span>
                </div>
                <div class="date">{{ d.widgets.join(' · ') }}</div>
              </mat-card-content>
              <mat-card-actions>
                <a mat-button [routerLink]="['/d', d.id]">{{ t('dashboard.view') }}</a>
                <button mat-button (click)="use(d)">{{ t('dashboard.use') }}</button>
              </mat-card-actions>
            </mat-card>
          }
        </div>
      }

      <h2 class="section">{{ t('dashboard.create') }}</h2>
      <form class="create" (ngSubmit)="create()">
        <mat-form-field>
          <mat-label>{{ t('dashboard.name') }}</mat-label>
          <input matInput name="name" [(ngModel)]="name" maxlength="80" required />
        </mat-form-field>
        <mat-form-field>
          <mat-label>{{ t('dashboard.hobby') }}</mat-label>
          <mat-select
            name="hobby"
            [(ngModel)]="hobby"
            (ngModelChange)="part.set(''); loadTemplates()"
          >
            <mat-option value="">{{ t('dashboard.allHobbies') }}</mat-option>
            @for (h of hobbies(); track h.slug) {
              <mat-option [value]="h.slug">{{ h.name }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        @if (parts().length) {
          <mat-form-field>
            <mat-label>{{ t('dashboard.category') }}</mat-label>
            <mat-select name="part" [(ngModel)]="part">
              <mat-option value="">{{ t('dashboard.allCategories') }}</mat-option>
              @for (p of parts(); track p.code) {
                <mat-option [value]="p.code">{{ p.label }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
        }
        <mat-form-field>
          <mat-label>{{ t('dashboard.template') }}</mat-label>
          <mat-select name="template" [(ngModel)]="templateId">
            <mat-option value="">{{ t('dashboard.blank') }}</mat-option>
            @for (tp of templates(); track tp.id) {
              <mat-option [value]="tp.id">
                {{ tp.name }}
                @if (tp.authorUsername) {
                  <small>· {{ '@' + tp.authorUsername }}</small>
                }
              </mat-option>
            }
          </mat-select>
          @if (selectedTemplate(); as tp) {
            <mat-hint>{{ tp.description }}</mat-hint>
          }
        </mat-form-field>
        <button mat-flat-button type="submit" [disabled]="!name().trim()">
          {{ t('dashboard.createAction') }}
        </button>
      </form>
    </ng-container>
  `,
  styles: `
    .lead {
      color: var(--mat-sys-on-surface-variant);
      margin: -8px 0 16px;
    }
    .under {
      margin-top: 0;
    }
    .list {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
      gap: 12px;
      margin-bottom: 32px;
    }
    .name {
      display: flex;
      align-items: center;
      gap: 8px;
      font: var(--mat-sys-title-medium);
      color: inherit;
      text-decoration: none;
    }
    .meta {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
      align-items: center;
      margin-top: 8px;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .tag {
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
    .date {
      margin-top: 4px;
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .section {
      font: var(--mat-sys-title-large);
      margin: 0 0 12px;
    }
    .create {
      display: flex;
      flex-wrap: wrap;
      gap: 0 12px;
      align-items: baseline;
      mat-form-field {
        width: 240px;
      }
    }
  `,
})
export class MyDashboards {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly navigation = inject(NavigationService);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  protected readonly language = inject(LanguageService);

  protected readonly dashboards = signal<DashboardSummaryView[]>([]);
  /** Los públicos de otras personas (ADR-200). */
  protected readonly shared = signal<SharedDashboardView[]>([]);
  protected readonly templates = signal<TemplateView[]>([]);
  protected readonly hobbies = signal<{ slug: string; name: string }[]>([]);
  protected readonly name = signal('');
  protected readonly hobby = signal('');
  protected readonly templateId = signal('');
  /** Categoría del hobby (ADR-245); '' = todas. */
  protected readonly part = signal('');
  protected readonly parts = computed(
    () => this.navigation.nav().hobbies.find((h) => h.slug === this.hobby())?.parts ?? [],
  );

  ngOnInit(): void {
    this.api.invoke(listMyDashboards).then((d) => this.dashboards.set(d));
    this.api
      .invoke(listSharedDashboards, {})
      .then((d) => this.shared.set(d))
      .catch(() => undefined);
    this.api
      .invoke(listActiveHobbies)
      .then((hs) =>
        this.hobbies.set(hs.filter((h) => !h.hidden).map((h) => ({ slug: h.slug, name: h.name }))),
      );
    this.loadTemplates();
  }

  protected selectedTemplate(): TemplateView | undefined {
    return this.templates().find((t) => t.id === this.templateId());
  }

  protected loadTemplates(): void {
    this.api.invoke(listDashboardTemplates, { hobby: this.hobby() || undefined }).then((t) => {
      this.templates.set(t);
      if (!t.some((x) => x.id === this.templateId())) this.templateId.set('');
    });
  }

  protected create(): void {
    this.make({
      name: this.name().trim(),
      hobby: this.hobby() || undefined,
      part: this.part() || undefined,
      templateId: this.templateId() || undefined,
    });
  }

  protected use(d: SharedDashboardView): void {
    this.make({ name: d.name, copyOf: d.id });
  }

  private make(body: CreateDashboardRequest): void {
    this.api
      .invoke(createDashboard, { body })
      .then((d) => this.router.navigate(['/dashboards', d.id]))
      .catch((e) =>
        this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 4000 }),
      );
  }
}
