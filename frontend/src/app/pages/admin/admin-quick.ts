import { Component, computed, inject, signal } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { loadInitialCatalog } from '../../api/fn/catalog-setup-controller/load-initial-catalog';
import { lockAgain } from '../../api/fn/entitlements-controller/lock-again';
import { unlockEverything } from '../../api/fn/entitlements-controller/unlock-everything';
import { resumeStuckIntegrations } from '../../api/fn/integrations-controller/resume-stuck-integrations';
import { syncAllIntegrations } from '../../api/fn/integrations-controller/sync-all-integrations';
import { fetchAllNewsSources } from '../../api/fn/news-controller/fetch-all-news-sources';
import { QuickRunView } from '../../api/models/quick-run-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { NavigationService } from '../../core/navigation/navigation.service';

type Code = 'sync' | 'news' | 'load' | 'resume' | 'unlock';

interface QuickAction {
  code: Code;
  icon: string;
  permission: string;
  /** Hace lo suyo y devuelve qué ha pasado, ya traducido. */
  run: () => Promise<string>;
}

/** Lo que el equipo hace a menudo, de un toque desde la portada del panel (ADR-318, ADR-319). */
@Component({
  selector: 'hc-admin-quick',
  imports: [MatIconModule, MatProgressSpinnerModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @if (actions.length) {
        <section aria-labelledby="quick-title">
          <h2 id="quick-title">{{ t('admin.quick.title') }}</h2>
          <div class="grid">
            @for (a of actions; track a.code) {
              <button
                type="button"
                [disabled]="running().has(a.code)"
                [attr.aria-describedby]="results()[a.code] ? 'quick-' + a.code : null"
                (click)="start(a)"
              >
                @if (running().has(a.code)) {
                  <mat-spinner diameter="24" aria-hidden="true" />
                } @else {
                  <mat-icon aria-hidden="true">{{
                    a.code === 'unlock' && unlocked() ? 'lock' : a.icon
                  }}</mat-icon>
                }
                <strong>{{
                  t('admin.quick.' + (a.code === 'unlock' && unlocked() ? 'lock' : a.code))
                }}</strong>
              </button>
            }
          </div>
          <div class="results" role="status">
            @for (a of actions; track a.code) {
              @if (results()[a.code]; as r) {
                <p [id]="'quick-' + a.code" [class.failed]="r.failed">
                  <mat-icon aria-hidden="true">{{ r.failed ? 'error' : 'check' }}</mat-icon>{{
                    r.text
                  }}
                </p>
              }
            }
          </div>
        </section>
      }
    </ng-container>
  `,
  styles: `
    h2 {
      font: var(--mat-sys-title-medium);
      margin: 24px 0 12px;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
      gap: 10px;
    }
    button {
      display: flex;
      align-items: center;
      gap: 12px;
      min-height: 64px;
      padding: 10px 14px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container);
      color: var(--mat-sys-on-surface);
      text-align: start;
      cursor: pointer;
      &:hover:not(:disabled) {
        background: var(--mat-sys-surface-container-high);
      }
      &:disabled {
        cursor: default;
      }
      &:focus-visible {
        outline: 2px solid var(--mat-sys-primary);
        outline-offset: 2px;
      }
      mat-icon,
      mat-spinner {
        flex: none;
      }
      mat-icon {
        color: var(--mat-sys-primary);
      }
    }
    /* En dos columnas, el último no deja un hueco al lado */
    @media (max-width: 599.98px) {
      button:last-child:nth-child(odd) {
        grid-column: 1 / -1;
      }
    }
    strong {
      font: var(--mat-sys-label-large);
    }
    .results p {
      display: flex;
      align-items: center;
      gap: 8px;
      margin: 10px 0 0;
      font: var(--mat-sys-body-medium);
      mat-icon {
        flex: none;
        color: var(--mat-sys-primary);
      }
      &.failed mat-icon {
        color: var(--mat-sys-error);
      }
    }
  `,
})
export class AdminQuick {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly navigation = inject(NavigationService);
  private readonly i18n = inject(TranslocoService);

  protected readonly running = signal<ReadonlySet<Code>>(new Set());
  protected readonly results = signal<Partial<Record<Code, { text: string; failed: boolean }>>>({});
  /** Quien mira ya lo tiene todo sin límites. */
  protected readonly unlocked = computed(() =>
    Object.values(this.auth.me()?.entitlements.features ?? {}).every(
      (f) => f.enabled && (f.limit ?? null) === null,
    ),
  );

  protected readonly actions = (
    [
      {
        code: 'sync',
        icon: 'sync',
        permission: 'integration.manage',
        run: async () => this.told('syncDone', await this.api.invoke(syncAllIntegrations)),
      },
      {
        code: 'news',
        icon: 'newspaper',
        permission: 'news.manage',
        run: async () => {
          const r = await this.api.invoke(fetchAllNewsSources);
          const text = this.i18n.translate('admin.quick.newsDone', { count: r.created });
          return r.failed.length
            ? `${text} ${this.i18n.translate('admin.quick.newsFailed', { names: r.failed.join(', ') })}`
            : text;
        },
      },
      {
        code: 'load',
        icon: 'download',
        permission: 'integration.manage',
        run: async () => {
          const list = await this.api.invoke(loadInitialCatalog, { body: { onlyActive: true } });
          const count = (outcome: string) => list.filter((r) => r.outcome === outcome).length;
          return this.told('loadDone', {
            started: count('STARTED'),
            running: count('ALREADY_RUNNING'),
            failed: count('FAILED'),
          });
        },
      },
      {
        code: 'resume',
        icon: 'restart_alt',
        permission: 'integration.manage',
        run: async () => this.told('resumeDone', await this.api.invoke(resumeStuckIntegrations)),
      },
      {
        code: 'unlock',
        icon: 'lock_open',
        permission: 'admin.entitlement.grant',
        run: async () => {
          const undo = this.unlocked();
          await this.api.invoke(undo ? lockAgain : unlockEverything, {
            userId: this.auth.me()!.id,
          });
          await this.auth.loadMe();
          void this.navigation.refresh();
          return this.i18n.translate(undo ? 'admin.quick.lockDone' : 'admin.quick.unlockDone');
        },
      },
    ] satisfies QuickAction[]
  ).filter((a) => this.auth.hasPermission(a.permission));

  protected async start(a: QuickAction): Promise<void> {
    this.running.update((s) => new Set(s).add(a.code));
    let result: { text: string; failed: boolean };
    try {
      result = { text: await a.run(), failed: false };
    } catch (e) {
      result = { text: this.i18n.translate(problemKey(e)), failed: true };
    }
    this.results.update((r) => ({ ...r, [a.code]: result }));
    this.running.update((s) => new Set([...s].filter((c) => c !== a.code)));
  }

  /** Cuántas fuentes se han puesto en marcha y, si las hay, cuántas seguían o no han podido. */
  private told(key: string, r: QuickRunView): string {
    const parts = [this.i18n.translate('admin.quick.' + key, { count: r.started })];
    if (r.running) parts.push(this.i18n.translate('admin.quick.running', { count: r.running }));
    if (r.failed) parts.push(this.i18n.translate('admin.quick.failed', { count: r.failed }));
    return parts.join(' ');
  }
}
