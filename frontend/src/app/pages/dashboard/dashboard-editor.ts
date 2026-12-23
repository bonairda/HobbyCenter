import { Component, computed, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { CdkDragDrop, DragDropModule, moveItemInArray } from '@angular/cdk/drag-drop';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule } from '@angular/material/menu';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { deleteDashboard } from '../../api/fn/dashboards-controller/delete-dashboard';
import { getMyDashboard } from '../../api/fn/dashboards-controller/get-my-dashboard';
import { listActiveHobbies } from '../../api/fn/public-config-controller/list-active-hobbies';
import { listThemes } from '../../api/fn/dashboards-controller/list-themes';
import { listWidgetTrackingStates } from '../../api/fn/dashboards-controller/list-widget-tracking-states';
import { listWidgets } from '../../api/fn/dashboards-controller/list-widgets';
import { previewWidget } from '../../api/fn/dashboards-controller/preview-widget';
import { saveDashboard } from '../../api/fn/dashboards-controller/save-dashboard';
import { shareDashboardAsTemplate } from '../../api/fn/dashboards-controller/share-dashboard-as-template';
import { DashboardView as DashboardModel } from '../../api/models/dashboard-view';
import { HobbyPartNav } from '../../api/models/hobby-part-nav';
import { StatusCountView } from '../../api/models/status-count-view';
import { ThemeOptionView } from '../../api/models/theme-option-view';
import { WidgetDataView } from '../../api/models/widget-data-view';
import { WidgetOptionView } from '../../api/models/widget-option-view';
import { problemKey } from '../../core/errors/problem';
import { NavigationService } from '../../core/navigation/navigation.service';
import { SECTION, Scope, isNested, scopesOf, widgetIcon } from './sections';
import { WidgetBody } from './widget-body';
import { MONEY_PERIODS } from '../../shared/money-period';
import { Dialogs } from '../../shared/dialogs';

/** Widget en edición. {@code key} identifica la tarjeta aunque aún no tenga id. */
interface EditWidget {
  key: number;
  id?: string;
  widget: string;
  name: string;
  w: number;
  h: number;
  config: Record<string, unknown>;
  data: WidgetDataView | null;
}

interface HobbyOption {
  slug: string;
  name: string;
}

const WIDTHS = [3, 4, 6, 8, 12];
/** Cada ancho, como parte de la fila: se entiende mejor que las columnas. */
const FRACTIONS: Record<number, string> = { 3: '¼', 4: '⅓', 6: '½', 8: '⅔', 12: '1' };
const HEIGHTS = [1, 2, 3, 4];

/**
 * Editor de un dashboard (/dashboards/:id): se arrastran las tarjetas para ordenarlas;
 * el servidor coloca cada una en el primer hueco libre (ADR-039), igual que la rejilla
 * de la vista. Los datos de cada widget se piden en modo vista previa.
 */
@Component({
  selector: 'hc-dashboard-editor',
  imports: [
    FormsModule,
    RouterLink,
    DragDropModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatMenuModule,
    MatProgressBarModule,
    MatSelectModule,
    MatSlideToggleModule,
    MatTooltipModule,
    TranslocoDirective,
    WidgetBody,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (loading()) {
        <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
      }
      @if (dashboard(); as d) {
        <header class="head">
          <h1 class="page-title">{{ t('dashboard.editTitle') }}</h1>
          <span class="spacer"></span>
          <a mat-button [routerLink]="['/d', d.id]"
            ><mat-icon>visibility</mat-icon>{{ t('dashboard.view') }}</a
          >
        </header>

        <section class="settings">
          <mat-form-field>
            <mat-label>{{ t('dashboard.name') }}</mat-label>
            <input matInput [(ngModel)]="name" maxlength="80" required />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('dashboard.hobby') }}</mat-label>
            <mat-select [ngModel]="hobby()" (ngModelChange)="changeHobby($event)">
              <mat-option value="">{{ t('dashboard.allHobbies') }}</mat-option>
              @for (h of hobbies(); track h.slug) {
                <mat-option [value]="h.slug">{{ h.name }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          @if (partsOf(hobby()).length) {
            <mat-form-field>
              <mat-label>{{ t('dashboard.category') }}</mat-label>
              <mat-select [ngModel]="part()" (ngModelChange)="changePart($event)">
                <mat-option value="">{{ t('dashboard.allCategories') }}</mat-option>
                @for (p of partsOf(hobby()); track p.code) {
                  <mat-option [value]="p.code">{{ p.label }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          }
          <mat-form-field>
            <mat-label>{{ t('dashboard.theme') }}</mat-label>
            <mat-select [(ngModel)]="theme">
              @for (th of themes(); track th.code) {
                <mat-option [value]="th.code" [disabled]="!th.available">
                  <span
                    class="swatch"
                    [style.background]="th.accent || 'var(--mat-sys-primary)'"
                  ></span
                  >{{ th.name }}
                  @if (!th.available) {
                    <mat-icon class="lock">workspace_premium</mat-icon>
                  }
                </mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-slide-toggle [(ngModel)]="isPublic">{{ t('dashboard.public') }}</mat-slide-toggle>
          <mat-checkbox [(ngModel)]="isDefault" [disabled]="d.isDefault">{{
            t('dashboard.default')
          }}</mat-checkbox>
        </section>
        @if (isPublic()) {
          <p class="hint"><mat-icon>public</mat-icon>{{ t('dashboard.publicHint') }}</p>
        }

        <div class="toolbar">
          <button mat-stroked-button [matMenuTriggerFor]="add" (click)="target.set(null)">
            <mat-icon>add</mat-icon>{{ t('dashboard.addWidget') }}
          </button>
          <mat-menu #add="matMenu">
            @for (o of plainOptions(); track o.code) {
              <button mat-menu-item (click)="addWidget(o)" [disabled]="!!o.unavailable">
                <mat-icon>{{ icon(o.code) }}</mat-icon><span>{{ o.name }}</span>
                @if (o.unavailable) {
                  <small class="reason">· {{ t('dashboard.unavailable.' + o.unavailable) }}</small>
                }
              </button>
            }
          </mat-menu>
          <button mat-stroked-button [matMenuTriggerFor]="addSectionMenu">
            <mat-icon>splitscreen</mat-icon>{{ t('dashboard.section.add') }}
          </button>
          <mat-menu #addSectionMenu="matMenu">
            <button mat-menu-item (click)="addSection()">
              <mat-icon>horizontal_rule</mat-icon>{{ t('dashboard.section.empty') }}
            </button>
            @for (h of splittable(); track h.slug) {
              <button mat-menu-item (click)="addSection(h.slug)">
                <mat-icon>category</mat-icon
                >{{
                  t(partsOf(h.slug).length ? 'dashboard.section.of' : 'dashboard.section.plain', h)
                }}
              </button>
            }
          </mat-menu>
          <span class="lead">{{
            t(hasSections() ? 'dashboard.section.hint' : 'dashboard.dragHint')
          }}</span>
        </div>

        <div
          class="grid"
          [class.sectioned]="hasSections()"
          cdkDropList
          cdkDropListOrientation="mixed"
          (cdkDropListDropped)="drop($event)"
          [style.--hc-accent]="accent()"
        >
          @for (w of widgets(); track w.key; let i = $index) {
            @if (w.widget === sectionCode) {
              @let scope = scopes()[i];
              <section class="widget heading" cdkDrag [class.nested]="nested(w)">
                <div class="bar">
                  <mat-icon cdkDragHandle class="handle" [matTooltip]="t('dashboard.drag')"
                    >drag_indicator</mat-icon
                  >
                  <h2>
                    {{ w.config['title'] || scopeName(scope) || t('dashboard.section.untitled') }}
                  </h2>
                  <button
                    mat-icon-button
                    [matMenuTriggerFor]="add"
                    (click)="target.set(w.key)"
                    [attr.aria-label]="t('dashboard.section.addHere')"
                    [matTooltip]="t('dashboard.section.addHere')"
                  >
                    <mat-icon>add</mat-icon>
                  </button>
                  <button
                    mat-icon-button
                    (click)="remove(w.key)"
                    [attr.aria-label]="t('dashboard.remove')"
                  >
                    <mat-icon>close</mat-icon>
                  </button>
                </div>
                <div class="config">
                  <mat-form-field subscriptSizing="dynamic">
                    <mat-label>{{ t('dashboard.section.title') }}</mat-label>
                    <input
                      matInput
                      maxlength="60"
                      [ngModel]="w.config['title']"
                      (ngModelChange)="configure(w, 'title', $event)"
                    />
                  </mat-form-field>
                  @if (!parentHobby(i)) {
                    <mat-form-field subscriptSizing="dynamic">
                      <mat-label>{{ t('dashboard.hobby') }}</mat-label>
                      <mat-select
                        [ngModel]="w.config['hobby'] ?? ''"
                        (ngModelChange)="scopeSection(w, { hobby: $event, part: '' })"
                      >
                        <mat-option value="">{{ t('dashboard.allHobbies') }}</mat-option>
                        @for (h of hobbies(); track h.slug) {
                          <mat-option [value]="h.slug">{{ h.name }}</mat-option>
                        }
                      </mat-select>
                    </mat-form-field>
                  }
                  @if (partsOf(scope.hobby).length) {
                    <mat-form-field subscriptSizing="dynamic">
                      <mat-label>{{ t('dashboard.category') }}</mat-label>
                      <mat-select
                        [ngModel]="w.config['part'] ?? ''"
                        (ngModelChange)="scopeSection(w, { part: $event })"
                      >
                        <mat-option value="">{{ t('dashboard.allCategories') }}</mat-option>
                        @for (p of partsOf(scope.hobby); track p.code) {
                          <mat-option [value]="p.code">{{ p.label }}</mat-option>
                        }
                      </mat-select>
                    </mat-form-field>
                  }
                  @if (canNest(i)) {
                    <mat-slide-toggle
                      [checked]="nested(w)"
                      (change)="scopeSection(w, { level: $event.checked ? 2 : 1 })"
                      >{{ t('dashboard.section.nested') }}</mat-slide-toggle
                    >
                  }
                </div>
              </section>
            } @else {
              <section
                class="widget"
                cdkDrag
                [style.grid-column]="'span ' + w.w"
                [style.grid-row]="'span ' + (configuring() === w.key ? max(w.h, 2) : w.h)"
              >
                <div class="bar">
                  <mat-icon cdkDragHandle class="handle" [matTooltip]="t('dashboard.drag')"
                    >drag_indicator</mat-icon
                  >
                  <mat-icon class="kind" aria-hidden="true">{{ icon(w.widget) }}</mat-icon>
                  <h2>{{ w.name }}</h2>
                  <button
                    mat-icon-button
                    [matMenuTriggerFor]="size"
                    [attr.aria-label]="t('dashboard.size')"
                  >
                    <mat-icon>aspect_ratio</mat-icon>
                  </button>
                  <mat-menu #size="matMenu">
                    <div class="size-menu" (click)="$event.stopPropagation()">
                      <span>{{ t('dashboard.width') }}</span>
                      <div>
                        @for (v of widths(w); track v) {
                          <button
                            mat-button
                            [class.on]="v === w.w"
                            [attr.aria-pressed]="v === w.w"
                            (click)="resize(w, v, w.h)"
                          >
                            {{ fraction(v) }}
                          </button>
                        }
                      </div>
                      <span>{{ t('dashboard.height') }}</span>
                      <div>
                        @for (v of heights(w); track v) {
                          <button
                            mat-button
                            [class.on]="v === w.h"
                            [attr.aria-pressed]="v === w.h"
                            (click)="resize(w, w.w, v)"
                          >
                            {{ v }}
                          </button>
                        }
                      </div>
                    </div>
                  </mat-menu>
                  @if (hasConfig(w)) {
                    <button
                      mat-icon-button
                      (click)="toggleConfig(w.key)"
                      [attr.aria-label]="t('dashboard.configure')"
                    >
                      <mat-icon>tune</mat-icon>
                    </button>
                  }
                  <button
                    mat-icon-button
                    (click)="remove(w.key)"
                    [attr.aria-label]="t('dashboard.remove')"
                  >
                    <mat-icon>close</mat-icon>
                  </button>
                </div>
                @if (configuring() === w.key) {
                  <div class="config">
                    @if ('limit' in schema(w)) {
                      @if (w.config['limit'] !== 0) {
                        <mat-form-field subscriptSizing="dynamic">
                          <mat-label>{{ t('dashboard.config.limit') }}</mat-label>
                          <input
                            matInput
                            type="number"
                            [min]="1"
                            [max]="limits(w).max"
                            [ngModel]="w.config['limit']"
                            (ngModelChange)="configure(w, 'limit', $event)"
                          />
                        </mat-form-field>
                      }
                      @if (limits(w).free) {
                        <mat-slide-toggle
                          [checked]="w.config['limit'] === 0"
                          (change)="patchLimit(w, $event.checked ? 0 : 6)"
                          >{{ t('dashboard.config.unlimited') }}</mat-slide-toggle
                        >
                      }
                    }
                    @if ('status' in schema(w)) {
                      <mat-form-field subscriptSizing="dynamic">
                        <mat-label>{{ t('dashboard.config.status') }}</mat-label>
                        <mat-select
                          [ngModel]="statusOf(w)"
                          (ngModelChange)="configure(w, 'status', $event)"
                        >
                          @for (s of statesFor(w); track s.code) {
                            <mat-option [value]="s.code">{{ s.label }}</mat-option>
                          }
                        </mat-select>
                      </mat-form-field>
                    }
                    @if ('period' in schema(w)) {
                      <mat-form-field subscriptSizing="dynamic">
                        <mat-label>{{ t('money.period') }}</mat-label>
                        <mat-select
                          [ngModel]="w.config['period'] ?? 'MONTH'"
                          (ngModelChange)="configure(w, 'period', $event)"
                        >
                          @for (p of moneyPeriods; track p) {
                            <mat-option [value]="p">{{ t('money.periods.' + p) }}</mat-option>
                          }
                        </mat-select>
                      </mat-form-field>
                    }
                    @if ('text' in schema(w)) {
                      <mat-form-field subscriptSizing="dynamic" class="wide">
                        <mat-label>{{ t('dashboard.config.text') }}</mat-label>
                        <textarea
                          matInput
                          rows="3"
                          maxlength="2000"
                          [ngModel]="w.config['text']"
                          (ngModelChange)="configure(w, 'text', $event)"
                        ></textarea>
                      </mat-form-field>
                    }
                  </div>
                } @else {
                  <hc-widget-body [data]="w.data" [rows]="w.h" [showStatus]="w.h > 1" />
                }
              </section>
            }
          } @empty {
            <p class="empty">{{ t('dashboard.emptyEditor') }}</p>
          }
        </div>

        <div class="save-bar">
          <button mat-flat-button (click)="save()" [disabled]="saving() || !name().trim()">
            <mat-icon>save</mat-icon>{{ t('dashboard.save') }}
          </button>
        </div>

        <section class="danger">
          <details>
            <summary>{{ t('dashboard.share.title') }}</summary>
            <p>{{ t('dashboard.share.lead') }}</p>
            <div class="share">
              <mat-form-field>
                <mat-label>{{ t('dashboard.share.name') }}</mat-label>
                <input matInput [(ngModel)]="shareName" maxlength="80" />
              </mat-form-field>
              <mat-form-field class="wide">
                <mat-label>{{ t('dashboard.share.description') }}</mat-label>
                <input matInput [(ngModel)]="shareDescription" maxlength="300" />
              </mat-form-field>
              <button mat-stroked-button (click)="share()" [disabled]="!shareName().trim()">
                {{ t('dashboard.share.action') }}
              </button>
            </div>
          </details>
          <button mat-button class="delete" (click)="remove_()">
            <mat-icon>delete</mat-icon>{{ t('dashboard.delete') }}
          </button>
        </section>
      }
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      align-items: center;
      gap: 8px;
      flex-wrap: wrap;
      h1 {
        margin: 0;
      }
    }
    .spacer {
      flex: 1;
    }
    .settings {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0 16px;
      margin-top: 16px;
      mat-form-field {
        width: 220px;
      }
    }
    .swatch {
      display: inline-block;
      width: 12px;
      height: 12px;
      border-radius: 50%;
      margin-right: 8px;
      vertical-align: middle;
    }
    .lock {
      font-size: 16px;
      height: 16px;
      width: 16px;
      margin-left: 4px;
    }
    .hint {
      display: flex;
      align-items: center;
      gap: 6px;
      margin: -8px 0 8px;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
      mat-icon {
        font-size: 18px;
        height: 18px;
        width: 18px;
      }
    }
    .toolbar {
      display: flex;
      align-items: center;
      gap: 16px;
      flex-wrap: wrap;
      margin: 8px 0 16px;
    }
    .lead,
    .reason {
      color: var(--mat-sys-on-surface-variant);
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(12, minmax(0, 1fr));
      /* Las de la vista (124px) más lo que ocupan de más los botones: se ve como va a quedar */
      grid-auto-rows: 144px;
      grid-auto-flow: row dense;
      gap: 12px;
    }
    .widget {
      display: flex;
      flex-direction: column;
      min-width: 0;
      padding: 4px 8px 12px 8px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      border: 1px dashed var(--mat-sys-outline-variant);
      border-top: 3px solid var(--hc-accent, var(--mat-sys-primary));
      hc-widget-body {
        flex: 1;
        min-height: 0;
        padding: 0 8px;
      }
    }
    /* La cabecera de una sección ocupa la fila entera: sin rellenar huecos por encima de ella */
    .grid.sectioned {
      grid-auto-flow: row;
    }
    .heading {
      grid-column: 1 / -1;
      align-self: end;
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      border-style: solid;
      h2 {
        font: var(--mat-sys-title-medium);
      }
      .config {
        align-items: center;
        overflow: visible;
        mat-form-field {
          flex: 1 1 160px;
          max-width: 260px;
        }
      }
      &.nested {
        margin-left: 24px;
        background: var(--mat-sys-surface-container-high);
        color: inherit;
      }
    }
    .bar {
      display: flex;
      align-items: center;
      h2 {
        flex: 1;
        min-width: 0;
        font: var(--mat-sys-title-small);
        margin: 0;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
      }
    }
    .kind {
      flex: none;
      width: 20px;
      height: 20px;
      margin-right: 6px;
      font-size: 20px;
      color: var(--mat-sys-on-surface-variant);
    }
    .handle {
      cursor: move;
      color: var(--mat-sys-on-surface-variant);
      margin: 0 4px;
    }
    .config {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      padding: 4px 8px;
      overflow: auto;
      mat-form-field {
        width: 160px;
      }
      .wide {
        width: 100%;
      }
    }
    .size-menu {
      padding: 8px 12px;
      span {
        font: var(--mat-sys-label-medium);
        color: var(--mat-sys-on-surface-variant);
      }
      div {
        display: flex;
        margin-bottom: 4px;
      }
      button {
        min-width: 36px;
      }
      .on {
        background: var(--mat-sys-secondary-container);
      }
    }
    .cdk-drag-preview {
      box-shadow: var(--mat-sys-level3);
    }
    .cdk-drag-placeholder {
      opacity: 0.35;
    }
    .cdk-drag-animating,
    .grid.cdk-drop-list-dragging .widget:not(.cdk-drag-placeholder) {
      transition: transform 200ms cubic-bezier(0, 0, 0.2, 1);
    }
    .empty {
      grid-column: 1 / -1;
      color: var(--mat-sys-on-surface-variant);
    }
    .danger {
      margin-top: 32px;
      display: flex;
      flex-direction: column;
      align-items: flex-start;
      gap: 16px;
      summary {
        cursor: pointer;
        font: var(--mat-sys-title-small);
      }
      p {
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .share {
      display: flex;
      flex-wrap: wrap;
      gap: 0 12px;
      align-items: baseline;
      .wide {
        min-width: 280px;
        flex: 1;
      }
    }
    .delete {
      color: var(--mat-sys-error);
    }
    @media (max-width: 719px) {
      .grid {
        grid-template-columns: 1fr;
        grid-auto-rows: auto;
      }
      .widget {
        grid-column: 1 / -1 !important;
        grid-row: auto !important;
        max-height: 420px;
      }
    }
  `,
})
export class DashboardEditor {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly navigation = inject(NavigationService);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);

  readonly id = input.required<string>();

  protected readonly loading = signal(true);
  protected readonly saving = signal(false);
  protected readonly dashboard = signal<DashboardModel | null>(null);
  protected readonly widgets = signal<EditWidget[]>([]);
  protected readonly options = signal<WidgetOptionView[]>([]);
  protected readonly themes = signal<ThemeOptionView[]>([]);
  protected readonly hobbies = signal<HobbyOption[]>([]);
  /** Estados para elegir, por hobby y categoría. */
  private readonly states = signal<Record<string, StatusCountView[]>>({});
  protected readonly configuring = signal<number | null>(null);

  protected readonly name = signal('');
  /** '' = todos los hobbies (mat-select no muestra la opción con valor null). */
  protected readonly hobby = signal('');
  /** Categoría del hobby (ADR-245); '' = todas. */
  protected readonly part = signal('');
  protected readonly theme = signal('DEFAULT');
  /** Sección a la que va lo que se añada; null = al final. */
  protected readonly target = signal<number | null>(null);
  protected readonly sectionCode = SECTION;
  protected readonly plainOptions = computed(() =>
    this.options().filter((o) => o.code !== SECTION),
  );
  protected readonly hasSections = computed(() => this.widgets().some((w) => w.widget === SECTION));
  protected readonly scopes = computed(() =>
    scopesOf(this.widgets(), { hobby: this.hobby(), part: this.part() }),
  );
  /** Hobbies de los que se puede añadir una sección: en el panel de uno, solo ese y si tiene categorías. */
  protected readonly splittable = computed(() =>
    this.hobby()
      ? this.hobbies().filter(
          (h) => h.slug === this.hobby() && !this.part() && this.partsOf(h.slug).length,
        )
      : this.hobbies(),
  );
  protected readonly isPublic = signal(false);
  protected readonly isDefault = signal(false);
  protected readonly shareName = signal('');
  protected readonly shareDescription = signal('');

  protected readonly accent = computed(
    () =>
      this.themes().find((t) => t.code === this.theme())?.accent ??
      this.dashboard()?.hobbyColor ??
      null,
  );

  private nextKey = 1;

  ngOnInit(): void {
    this.api.invoke(listThemes).then((t) => this.themes.set(t));
    this.api
      .invoke(listActiveHobbies)
      .then((hs) =>
        this.hobbies.set(hs.filter((h) => !h.hidden).map((h) => ({ slug: h.slug, name: h.name }))),
      );
    this.api
      .invoke(getMyDashboard, { id: this.id() })
      .then((d) => this.load(d))
      .catch(() => this.router.navigate(['/dashboards']))
      .finally(() => this.loading.set(false));
  }

  private load(d: DashboardModel): void {
    this.dashboard.set(d);
    this.name.set(d.name);
    this.hobby.set(d.hobby ?? '');
    this.part.set(d.part ?? '');
    this.theme.set(d.theme ?? 'DEFAULT');
    this.isPublic.set(d.visibility === 'PUBLIC');
    this.isDefault.set(d.isDefault);
    this.shareName.set(d.name);
    this.widgets.set(
      d.widgets.map((w) => ({
        key: this.nextKey++,
        id: w.id,
        widget: w.widget,
        name: w.name,
        w: w.w,
        h: w.h,
        config: { ...w.config },
        data: null,
      })),
    );
    this.loadCatalog();
    this.widgets().forEach((w) => this.preview(w.key));
  }

  /** Widgets y estados disponibles dependen del hobby del dashboard. */
  private loadCatalog(): void {
    const hobby = this.hobby() || undefined;
    this.api.invoke(listWidgets, { hobby }).then((o) => this.options.set(o));
  }

  protected partsOf(slug: string): HobbyPartNav[] {
    return this.navigation.nav().hobbies.find((h) => h.slug === slug)?.parts ?? [];
  }

  protected nested = isNested;

  /** Una subsección va dentro de otra: hace falta una de primer nivel antes. */
  protected canNest(i: number): boolean {
    return this.widgets()
      .slice(0, i)
      .some((w) => w.widget === SECTION && !isNested(w));
  }

  /** El hobby que ya impone lo de fuera (el panel o la sección de encima), si lo hay. */
  protected parentHobby(i: number): string {
    if (this.hobby() || !isNested(this.widgets()[i])) return this.hobby();
    const above = this.widgets()
      .slice(0, i)
      .map((w) => w.widget === SECTION && !isNested(w))
      .lastIndexOf(true);
    return above < 0 ? '' : this.scopes()[above].hobby;
  }

  protected scopeName(scope: Scope): string {
    return (
      this.partsOf(scope.hobby).find((p) => p.code === scope.part)?.label ??
      this.hobbies().find((h) => h.slug === scope.hobby)?.name ??
      ''
    );
  }

  /** Cambia de qué es una sección: lo que hay debajo pasa a enseñar eso. */
  protected scopeSection(w: EditWidget, change: Record<string, unknown>): void {
    this.rescoped(() => this.patch(w.key, { config: { ...w.config, ...change } }));
  }

  /** Vuelve a pedir solo los widgets a los que el cambio les ha movido el hobby o la categoría. */
  private rescoped(change: () => void): void {
    const of = () =>
      new Map(
        this.widgets().map((w, i) => {
          const s = this.scopes()[i];
          return [w.key, `${s.hobby}|${s.part}`];
        }),
      );
    const before = of();
    change();
    of().forEach((scope, key) => {
      if (before.get(key) !== scope) this.preview(key);
    });
  }

  private scopeOf(key: number): Scope {
    return (
      this.scopes()[this.widgets().findIndex((w) => w.key === key)] ?? {
        hobby: this.hobby(),
        part: this.part(),
      }
    );
  }

  /**
   * Una sección vacía o la de un hobby, con una subsección por cada categoría suya (un juego de cartas,
   * el anime y el manga…) para que nada se mezcle.
   */
  protected addSection(slug?: string): void {
    const own = this.hobby();
    const parts = slug ? this.partsOf(slug) : [];
    if (!own || !slug) this.push(this.section({ hobby: own ? '' : (slug ?? ''), level: 1 }));
    const summary = this.options().find((o) => o.code === 'RECENTLY_ADDED' && !o.unavailable);
    for (const p of parts) {
      this.push(this.section({ part: p.code, level: own ? 1 : 2 }));
      if (summary) this.addWidget(summary, null);
    }
    if (slug && !parts.length && summary) this.addWidget(summary, null);
  }

  private section(config: Record<string, unknown>): EditWidget {
    return {
      key: this.nextKey++,
      widget: SECTION,
      name: this.transloco.translate('dashboard.section.untitled'),
      w: 12,
      h: 1,
      config: { title: '', hobby: '', part: '', ...config },
      data: null,
    };
  }

  /** Al final o, si se indica, al final de esa sección. */
  private push(w: EditWidget, into: number | null = null): void {
    this.widgets.update((ws) => {
      const at = into === null ? -1 : ws.findIndex((x) => x.key === into);
      if (at < 0) return [...ws, w];
      const next = ws.findIndex((x, i) => i > at && x.widget === SECTION);
      return next < 0 ? [...ws, w] : [...ws.slice(0, next), w, ...ws.slice(next)];
    });
  }

  protected changeHobby(slug: string): void {
    this.hobby.set(slug);
    this.part.set('');
    this.loadCatalog();
    this.widgets().forEach((w) => this.preview(w.key));
  }

  protected changePart(part: string): void {
    this.rescoped(() => this.part.set(part));
  }

  protected statesFor(w: EditWidget): StatusCountView[] {
    const s = this.scopeOf(w.key);
    return this.states()[`${s.hobby}|${s.part}`] ?? [];
  }

  private loadStates(key: number): void {
    const { hobby, part } = this.scopeOf(key);
    const id = `${hobby}|${part}`;
    if (this.states()[id]) return;
    this.api
      .invoke(listWidgetTrackingStates, { hobby: hobby || undefined, part: part || undefined })
      .then((s) => this.states.update((all) => ({ ...all, [id]: s })));
  }

  /** El estado elegido en la lista; un código suelto de antes es el que está enseñando (ADR-172). */
  protected statusOf(w: EditWidget): string | undefined {
    const states = this.statesFor(w);
    const chosen = w.config['status'];
    return (
      states.find((s) => s.code === chosen) ?? states.find((s) => s.label === w.data?.statusLabel)
    )?.code;
  }

  protected readonly icon = widgetIcon;
  protected readonly max = Math.max;
  protected fraction = (columns: number): string => FRACTIONS[columns] ?? String(columns);
  protected readonly moneyPeriods = MONEY_PERIODS;

  protected schema(w: EditWidget): Record<string, unknown> {
    return this.options().find((o) => o.code === w.widget)?.configSchema ?? {};
  }

  protected hasConfig(w: EditWidget): boolean {
    return Object.keys(this.schema(w)).length > 0;
  }

  protected widths(w: EditWidget): number[] {
    const min = this.options().find((o) => o.code === w.widget)?.minW ?? 1;
    return WIDTHS.filter((v) => v >= min);
  }

  protected heights(w: EditWidget): number[] {
    const min = this.options().find((o) => o.code === w.widget)?.minH ?? 1;
    return HEIGHTS.filter((v) => v >= min);
  }

  protected addWidget(o: WidgetOptionView, into = this.target()): void {
    const config: Record<string, unknown> = {};
    Object.entries(o.configSchema).forEach(([k, spec]) => {
      const d = (spec as { default?: unknown }).default;
      if (d !== undefined) config[k] = d;
    });
    const key = this.nextKey++;
    this.push(
      { key, widget: o.code, name: o.name, w: o.defaultW, h: o.defaultH, config, data: null },
      into,
    );
    this.preview(key);
  }

  protected drop(e: CdkDragDrop<unknown>): void {
    const ws = [...this.widgets()];
    moveItemInArray(ws, e.previousIndex, e.currentIndex);
    this.rescoped(() => this.widgets.set(ws));
  }

  protected resize(w: EditWidget, width: number, height: number): void {
    this.patch(w.key, { w: width, h: height });
  }

  protected toggleConfig(key: number): void {
    const closing = this.configuring() === key;
    this.configuring.set(closing ? null : key);
    if (!closing) this.loadStates(key);
    if (closing) this.preview(key);
  }

  protected configure(w: EditWidget, field: string, value: unknown): void {
    const v =
      field === 'limit' ? Math.max(1, Math.min(this.limits(w).max, Number(value) || 1)) : value;
    this.patch(w.key, { config: { ...w.config, [field]: v } });
  }

  /** Hasta cuántos se pueden pedir y si se puede quitar el límite (0, ADR-196). */
  protected limits(w: EditWidget): { max: number; free: boolean } {
    const spec = this.schema(w)['limit'] as { min?: number; max?: number } | undefined;
    return { max: spec?.max ?? 12, free: spec?.min === 0 };
  }

  protected patchLimit(w: EditWidget, limit: number): void {
    this.patch(w.key, { config: { ...w.config, limit } });
  }

  protected remove(key: number): void {
    this.rescoped(() => this.widgets.update((ws) => ws.filter((w) => w.key !== key)));
  }

  private patch(key: number, change: Partial<EditWidget>): void {
    this.widgets.update((ws) => ws.map((w) => (w.key === key ? { ...w, ...change } : w)));
  }

  private preview(key: number): void {
    const w = this.widgets().find((x) => x.key === key);
    if (!w || w.widget === SECTION) return;
    const { hobby, part } = this.scopeOf(key);
    this.patch(key, { data: null });
    this.api
      .invoke(previewWidget, {
        body: {
          widget: w.widget,
          hobby: hobby || undefined,
          part: part || undefined,
          config: w.config,
        },
      })
      .then((data) => this.patch(key, { data }))
      .catch(() =>
        this.patch(key, { data: { widget: w.widget, state: 'UNAVAILABLE' } as WidgetDataView }),
      );
  }

  protected save(): void {
    const d = this.dashboard();
    if (!d) return;
    this.saving.set(true);
    this.configuring.set(null);
    this.api
      .invoke(saveDashboard, {
        id: d.id,
        body: {
          name: this.name().trim(),
          hobby: this.hobby() || undefined,
          part: this.part() || undefined,
          visibility: this.isPublic() ? 'PUBLIC' : 'PRIVATE',
          isDefault: this.isDefault(),
          theme: this.theme(),
          version: d.version,
          widgets: this.widgets().map((w) => ({
            id: w.id,
            widget: w.widget,
            w: w.w,
            h: w.h,
            config: w.config,
          })),
        },
      })
      .then((saved) => {
        this.load(saved);
        this.snack.open(this.transloco.translate('dashboard.saved'), undefined, { duration: 2500 });
      })
      .catch((e) => this.error(e))
      .finally(() => this.saving.set(false));
  }

  protected share(): void {
    const d = this.dashboard();
    if (!d) return;
    this.api
      .invoke(shareDashboardAsTemplate, {
        id: d.id,
        body: {
          name: this.shareName().trim(),
          description: this.shareDescription().trim() || undefined,
        },
      })
      .then(() =>
        this.snack.open(this.transloco.translate('dashboard.templateSharedPending'), undefined, {
          duration: 3000,
        }),
      )
      .catch((e) => this.error(e));
  }

  protected async remove_(): Promise<void> {
    const d = this.dashboard();
    if (
      !d ||
      !(await this.dialogs.confirm(this.transloco.translate('dashboard.deleteConfirm'), {
        danger: true,
      }))
    )
      return;
    this.api
      .invoke(deleteDashboard, { id: d.id })
      .then(() => this.router.navigate(['/dashboards']))
      .catch((e) => this.error(e));
  }

  private error(e: unknown): void {
    this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
