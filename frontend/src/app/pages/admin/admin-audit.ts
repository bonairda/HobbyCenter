import { Component, effect, inject, input, OnInit, signal, untracked } from '@angular/core';
import { DatePipe, KeyValuePipe } from '@angular/common';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listAuditActions, listAuditEntries } from '../../api/functions';
import { AuditEntryView } from '../../api/models/audit-entry-view';
import { LanguageService } from '../../core/i18n/language.service';
import { EmptyState, SkeletonGrid } from '../../shared/states';

const PAGE = 50;

/**
 * Registro de auditoría (/admin/audit, ADR-072): quién hizo qué, sobre qué, cuándo y desde
 * dónde. Los filtros van en la URL (el resumen enlaza, p. ej., a los inicios de sesión fallidos
 * y la ficha de un usuario a su actividad).
 */
@Component({
  selector: 'hc-admin-audit',
  imports: [
    DatePipe,
    KeyValuePipe,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
    EmptyState,
    SkeletonGrid,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.audit.title') }}</h1>
      <p class="muted">{{ t('admin.audit.lead') }}</p>

      <form
        class="filters"
        (submit)="
          $event.preventDefault();
          apply(actorBox.value, targetBox.value, fromBox.value, toBox.value)
        "
      >
        <mat-form-field>
          <mat-label>{{ t('admin.audit.action') }}</mat-label>
          <mat-select [value]="action() ?? ''" (selectionChange)="setAction($event.value)">
            <mat-option value="">{{ t('admin.audit.anyAction') }}</mat-option>
            @for (p of prefixes(); track p) {
              <mat-option [value]="p">{{ p }}*</mat-option>
            }
            @for (a of actions(); track a) {
              <mat-option [value]="a">{{ a }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <mat-form-field>
          <mat-label>{{ t('admin.audit.actor') }}</mat-label>
          <input
            matInput
            #actorBox
            [value]="actor() ?? ''"
            [placeholder]="t('admin.audit.actorHint')"
          />
        </mat-form-field>
        <mat-form-field>
          <mat-label>{{ t('admin.audit.target') }}</mat-label>
          <input matInput #targetBox [value]="target() ?? ''" />
        </mat-form-field>
        <mat-form-field>
          <mat-label>{{ t('admin.audit.from') }}</mat-label>
          <input matInput type="date" #fromBox [value]="from() ?? ''" />
        </mat-form-field>
        <mat-form-field>
          <mat-label>{{ t('admin.audit.to') }}</mat-label>
          <input matInput type="date" #toBox [value]="to() ?? ''" />
        </mat-form-field>
        <div class="buttons">
          <button mat-flat-button type="submit">
            <mat-icon>filter_alt</mat-icon>{{ t('admin.audit.apply') }}
          </button>
          @if (action() || actor() || target() || from() || to()) {
            <button mat-button type="button" (click)="clear()">{{ t('admin.audit.clear') }}</button>
          }
        </div>
      </form>

      @if (total() !== null) {
        <p class="muted">{{ t('admin.audit.count', { count: total() }) }}</p>
      }

      @if (loading() && entries().length === 0) {
        <hc-skeleton-grid [count]="6" layout="list" />
      } @else {
        <ul class="entries">
          @for (e of entries(); track e.id) {
            <li>
              <button
                type="button"
                class="row"
                (click)="toggle(e.id)"
                [attr.aria-expanded]="open() === e.id"
              >
                <span class="when">{{
                  e.occurredAt | date: 'short' : undefined : lang.current()
                }}</span>
                <code class="action" [class.warn]="isWarning(e.action)">{{ e.action }}</code>
                <span class="who">
                  @if (e.actorUsername) {
                    &#64;{{ e.actorUsername }}
                  } @else if (e.actorId) {
                    {{ e.actorId.substring(0, 8) }}…
                  } @else {
                    {{ t('admin.audit.anonymous') }}
                  }
                  @if (e.targetUsername && e.targetUsername !== e.actorUsername) {
                    → &#64;{{ e.targetUsername }}
                  } @else if (e.targetType && e.targetType !== 'USER') {
                    → {{ e.targetType }}
                  }
                </span>
                <span class="ip">{{ e.ip }}</span>
              </button>
              @if (open() === e.id) {
                <dl class="details">
                  @if (e.actorId) {
                    <dt>{{ t('admin.audit.actor') }}</dt>
                    <dd>
                      <button mat-button type="button" (click)="filterActor(e.actorId)">
                        {{ e.actorId }}
                      </button>
                    </dd>
                  }
                  @if (e.targetId) {
                    <dt>{{ t('admin.audit.target') }}</dt>
                    <dd>
                      {{ e.targetType }} ·
                      <button mat-button type="button" (click)="filterTarget(e.targetId)">
                        {{ e.targetId }}
                      </button>
                    </dd>
                  }
                  @if (e.userAgent) {
                    <dt>{{ t('admin.audit.userAgent') }}</dt>
                    <dd>{{ e.userAgent }}</dd>
                  }
                  @for (d of e.details | keyvalue; track d.key) {
                    <dt>{{ d.key }}</dt>
                    <dd>{{ show(d.value) }}</dd>
                  }
                </dl>
              }
            </li>
          } @empty {
            <hc-empty-state icon="policy" [title]="t('admin.audit.empty')" />
          }
        </ul>
        @if (entries().length < (total() ?? 0)) {
          <div class="more">
            <button mat-stroked-button (click)="load(true)" [disabled]="loading()">
              {{ t('catalog.more') }}
            </button>
          </div>
        }
      }
    </ng-container>
  `,
  styles: `
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .filters {
      display: flex;
      flex-wrap: wrap;
      gap: 12px;
      align-items: center;
      margin-bottom: 8px;
      mat-form-field {
        width: 200px;
      }
    }
    .buttons {
      display: flex;
      gap: 8px;
    }
    .entries {
      list-style: none;
      margin: 0;
      padding: 0;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius, 16px);
      overflow: hidden;
      li + li {
        border-top: 1px solid var(--mat-sys-outline-variant);
      }
    }
    .row {
      all: unset;
      box-sizing: border-box;
      cursor: pointer;
      width: 100%;
      display: grid;
      grid-template-columns: 150px minmax(160px, 1fr) minmax(140px, 1.2fr) 130px;
      gap: 12px;
      align-items: center;
      padding: 10px 16px;
      font: var(--mat-sys-body-medium);
      &:hover,
      &:focus-visible {
        background: var(--mat-sys-surface-container);
      }
    }
    .when,
    .ip {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .action {
      font-size: 13px;
      &.warn {
        color: var(--mat-sys-error);
        font-weight: 600;
      }
    }
    .who {
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .details {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 4px 16px;
      margin: 0;
      padding: 8px 16px 16px;
      background: var(--mat-sys-surface-container-low);
      dt {
        color: var(--mat-sys-on-surface-variant);
      }
      dd {
        margin: 0;
        word-break: break-all;
      }
      button {
        font-family: monospace;
      }
    }
    .more {
      display: flex;
      justify-content: center;
      margin: 16px 0;
    }
    @media (max-width: 720px) {
      .row {
        grid-template-columns: 1fr auto;
        .who {
          grid-column: 1 / -1;
        }
        .ip {
          display: none;
        }
      }
      .filters mat-form-field {
        width: 100%;
      }
    }
  `,
})
export class AdminAudit implements OnInit {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  protected readonly lang = inject(LanguageService);

  // Filtros desde la URL
  readonly action = input<string>();
  readonly actor = input<string>();
  readonly target = input<string>();
  readonly from = input<string>();
  readonly to = input<string>();

  protected readonly entries = signal<AuditEntryView[]>([]);
  protected readonly total = signal<number | null>(null);
  protected readonly loading = signal(false);
  protected readonly open = signal<string | null>(null);
  protected readonly actions = signal<string[]>([]);
  protected readonly prefixes = signal<string[]>([]);
  private page = 0;

  constructor() {
    effect(() => {
      this.action();
      this.actor();
      this.target();
      this.from();
      this.to();
      untracked(() => this.load(false));
    });
  }

  ngOnInit(): void {
    this.api
      .invoke(listAuditActions)
      .then((list) => {
        this.actions.set(list);
        this.prefixes.set([...new Set(list.map((a) => a.split('.')[0] + '.'))]);
      })
      .catch(() => this.actions.set([]));
  }

  load(more: boolean): void {
    this.page = more ? this.page + 1 : 0;
    this.loading.set(true);
    if (!more) this.entries.set([]);
    this.api
      .invoke(listAuditEntries, {
        action: this.action() || undefined,
        actor: this.actor() || undefined,
        target: this.target() || undefined,
        from: dayStart(this.from()),
        to: dayStart(this.to(), 1),
        page: this.page,
        size: PAGE,
      })
      .then((p) => {
        this.entries.set(more ? [...this.entries(), ...p.content] : p.content);
        this.total.set(p.totalElements);
      })
      .catch(() => this.total.set(null))
      .finally(() => this.loading.set(false));
  }

  protected setAction(value: string): void {
    this.navigate({ action: value || null });
  }

  protected apply(actor: string, target: string, from: string, to: string): void {
    this.navigate({
      actor: actor.trim() || null,
      target: /^[0-9a-f-]{36}$/i.test(target.trim()) ? target.trim() : null,
      from: from || null,
      to: to || null,
    });
  }

  protected clear(): void {
    void this.router.navigate([], { queryParams: {} });
  }

  protected filterActor(id: string): void {
    this.navigate({ actor: id });
  }

  protected filterTarget(id: string): void {
    this.navigate({ target: id });
  }

  protected toggle(id: string): void {
    this.open.set(this.open() === id ? null : id);
  }

  /** Acciones que conviene mirar dos veces. */
  protected isWarning(action: string): boolean {
    return /failed|reused|deleted|deletion|status_changed|roles_changed/.test(action);
  }

  protected show(value: unknown): string {
    return typeof value === 'object' ? JSON.stringify(value) : String(value);
  }

  private navigate(params: Record<string, string | null>): void {
    void this.router.navigate([], { queryParams: params, queryParamsHandling: 'merge' });
  }
}

/** Fecha del campo (aaaa-mm-dd) como instante de inicio de ese día en la zona local. */
function dayStart(value: string | undefined, plusDays = 0): string | undefined {
  if (!value) return undefined;
  const d = new Date(value + 'T00:00:00');
  if (Number.isNaN(d.getTime())) return undefined;
  d.setDate(d.getDate() + plusDays);
  return d.toISOString();
}
