import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listCatalogSources } from '../../api/fn/catalog-setup-controller/list-catalog-sources';
import { loadInitialCatalog } from '../../api/fn/catalog-setup-controller/load-initial-catalog';
import { listSetupChecks } from '../../api/fn/setup-controller/list-setup-checks';
import { sendTestEmail } from '../../api/fn/test-email-controller/send-test-email';
import { TestEmailResult } from '../../api/models/test-email-result';
import { CatalogSourceView } from '../../api/models/catalog-source-view';
import { SetupCheck } from '../../api/models/setup-check';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';

/** ¿Queda algo imprescindible por hacer? (lo usa también el resumen del panel) */
export function pendingRequired(checks: Pick<SetupCheck, 'level' | 'done'>[]): number {
  return checks.filter((c) => c.level === 'REQUIRED' && !c.done).length;
}

/**
 * Puesta en marcha (/admin/setup, ADR-110): lo que le falta a la instalación y la carga inicial del
 * catálogo con un solo botón, que activa las fuentes sin clave e importa lo más popular de cada una.
 */
@Component({
  selector: 'hc-admin-setup',
  imports: [
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.setup.title') }}</h1>
      <p class="lead">{{ t('admin.setup.lead') }}</p>

      @if (canCatalog()) {
        <section class="card" aria-labelledby="catalog-title">
          <h2 id="catalog-title">{{ t('admin.setup.catalogTitle') }}</h2>
          <p class="muted">{{ t('admin.setup.catalogLead') }}</p>
          <div class="load">
            <mat-form-field class="per" subscriptSizing="dynamic">
              <mat-label>{{ t('admin.setup.perSource') }}</mat-label>
              <input matInput type="number" min="1" max="5000" [(ngModel)]="perSource" />
            </mat-form-field>
            <button
              mat-flat-button
              type="button"
              (click)="load()"
              [disabled]="busy() || importing() || ready() === 0"
            >
              <mat-icon>cloud_download</mat-icon>{{ t('admin.setup.load') }}
            </button>
            <span class="muted small">{{ t('admin.setup.readyCount', { count: ready() }) }}</span>
          </div>
          <p class="muted small">
            {{ t('admin.setup.wholeSource') }}
            <a routerLink="/admin/integrations">{{ t('admin.setup.wholeSourceLink') }}</a>
          </p>
          @if (importing()) {
            <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('admin.setup.importing')" />
          }
          <div class="hc-table-scroll" tabindex="0">
            <table class="sources">
              <caption class="visually-hidden">
                {{
                  t('admin.setup.catalogTitle')
                }}
              </caption>
              <thead>
                <tr>
                  <th scope="col">{{ t('admin.setup.hobby') }}</th>
                  <th scope="col">{{ t('admin.setup.source') }}</th>
                  <th scope="col">{{ t('admin.setup.state') }}</th>
                  <th scope="col" class="num">{{ t('admin.setup.imported') }}</th>
                  <th scope="col">{{ t('admin.setup.lastJob') }}</th>
                </tr>
              </thead>
              <tbody>
                @for (s of sources(); track s.code) {
                  <tr>
                    <td>{{ s.hobbyName || s.hobby }}</td>
                    <td>{{ s.name }}</td>
                    <td>
                      <span class="state" [attr.data-state]="s.state">{{
                        t('admin.setup.states.' + s.state)
                      }}</span>
                      @if (s.state === 'NEEDS_CREDENTIALS') {
                        <a
                          class="small"
                          routerLink="/admin/integrations"
                          [queryParams]="{ hobby: s.hobby }"
                          >{{ t('admin.setup.addKey') }}</a
                        >
                      }
                    </td>
                    <td class="num">{{ s.imported }}</td>
                    <td class="small muted">
                      @if (s.lastJob; as j) {
                        {{ t('admin.setup.jobStates.' + j.status) }}
                        @if (j.error) {
                          · {{ j.error }}
                        }
                      } @else {
                        —
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        </section>
      }

      <section class="card" aria-labelledby="checks-title">
        <h2 id="checks-title">{{ t('admin.setup.checksTitle') }}</h2>
        <ul class="checks">
          @for (c of checks(); track c.key) {
            <li [class.done]="c.done">
              <mat-icon class="mark" aria-hidden="true">{{
                c.done
                  ? 'check_circle'
                  : c.level === 'REQUIRED'
                    ? 'error'
                    : 'radio_button_unchecked'
              }}</mat-icon>
              <div class="body">
                <strong>{{ t('admin.setup.checks.' + c.key + '.title') }}</strong>
                <span class="level">{{ t('admin.setup.levels.' + c.level) }}</span>
                @if (!c.done) {
                  <p class="muted">{{ t('admin.setup.checks.' + c.key + '.hint') }}</p>
                }
                @if (c.key === 'email' && emailResult(); as r) {
                  <p class="email-result" [class.error]="!r.sent" role="status">
                    {{
                      r.sent
                        ? t('admin.setup.testEmailSent', { to: r.to })
                        : t('admin.setup.testEmailFailed', { error: r.error })
                    }}
                  </p>
                }
              </div>
              @if (!c.done && c.route) {
                <a mat-stroked-button [routerLink]="c.route">{{ t('admin.setup.fix') }}</a>
              }
              @if (c.key === 'email') {
                <button
                  mat-stroked-button
                  type="button"
                  (click)="testEmail()"
                  [disabled]="sending()"
                >
                  <mat-icon>send</mat-icon>{{ t('admin.setup.testEmail') }}
                </button>
              }
              <span class="visually-hidden">{{
                c.done ? t('admin.setup.isDone') : t('admin.setup.isPending')
              }}</span>
            </li>
          }
        </ul>
      </section>
    </ng-container>
  `,
  styles: `
    .lead {
      color: var(--mat-sys-on-surface-variant);
      margin: -8px 0 16px;
    }
    .card {
      background: var(--mat-sys-surface-container-low);
      border-radius: var(--hc-radius);
      padding: 16px 20px;
      margin-bottom: 20px;
      h2 {
        font: var(--mat-sys-title-large);
        margin: 0 0 4px;
      }
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .load {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 12px;
      margin: 12px 0;
    }
    .per {
      width: 180px;
    }
    .visually-hidden {
      position: absolute;
      width: 1px;
      height: 1px;
      overflow: hidden;
      clip: rect(0 0 0 0);
      white-space: nowrap;
    }
    .sources {
      width: 100%;
      border-collapse: collapse;
      margin-top: 12px;
      th,
      td {
        text-align: left;
        padding: 8px;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
        vertical-align: top;
      }
      th {
        font: var(--mat-sys-label-large);
        color: var(--mat-sys-on-surface-variant);
      }
      .num {
        text-align: right;
        font-variant-numeric: tabular-nums;
      }
    }
    .state {
      display: inline-block;
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      font: var(--mat-sys-label-medium);
      background: var(--mat-sys-surface-container-highest);
      margin-right: 6px;
      &[data-state='READY'] {
        background: var(--mat-sys-primary-container);
        color: var(--mat-sys-on-primary-container);
      }
      &[data-state='IMPORTING'] {
        background: var(--mat-sys-tertiary-container);
        color: var(--mat-sys-on-tertiary-container);
      }
    }
    .email-result {
      margin: 6px 0 0;
      color: var(--mat-sys-primary);
      &.error {
        color: var(--mat-sys-error);
      }
    }
    .checks {
      list-style: none;
      padding: 0;
      margin: 8px 0 0;
      li {
        display: flex;
        align-items: flex-start;
        gap: 12px;
        padding: 12px 0;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
      }
      li.done .mark {
        color: var(--mat-sys-primary);
      }
      .mark {
        color: var(--mat-sys-on-surface-variant);
      }
      .body {
        flex: 1;
        p {
          margin: 4px 0 0;
        }
      }
      .level {
        margin-left: 8px;
        font: var(--mat-sys-label-small);
        color: var(--mat-sys-on-surface-variant);
      }
    }
  `,
})
export class AdminSetup {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly auth = inject(AuthService);
  protected readonly checks = signal<SetupCheck[]>([]);
  protected readonly sources = signal<CatalogSourceView[]>([]);
  protected readonly busy = signal(false);
  protected readonly sending = signal(false);
  protected readonly emailResult = signal<TestEmailResult | null>(null);
  protected readonly canCatalog = computed(() => this.auth.hasPermission('integration.manage'));
  protected readonly importing = computed(() =>
    this.sources().some((s) => s.state === 'IMPORTING'),
  );
  protected readonly ready = computed(
    () => this.sources().filter((s) => s.state === 'READY').length,
  );
  protected perSource = 200;
  private poll: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    void this.refresh();
    inject(DestroyRef).onDestroy(() => clearTimeout(this.poll));
  }

  protected async load(): Promise<void> {
    this.busy.set(true);
    try {
      const results = await this.api.invoke(loadInitialCatalog, {
        body: { perSource: this.perSource },
      });
      const started = results.filter((r) => r.outcome === 'STARTED').length;
      this.snack.open(this.i18n.translate('admin.setup.started', { count: started }), undefined, {
        duration: 4000,
      });
      await this.refresh();
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    } finally {
      this.busy.set(false);
    }
  }

  /** Correo de prueba a la propia cuenta: dice si el servidor de correo entrega de verdad. */
  protected async testEmail(): Promise<void> {
    this.sending.set(true);
    try {
      this.emailResult.set(await this.api.invoke(sendTestEmail, {}));
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    } finally {
      this.sending.set(false);
    }
  }

  /** Vuelve a leer; mientras se importa, cada 3 s. */
  private async refresh(): Promise<void> {
    clearTimeout(this.poll);
    const [checks, sources] = await Promise.all([
      this.api.invoke(listSetupChecks, {}).catch(() => [] as SetupCheck[]),
      this.canCatalog()
        ? this.api.invoke(listCatalogSources, {}).catch(() => [] as CatalogSourceView[])
        : Promise.resolve([] as CatalogSourceView[]),
    ]);
    this.checks.set(checks);
    this.sources.set(sources);
    if (this.importing()) {
      this.poll = setTimeout(() => void this.refresh(), 3000);
    }
  }
}
