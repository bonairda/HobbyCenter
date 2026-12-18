import { KeepTab } from '../../../shared/back-link';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTabsModule } from '@angular/material/tabs';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../../api/api';
import { createTheme } from '../../../api/fn/admin-widgets-controller/create-theme';
import { deleteDashboardTemplate } from '../../../api/fn/dashboards-controller/delete-dashboard-template';
import { listAdminDashboardTemplates } from '../../../api/fn/dashboards-controller/list-admin-dashboard-templates';
import { listAdminThemes } from '../../../api/fn/admin-widgets-controller/list-admin-themes';
import { listWidgetDefinitions } from '../../../api/fn/admin-widgets-controller/list-widget-definitions';
import { updateDashboardTemplate } from '../../../api/fn/dashboards-controller/update-dashboard-template';
import { updateTheme } from '../../../api/fn/admin-widgets-controller/update-theme';
import { updateWidgetDefinition } from '../../../api/fn/admin-widgets-controller/update-widget-definition';
import { AdminThemeView } from '../../../api/models/admin-theme-view';
import { AdminWidgetView } from '../../../api/models/admin-widget-view';
import { TemplateView } from '../../../api/models/template-view';
import { AuthService } from '../../../core/auth/auth.service';
import { problemKey } from '../../../core/errors/problem';
import { I18nInput } from '../../../shared/i18n-input';
import { Dialogs } from '../../../shared/dialogs';

/** Tema en edición: cada token se edita con su control y se juntan al guardar. */
interface EditTheme extends AdminThemeView {
  accent: string;
  /** Superficie propia de los widgets (claro y oscuro). */
  useSurface: boolean;
  surface: string;
  surfaceDark: string;
  radius: number | null;
  filled: boolean;
  isNew?: boolean;
}

/**
 * Widgets y temas (/admin/widgets): catálogo de widgets (nombre, tamaños, feature,
 * activo), temas de dashboard y moderación de plantillas compartidas.
 */
@Component({
  selector: 'hc-admin-widgets',
  imports: [
    KeepTab,
    FormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSlideToggleModule,
    MatTabsModule,
    TranslocoDirective,
    I18nInput,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.widgets.title') }}</h1>
      <mat-tab-group hcKeepTab animationDuration="0ms">
        <mat-tab [label]="t('admin.widgets.widgets')">
          <p class="muted">{{ t('admin.widgets.widgetsLead') }}</p>
          @for (w of widgets(); track w.code) {
            <div class="row">
              <div class="code">
                <strong>{{ w.code }}</strong>
                <small>{{ w.moduleCode || t('admin.widgets.noModule') }}</small>
              </div>
              <hc-i18n-input [label]="t('admin.widgets.name')" [(value)]="w.name" />
              <div class="sizes">
                <mat-form-field subscriptSizing="dynamic">
                  <mat-label>{{ t('admin.widgets.defaultSize') }}</mat-label>
                  <input
                    matInput
                    [(ngModel)]="w.defaultW"
                    [attr.aria-label]="t('admin.widgets.defaultSizeCols')"
                    type="number"
                    min="1"
                    max="12"
                    [disabled]="!canWrite"
                  />
                  <span matTextSuffix>× </span>
                </mat-form-field>
                <mat-form-field subscriptSizing="dynamic">
                  <input
                    matInput
                    [(ngModel)]="w.defaultH"
                    [attr.aria-label]="t('admin.widgets.defaultSizeRows')"
                    type="number"
                    min="1"
                    max="6"
                    [disabled]="!canWrite"
                  />
                </mat-form-field>
                <mat-form-field subscriptSizing="dynamic">
                  <mat-label>{{ t('admin.widgets.minSize') }}</mat-label>
                  <input
                    matInput
                    [(ngModel)]="w.minW"
                    [attr.aria-label]="t('admin.widgets.minSizeCols')"
                    type="number"
                    min="1"
                    max="12"
                    [disabled]="!canWrite"
                  />
                  <span matTextSuffix>× </span>
                </mat-form-field>
                <mat-form-field subscriptSizing="dynamic">
                  <input
                    matInput
                    [(ngModel)]="w.minH"
                    [attr.aria-label]="t('admin.widgets.minSizeRows')"
                    type="number"
                    min="1"
                    max="6"
                    [disabled]="!canWrite"
                  />
                </mat-form-field>
              </div>
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('admin.widgets.feature') }}</mat-label>
                <input matInput [(ngModel)]="w.requiredFeature" [disabled]="!canWrite" />
              </mat-form-field>
              <mat-slide-toggle [(ngModel)]="w.active" [disabled]="!canWrite">{{
                t('admin.widgets.active')
              }}</mat-slide-toggle>
              @if (canWrite) {
                <button mat-stroked-button (click)="saveWidget(w)">{{ t('common.save') }}</button>
              }
            </div>
          }
        </mat-tab>

        <mat-tab [label]="t('admin.widgets.themes')">
          <p class="muted">{{ t('admin.widgets.themesLead') }}</p>
          @for (th of themes(); track th.code) {
            <div class="row">
              <div class="code">
                @if (th.isNew) {
                  <mat-form-field subscriptSizing="dynamic">
                    <mat-label>{{ t('admin.widgets.code') }}</mat-label>
                    <input matInput [(ngModel)]="th.code" maxlength="50" />
                  </mat-form-field>
                } @else {
                  <strong>{{ th.code }}</strong>
                }
              </div>
              <hc-i18n-input [label]="t('admin.widgets.name')" [(value)]="th.name" />
              <label class="color">
                <input
                  type="color"
                  [(ngModel)]="th.accent"
                  [disabled]="!canWrite || th.code === 'DEFAULT'"
                />
                {{ th.code === 'DEFAULT' ? t('admin.widgets.hobbyColor') : th.accent }}
              </label>
              @if (th.code !== 'DEFAULT') {
                <label class="color">
                  <input type="checkbox" [(ngModel)]="th.useSurface" [disabled]="!canWrite" />
                  <input
                    type="color"
                    [(ngModel)]="th.surface"
                    [disabled]="!canWrite || !th.useSurface"
                  />
                  <input
                    type="color"
                    [(ngModel)]="th.surfaceDark"
                    [disabled]="!canWrite || !th.useSurface"
                  />
                  {{ t('admin.widgets.surface') }}
                </label>
                <mat-form-field subscriptSizing="dynamic" class="small">
                  <mat-label>{{ t('admin.widgets.radius') }}</mat-label>
                  <input
                    matInput
                    type="number"
                    min="0"
                    max="28"
                    [(ngModel)]="th.radius"
                    [disabled]="!canWrite"
                  />
                </mat-form-field>
                <mat-slide-toggle [(ngModel)]="th.filled" [disabled]="!canWrite">{{
                  t('admin.widgets.filledHeader')
                }}</mat-slide-toggle>
              }
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('admin.widgets.feature') }}</mat-label>
                <input matInput [(ngModel)]="th.requiredFeature" [disabled]="!canWrite" />
              </mat-form-field>
              <mat-slide-toggle [(ngModel)]="th.active" [disabled]="!canWrite">{{
                t('admin.widgets.active')
              }}</mat-slide-toggle>
              @if (canWrite) {
                <button mat-stroked-button (click)="saveTheme(th)">{{ t('common.save') }}</button>
              }
            </div>
          }
          @if (canWrite) {
            <button mat-button (click)="newTheme()">
              <mat-icon>add</mat-icon>{{ t('admin.widgets.newTheme') }}
            </button>
          }
        </mat-tab>

        <mat-tab [label]="t('admin.widgets.templates')">
          <p class="muted">{{ t('admin.widgets.templatesLead') }}</p>
          @for (tp of templates(); track tp.id) {
            <div class="row">
              <div class="code grow">
                <strong>{{ tp.name }}</strong>
                <small>
                  {{ tp.system ? t('admin.widgets.system') : '@' + tp.authorUsername }}
                  @if (tp.hobby) {
                    · {{ tp.hobby }}
                  }
                  · {{ tp.widgets.join(', ') }}
                </small>
              </div>
              @if (tp.pendingReview) {
                <span class="pending">{{ t('admin.widgets.pendingReview') }}</span>
                @if (canWrite) {
                  <button mat-flat-button (click)="setPublic(tp, true)">
                    {{ t('admin.widgets.approve') }}
                  </button>
                }
              }
              <mat-slide-toggle
                [checked]="tp.isPublic"
                (change)="setPublic(tp, $event.checked)"
                [disabled]="!canWrite"
              >
                {{ t('admin.widgets.public') }}
              </mat-slide-toggle>
              @if (canWrite && !tp.system) {
                <button
                  mat-icon-button
                  (click)="deleteTemplate(tp)"
                  [attr.aria-label]="t('common.delete')"
                >
                  <mat-icon>delete</mat-icon>
                </button>
              }
            </div>
          } @empty {
            <p class="muted">{{ t('admin.widgets.noTemplates') }}</p>
          }
        </mat-tab>
      </mat-tab-group>
    </ng-container>
  `,
  styles: `
    .pending {
      padding: 2px 8px;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
      font: var(--mat-sys-label-medium);
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 16px;
      padding: 12px 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .code {
      display: flex;
      flex-direction: column;
      width: 180px;
      small {
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .grow {
      flex: 1;
      min-width: 220px;
    }
    hc-i18n-input {
      min-width: 260px;
    }
    .sizes {
      display: flex;
      gap: 4px;
      mat-form-field {
        width: 96px;
      }
    }
    .color {
      display: flex;
      align-items: center;
      gap: 8px;
      min-width: 140px;
    }
  `,
})
export class AdminWidgets implements OnInit {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly canWrite = inject(AuthService).hasPermission('config.write');
  private readonly dialogs = inject(Dialogs);
  protected readonly widgets = signal<AdminWidgetView[]>([]);
  protected readonly themes = signal<EditTheme[]>([]);
  protected readonly templates = signal<TemplateView[]>([]);

  ngOnInit(): void {
    this.api.invoke(listWidgetDefinitions).then((w) => this.widgets.set(w.map((x) => ({ ...x }))));
    this.loadThemes();
    this.api.invoke(listAdminDashboardTemplates).then((t) => this.templates.set(t));
  }

  private loadThemes(): void {
    this.api.invoke(listAdminThemes).then((ts) =>
      this.themes.set(
        ts.map((x) => ({
          ...x,
          accent: String(x.tokens['accent'] ?? '#6750a4'),
          useSurface: x.tokens['surface'] != null,
          surface: String(x.tokens['surface'] ?? '#fffbfe'),
          surfaceDark: String(x.tokens['surfaceDark'] ?? '#1d1b20'),
          radius: x.tokens['radius'] != null ? Number(x.tokens['radius']) : null,
          filled: x.tokens['header'] === 'filled',
        })),
      ),
    );
  }

  protected saveWidget(w: AdminWidgetView): void {
    this.api
      .invoke(updateWidgetDefinition, {
        code: w.code,
        body: {
          name: w.name,
          requiredFeature: w.requiredFeature || undefined,
          defaultW: Number(w.defaultW),
          defaultH: Number(w.defaultH),
          minW: Number(w.minW),
          minH: Number(w.minH),
          active: w.active,
        },
      })
      .then(() => this.saved())
      .catch((e) => this.error(e));
  }

  protected newTheme(): void {
    this.themes.update((ts) => [
      ...ts,
      {
        code: '',
        name: { es: '' },
        tokens: {},
        active: true,
        accent: '#6750a4',
        useSurface: false,
        surface: '#fffbfe',
        surfaceDark: '#1d1b20',
        radius: null,
        filled: false,
        isNew: true,
      },
    ]);
  }

  protected saveTheme(th: EditTheme): void {
    const body = {
      code: th.code.trim().toUpperCase(),
      name: th.name,
      tokens: th.code === 'DEFAULT' ? {} : this.tokens(th),
      requiredFeature: th.requiredFeature || undefined,
      active: th.active,
    };
    const call = th.isNew
      ? this.api.invoke(createTheme, { body })
      : this.api.invoke(updateTheme, { code: th.code, body });
    call
      .then(() => {
        this.saved();
        this.loadThemes();
      })
      .catch((e) => this.error(e));
  }

  protected setPublic(tp: TemplateView, isPublic: boolean): void {
    this.api
      .invoke(updateDashboardTemplate, { id: tp.id, body: { isPublic } })
      .then((updated) =>
        this.templates.update((ts) => ts.map((x) => (x.id === tp.id ? updated : x))),
      )
      .catch((e) => this.error(e));
  }

  protected async deleteTemplate(tp: TemplateView): Promise<void> {
    if (
      !(await this.dialogs.confirm(
        this.i18n.translate('admin.widgets.deleteTemplateConfirm', { name: tp.name }),
        { danger: true },
      ))
    )
      return;
    this.api
      .invoke(deleteDashboardTemplate, { id: tp.id })
      .then(() => this.templates.update((ts) => ts.filter((x) => x.id !== tp.id)))
      .catch((e) => this.error(e));
  }

  private saved(): void {
    this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2000 });
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }

  /** Tokens del tema a partir de los controles del editor. */
  private tokens(th: EditTheme): Record<string, unknown> {
    const tokens: Record<string, unknown> = { accent: th.accent };
    if (th.useSurface) {
      tokens['surface'] = th.surface;
      tokens['surfaceDark'] = th.surfaceDark;
    }
    if (th.radius != null && String(th.radius) !== '')
      tokens['radius'] = Math.max(0, Math.min(28, Math.round(Number(th.radius))));
    if (th.filled) tokens['header'] = 'filled';
    return tokens;
  }
}
