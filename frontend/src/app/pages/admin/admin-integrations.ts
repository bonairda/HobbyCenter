import { RestSourceForm } from './rest-source-form';
import { MemberListSettings } from './member-list-settings';
import { SteamSettings } from './steam-settings';
import { Dialogs } from '../../shared/dialogs';
import { computed, Component, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule } from '@angular/material/menu';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { GENERAL, HobbyChips, hobbyFilter, tallyBy } from '../../shared/hobby-filter';
import { Api } from '../../api/api';
import { cancelIntegrationJob } from '../../api/fn/integrations-controller/cancel-integration-job';
import { deleteIntegration } from '../../api/fn/integrations-controller/delete-integration';
import { listIntegrationJobs } from '../../api/fn/integrations-controller/list-integration-jobs';
import { listIntegrations } from '../../api/fn/integrations-controller/list-integrations';
import { startIntegrationJob } from '../../api/fn/integrations-controller/start-integration-job';
import { testIntegration } from '../../api/fn/integrations-controller/test-integration';
import { updateIntegration } from '../../api/fn/integrations-controller/update-integration';
import { IntegrationView } from '../../api/models/integration-view';
import { JobView } from '../../api/models/job-view';
import { problemKey } from '../../core/errors/problem';
import { NavigationService } from '../../core/navigation/navigation.service';
import { LanguageService } from '../../core/i18n/language.service';
import { ExternalImport } from '../../shared/external-import';

/** Integración en edición: credenciales nuevas (nunca se reciben las guardadas) y mapping como texto. */
interface EditIntegration {
  view: IntegrationView;
  active: boolean;
  cron: string;
  mappingText: string;
  credentials: { [key: string]: string };
  fullLimit: number;
  jobs: JobView[];
}

/**
 * Integraciones (/admin/integrations): credenciales cifradas, activación, programación
 * de la sincronización, mapping de ids externos, jobs de importación y búsqueda para
 * importar items concretos (ADR-043).
 */
@Component({
  selector: 'hc-admin-integrations',
  imports: [
    RestSourceForm,
    MemberListSettings,
    SteamSettings,
    DatePipe,
    HobbyChips,
    FormsModule,
    MatButtonModule,
    MatCardModule,
    MatExpansionModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatMenuModule,
    MatProgressBarModule,
    MatSlideToggleModule,
    TranslocoDirective,
    ExternalImport,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.integrations.title') }}</h1>
      <p class="muted">{{ t('admin.integrations.lead') }}</p>
      <hc-hobby-chips [filter]="filter" general="admin.integrations.accounts" />
      @if (filter.hobby() === general) {
        <!-- Cuentas y listas de otras webs: sirven para varios hobbies -->
        <hc-steam-settings />
        <hc-member-list-settings />
      }

      @if (syncable().length) {
        <!-- Sin esperar a la hora de cada fuente (ADR-279) -->
        <button mat-flat-button class="sync" [matMenuTriggerFor]="syncMenu" [disabled]="syncing()">
          <mat-icon>sync</mat-icon>{{ t('admin.integrations.syncAll') }}
        </button>
        <mat-menu #syncMenu>
          <button mat-menu-item (click)="syncAll(false)">
            <mat-icon>update</mat-icon>{{ t('admin.integrations.syncChanged') }}
          </button>
          <button mat-menu-item (click)="syncAll(true)">
            <mat-icon>restart_alt</mat-icon>{{ t('admin.integrations.runAgain') }}
          </button>
        </mat-menu>
      }

      @for (it of shown(); track it.view.code) {
        <mat-card appearance="outlined" class="card">
          <mat-card-header>
            <mat-icon matCardAvatar>sync</mat-icon>
            <mat-card-title>{{ it.view.name }}</mat-card-title>
            <mat-card-subtitle>
              {{ it.view.targetType }} ·
              {{ t('admin.integrations.references', { count: it.view.references }) }}
              @if (it.view.lastSyncAt) {
                · {{ t('admin.integrations.lastSync') }}
                {{ it.view.lastSyncAt | date: 'short' : undefined : language.current() }}
              }
            </mat-card-subtitle>
          </mat-card-header>
          <mat-card-content>
            <div class="status">
              <span class="tag" [class.ok]="it.view.active">
                {{
                  t(it.view.active ? 'admin.integrations.active' : 'admin.integrations.inactive')
                }}
              </span>
              @if (it.view.credentialKeys.length) {
                <span class="tag" [class.ok]="it.view.hasCredentials">
                  {{
                    t(
                      it.view.hasCredentials
                        ? 'admin.integrations.credentialsSaved'
                        : 'admin.integrations.noCredentials'
                    )
                  }}
                </span>
              } @else {
                <span class="tag ok">{{ t('admin.integrations.noCredentialsNeeded') }}</span>
              }
            </div>

            <h2 class="section">{{ t('admin.integrations.config') }}</h2>
            @if (it.view.credentialKeys.length) {
              <p class="muted small">{{ t('admin.integrations.credentialsHint') }}</p>
            }
            <div class="row">
              @for (key of it.view.credentialKeys; track key) {
                <mat-form-field>
                  <mat-label>{{ key }}</mat-label>
                  <input
                    matInput
                    type="password"
                    autocomplete="off"
                    [(ngModel)]="it.credentials[key]"
                    [placeholder]="it.view.hasCredentials ? '••••••••' : ''"
                  />
                </mat-form-field>
              }
            </div>
            <div class="row">
              <mat-form-field>
                <mat-label>{{ t('admin.integrations.cron') }}</mat-label>
                <input matInput [(ngModel)]="it.cron" placeholder="0 0 4 * * *" />
                <mat-hint>{{ t('admin.integrations.cronHint') }}</mat-hint>
              </mat-form-field>
              <mat-slide-toggle [(ngModel)]="it.active">{{
                t('admin.integrations.activeToggle')
              }}</mat-slide-toggle>
            </div>
            <mat-accordion>
              <mat-expansion-panel>
                <mat-expansion-panel-header>
                  <mat-panel-title>{{ t('admin.integrations.mapping') }}</mat-panel-title>
                </mat-expansion-panel-header>
                <p class="muted small">{{ t('admin.integrations.mappingHint') }}</p>
                <mat-form-field class="full">
                  <textarea
                    matInput
                    rows="14"
                    class="mono"
                    [(ngModel)]="it.mappingText"
                    [attr.aria-label]="t('admin.integrations.mapping')"
                  ></textarea>
                </mat-form-field>
              </mat-expansion-panel>
            </mat-accordion>
            <div class="actions">
              <button mat-flat-button (click)="save(it)">{{ t('common.save') }}</button>
              <button mat-stroked-button (click)="test(it)" [disabled]="!it.view.hasCredentials">
                <mat-icon>wifi_tethering</mat-icon>{{ t('admin.integrations.test') }}
              </button>
              @if (it.view.custom) {
                <button mat-button class="danger" (click)="remove(it)">
                  <mat-icon>delete</mat-icon>{{ t('common.delete') }}
                </button>
              }
            </div>

            <h2 class="section">{{ t('admin.integrations.jobs') }}</h2>
            <div class="row">
              <mat-form-field class="limit">
                <mat-label>{{ t('admin.integrations.fullLimit') }}</mat-label>
                <input matInput type="number" min="1" max="50000" [(ngModel)]="it.fullLimit" />
              </mat-form-field>
              <button mat-stroked-button (click)="start(it, 'FULL')" [disabled]="!it.view.active">
                <mat-icon>download</mat-icon>{{ t('admin.integrations.runFull') }}
              </button>
              <button mat-stroked-button (click)="startAll(it)" [disabled]="!it.view.active">
                <mat-icon>cloud_download</mat-icon>{{ t('admin.integrations.runAll') }}
              </button>
              <button
                mat-stroked-button
                (click)="start(it, 'INCREMENTAL')"
                [disabled]="!it.view.active"
              >
                <mat-icon>sync</mat-icon>{{ t('admin.integrations.runIncremental') }}
              </button>
              <button
                mat-stroked-button
                (click)="again(it)"
                [disabled]="!it.view.active || !it.view.references"
              >
                <mat-icon>restart_alt</mat-icon>{{ t('admin.integrations.runAgain') }}
              </button>
            </div>
            @if (!it.jobs.length) {
              <p class="muted">{{ t('admin.integrations.noJobs') }}</p>
            }
            <div
              class="table"
              [attr.role]="it.jobs.length ? 'table' : null"
              [attr.aria-label]="it.jobs.length ? t('admin.integrations.jobs') : null"
            >
              @for (j of it.jobs; track j.id) {
                <div class="job" role="row">
                  <span
                    role="cell"
                    class="tag"
                    [class.ok]="j.status === 'SUCCEEDED'"
                    [class.bad]="j.status === 'FAILED'"
                  >
                    {{ t('admin.integrations.status.' + j.status) }}
                  </span>
                  <span role="cell">{{
                    t(
                      'admin.integrations.type.' +
                        (j.params['all'] ? 'ALL' : j.params['again'] ? 'AGAIN' : j.type)
                    )
                  }}</span>
                  <span role="cell" class="muted">{{
                    j.createdAt | date: 'short' : undefined : language.current()
                  }}</span>
                  <span role="cell" class="stats">{{ summary(j) }}</span>
                  @if (j.status === 'QUEUED' || j.status === 'RUNNING') {
                    <!-- Dentro de una celda: una fila de tabla solo puede tener celdas (axe) -->
                    <span role="cell">
                      <button mat-button (click)="cancel(it, j)" [disabled]="cancelling() === j.id">
                        <mat-icon>stop_circle</mat-icon
                        >{{
                          t(
                            cancelling() === j.id
                              ? 'admin.integrations.cancelling'
                              : 'admin.integrations.cancel'
                          )
                        }}
                      </button>
                    </span>
                  }
                  @if (progress(j); as p) {
                    <div role="cell" class="progress">
                      <mat-progress-bar
                        [value]="(100 * p.processed) / p.requested"
                        [attr.aria-label]="t('admin.integrations.status.RUNNING')"
                      />
                      <span class="stats">{{ t('admin.integrations.progress', p) }}</span>
                    </div>
                  }
                  @if (waiting(j); as until) {
                    <span role="cell" class="stats">{{
                      t('admin.integrations.waiting', {
                        name: it.view.name,
                        time: until | date: 'mediumTime' : undefined : language.current(),
                      })
                    }}</span>
                  }
                  @if (j.params['resumes'] && j.status !== 'FAILED') {
                    <span role="cell" class="stats">{{ t('admin.integrations.resumed') }}</span>
                  }
                  @if (j.error) {
                    <span role="cell" class="error">{{ j.error }}</span>
                  }
                </div>
              }
            </div>

            @if (it.view.active && it.view.hobby) {
              <hc-external-import [hobby]="it.view.hobby" [provider]="it.view.code" />
            }
          </mat-card-content>
        </mat-card>
      } @empty {
        @if (filter.hobby() && filter.hobby() !== general) {
          <p class="muted">{{ t('admin.integrations.none') }}</p>
        }
      }
      @if (filter.hobby() && filter.hobby() !== general) {
        <hc-rest-source-form [forHobby]="filter.hobby()" (created)="load()" />
      }
    </ng-container>
  `,
  styles: `
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .card {
      margin-bottom: 24px;
    }
    .section {
      font: var(--mat-sys-title-medium);
      margin: 20px 0 8px;
    }
    .status {
      display: flex;
      gap: 8px;
      margin-top: 8px;
    }
    .tag {
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-surface-container-high);
      font: var(--mat-sys-label-medium);
      white-space: nowrap;
    }
    .tag.ok {
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
    .tag.bad {
      background: var(--mat-sys-error-container);
      color: var(--mat-sys-on-error-container);
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: 8px 16px;
      align-items: center;
    }
    .sync {
      margin-bottom: 16px;
    }
    .limit {
      width: 160px;
    }
    .full {
      width: 100%;
    }
    .mono {
      font-family: ui-monospace, monospace;
      font-size: 12px;
    }
    .actions {
      display: flex;
      gap: 8px;
      margin-top: 12px;
    }
    .job {
      display: flex;
      flex-wrap: wrap;
      gap: 4px 12px;
      align-items: center;
      padding: 8px 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .stats {
      font: var(--mat-sys-body-small);
    }
    .progress {
      flex-basis: 100%;
    }
    .error {
      flex-basis: 100%;
      color: var(--mat-sys-error);
      font: var(--mat-sys-body-small);
      overflow-wrap: anywhere;
    }
  `,
})
export class AdminIntegrations implements OnInit {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly language = inject(LanguageService);
  private readonly dialogs = inject(Dialogs);
  protected readonly integrations = signal<EditIntegration[]>([]);
  private readonly loaded = signal(false);
  protected readonly general = GENERAL;
  /** Las fuentes de un hobby; lo que sirve para varios (Steam, listas de otras webs), aparte. */
  protected readonly filter = hobbyFilter({
    remember: 'admin',
    counts: computed(
      () => (this.loaded() ? tallyBy(this.integrations(), (i) => i.view.hobby) : null),
      // Las importaciones en marcha refrescan la lista cada 3 s: solo importan los números
      { equal: (a, b) => JSON.stringify(a) === JSON.stringify(b) },
    ),
    all: true,
    general: 'always',
  });
  protected readonly shown = computed(() =>
    this.filter.only(this.integrations(), (i) => i.view.hobby),
  );
  /** De las que se ven, las que se pueden sincronizar y ya tienen algo importado. */
  protected readonly syncable = computed(() =>
    this.shown().filter((i) => i.view.active && i.view.hasCredentials && i.view.references > 0),
  );
  protected readonly syncing = signal(false);
  /** Importación a la que se le ha pedido parar: termina el lote que tiene a medias. */
  protected readonly cancelling = signal<string | null>(null);
  private readonly navigation = inject(NavigationService);
  private poll: ReturnType<typeof setInterval> | undefined;

  constructor() {
    inject(DestroyRef).onDestroy(() => clearInterval(this.poll));
  }

  ngOnInit(): void {
    this.load();
  }

  protected async remove(it: EditIntegration): Promise<void> {
    if (
      !(await this.dialogs.confirm(
        this.i18n.translate('admin.rest.deleteConfirm', { name: it.view.name }),
        { danger: true },
      ))
    )
      return;
    try {
      await this.api.invoke(deleteIntegration, { code: it.view.code });
      this.load();
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
    }
  }

  protected load(): void {
    this.api.invoke(listIntegrations).then((list) => {
      this.integrations.set(list.map((v) => this.edit(v)));
      this.loaded.set(true);
      list.forEach((v) => this.loadJobs(v.code));
    });
  }

  private edit(v: IntegrationView): EditIntegration {
    return {
      view: v,
      active: v.active,
      cron: v.scheduleCron ?? '',
      mappingText: JSON.stringify(v.mapping, null, 2),
      credentials: {},
      fullLimit: 100,
      jobs: this.integrations().find((x) => x.view.code === v.code)?.jobs ?? [],
    };
  }

  private replace(code: string, change: (it: EditIntegration) => EditIntegration): void {
    this.integrations.update((list) => list.map((x) => (x.view.code === code ? change(x) : x)));
  }

  private loadJobs(code: string): void {
    this.api.invoke(listIntegrationJobs, { code, limit: 10 }).then((jobs) => {
      const active = (list: JobView[]) =>
        list.some((j) => j.status === 'QUEUED' || j.status === 'RUNNING');
      const before = this.integrations().find((x) => x.view.code === code)?.jobs ?? [];
      // Lo importado puede estrenar una sección del menú (p. ej. un juego de cartas)
      if (active(before) && !active(jobs)) void this.navigation.refresh();
      this.replace(code, (x) => ({ ...x, jobs }));
      const running = this.integrations().some((x) =>
        x.jobs.some((j) => j.status === 'QUEUED' || j.status === 'RUNNING'),
      );
      clearInterval(this.poll);
      if (running) {
        this.poll = setInterval(() => {
          this.integrations().forEach((x) => this.loadJobs(x.view.code));
          this.refreshViews();
        }, 3000);
      }
    });
  }

  private refreshViews(): void {
    this.api
      .invoke(listIntegrations)
      .then((list) => list.forEach((v) => this.replace(v.code, (x) => ({ ...x, view: v }))));
  }

  protected save(it: EditIntegration): void {
    let mapping: { [key: string]: unknown };
    try {
      mapping = JSON.parse(it.mappingText);
    } catch {
      this.snack.open(this.i18n.translate('admin.integrations.invalidJson'), undefined, {
        duration: 4000,
      });
      return;
    }
    const credentials = Object.fromEntries(
      Object.entries(it.credentials).filter(([, v]) => v && v.trim()),
    );
    this.api
      .invoke(updateIntegration, {
        code: it.view.code,
        'If-Match': it.view.version,
        body: {
          active: it.active,
          scheduleCron: it.cron.trim() || undefined,
          mapping,
          credentials: Object.keys(credentials).length ? credentials : undefined,
        },
      })
      .then((v) => {
        this.replace(it.view.code, () => this.edit(v));
        this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2000 });
      })
      .catch((e) => this.error(e));
  }

  protected test(it: EditIntegration): void {
    this.api
      .invoke(testIntegration, { code: it.view.code })
      .then(() =>
        this.snack.open(this.i18n.translate('admin.integrations.testOk'), undefined, {
          duration: 3000,
        }),
      )
      .catch((e) => this.error(e));
  }

  protected start(it: EditIntegration, type: 'FULL' | 'INCREMENTAL'): void {
    this.api
      .invoke(startIntegrationJob, {
        code: it.view.code,
        body: { type, limit: type === 'FULL' ? Number(it.fullLimit) : undefined },
      })
      .then(() => this.loadJobs(it.view.code))
      .catch((e) => this.error(e));
  }

  protected async startAll(it: EditIntegration): Promise<void> {
    const ok = await this.dialogs.confirm(
      this.i18n.translate('admin.integrations.allConfirm', { name: it.view.name }),
    );
    if (!ok) return;
    this.api
      .invoke(startIntegrationJob, { code: it.view.code, body: { type: 'FULL', all: true } })
      .then(() => this.loadJobs(it.view.code))
      .catch((e) => this.error(e));
  }

  /** Vuelve a pedir todo lo importado de una fuente, haya cambiado o no (ADR-279). */
  protected async again(it: EditIntegration): Promise<void> {
    if (await this.confirmAgain([it])) await this.sync([it], true);
  }

  /** Sincroniza todas las fuentes que se están viendo. */
  protected async syncAll(again: boolean): Promise<void> {
    const list = this.syncable();
    if (again && !(await this.confirmAgain(list))) return;
    this.syncing.set(true);
    await this.sync(list, again);
    this.syncing.set(false);
  }

  private confirmAgain(list: EditIntegration[]): Promise<boolean> {
    return this.dialogs.confirm(
      this.i18n.translate('admin.integrations.againConfirm', {
        count: list.reduce((sum, i) => sum + i.view.references, 0),
      }),
    );
  }

  private async sync(list: EditIntegration[], all: boolean): Promise<void> {
    let started = 0;
    let failure: unknown;
    for (const it of list) {
      try {
        await this.api.invoke(startIntegrationJob, {
          code: it.view.code,
          body: { type: 'INCREMENTAL', all },
        });
        started++;
      } catch (e) {
        failure = e;
      }
      this.loadJobs(it.view.code);
    }
    // Las que ya estaban importando siguen con lo suyo: solo es un fallo si no ha empezado ninguna
    if (!started && failure) return this.error(failure);
    this.snack.open(
      this.i18n.translate('admin.integrations.syncStarted', { count: started }),
      undefined,
      { duration: 4000 },
    );
  }

  protected cancel(it: EditIntegration, job: JobView): void {
    this.cancelling.set(job.id);
    this.api
      .invoke(cancelIntegrationJob, { code: it.view.code, jobId: job.id })
      .then(() => this.loadJobs(it.view.code))
      .catch((e) => {
        this.cancelling.set(null);
        this.error(e);
      });
  }

  protected progress(j: JobView): { processed: number; requested: number } | null {
    const { processed, requested } = j.stats as { processed?: number; requested?: number };
    return j.status === 'RUNNING' && requested ? { processed: processed ?? 0, requested } : null;
  }

  /** El proveedor ha pedido esperar: hasta cuándo (ADR-136). */
  protected waiting(j: JobView): string | null {
    const until = (j.stats as { waitingUntil?: string }).waitingUntil;
    return j.status === 'RUNNING' && until ? until : null;
  }

  protected summary(j: JobView): string {
    const s = j.stats as { [key: string]: unknown };
    if (!s || s['created'] === undefined) return '';
    return this.i18n.translate('admin.integrations.summary', {
      created: s['created'],
      updated: s['updated'],
      unchanged: s['unchanged'],
      failed: s['failed'],
    });
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
  }
}
