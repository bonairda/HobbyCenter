import { saveFile } from '../../shared/files';
import {
  Component,
  computed,
  effect,
  inject,
  input,
  OnInit,
  signal,
  untracked,
} from '@angular/core';
import { DatePipe, KeyValuePipe } from '@angular/common';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getAuditStats } from '../../api/fn/audit-controller/get-audit-stats';
import { listAuditActions } from '../../api/fn/audit-controller/list-audit-actions';
import { listAuditEntries } from '../../api/fn/audit-controller/list-audit-entries';
import { AuditEntryView } from '../../api/models/audit-entry-view';
import { AuditStatsView } from '../../api/models/audit-stats-view';
import { AuthService } from '../../core/auth/auth.service';
import { LanguageService } from '../../core/i18n/language.service';
import { EmptyState, SkeletonGrid } from '../../shared/states';
import { AuditChart } from './admin-audit-chart';
import { AuditSessions } from './audit-sessions';

const PAGE = 50;
const FILTERS = ['action', 'actor', 'target', 'ip', 'from', 'to'] as const;
type FilterKey = (typeof FILTERS)[number];

/** Familias de acciones: icono y color propios en la gráfica y la lista. */
const FAMILIES: Record<string, string> = {
  auth: 'key',
  user: 'person',
  admin: 'shield_person',
  item: 'category',
};

/** Atajos de búsqueda frecuentes. */
const PRESETS = [
  { key: 'failed', action: 'auth.login_failed', icon: 'lock_person' },
  { key: 'reused', action: 'auth.refresh_token_reused', icon: 'gpp_maybe' },
  { key: 'access', action: 'auth.', icon: 'key' },
  { key: 'accounts', action: 'user.', icon: 'person' },
  { key: 'admin', action: 'admin.', icon: 'shield_person' },
  { key: 'catalog', action: 'item.', icon: 'category' },
];

/**
 * Registro de auditoría (/admin/audit, ADR-072): gráfica por día y familia (`AuditChart`), atajos, lo más
 * repetido (acciones, personas e IPs) y una línea de tiempo agrupada por días. Todo es
 * filtrable con un clic y los filtros viven en la URL (se pueden compartir y volver atrás).
 */
@Component({
  selector: 'hc-admin-audit',
  host: { class: 'hc-audit' },
  imports: [
    DatePipe,
    KeyValuePipe,
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatTooltipModule,
    TranslocoDirective,
    EmptyState,
    SkeletonGrid,
    AuditChart,
    AuditSessions,
  ],
  template: `
    <ng-container *transloco="let t">
      <header class="head">
        <div>
          <h1 class="page-title">{{ t('admin.audit.title') }}</h1>
        </div>
        <button mat-stroked-button (click)="exportCsv()" [disabled]="entries().length === 0">
          <mat-icon>download</mat-icon>{{ t('admin.audit.export') }}
        </button>
      </header>

      <!-- Atajos y periodo -->
      <div class="quick">
        <mat-chip-listbox [attr.aria-label]="t('admin.audit.presets')">
          @for (p of presets; track p.key) {
            <mat-chip-option
              [selected]="action() === p.action"
              (selectionChange)="setFilter('action', $event.selected ? p.action : null)"
              ><mat-icon matChipAvatar>{{ p.icon }}</mat-icon
              >{{ t('admin.audit.preset.' + p.key) }}</mat-chip-option
            >
          }
        </mat-chip-listbox>
        <mat-chip-listbox [attr.aria-label]="t('admin.audit.period')" class="periods">
          @for (d of periods; track d) {
            <mat-chip-option
              [selected]="periodDays() === d"
              (selectionChange)="setPeriod($event.selected ? d : null)"
              >{{ t('admin.audit.periods.' + d) }}</mat-chip-option
            >
          }
        </mat-chip-listbox>
      </div>

      <!-- Filtros activos -->
      @if (active().length) {
        <div class="active" role="list" [attr.aria-label]="t('admin.audit.activeFilters')">
          @for (f of active(); track f.key) {
            <span class="filter" role="listitem">
              <span class="k">{{ t('admin.audit.' + f.key) }}</span>
              <span class="v">{{ f.label }}</span>
              <button
                type="button"
                (click)="setFilter(f.key, null)"
                [attr.aria-label]="t('admin.audit.removeFilter')"
              >
                <mat-icon>close</mat-icon>
              </button>
            </span>
          }
          <button mat-button (click)="clear()">{{ t('admin.audit.clear') }}</button>
        </div>
      }

      <details class="more-filters">
        <summary><mat-icon>tune</mat-icon>{{ t('admin.audit.moreFilters') }}</summary>
        <form
          class="filters"
          (submit)="
            $event.preventDefault();
            apply(actorBox.value, targetBox.value, ipBox.value, fromBox.value, toBox.value)
          "
        >
          <mat-form-field>
            <mat-label>{{ t('admin.audit.action') }}</mat-label>
            <mat-select
              [value]="action() ?? ''"
              (selectionChange)="setFilter('action', $event.value || null)"
            >
              <mat-option value="">{{ t('admin.audit.anyAction') }}</mat-option>
              @for (a of actions(); track a) {
                <mat-option [value]="a">{{ label(a) }}</mat-option>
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
            <mat-label>{{ t('admin.audit.ip') }}</mat-label>
            <input matInput #ipBox [value]="ip() ?? ''" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('admin.audit.from') }}</mat-label>
            <input matInput type="date" #fromBox [value]="from() ?? ''" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('admin.audit.to') }}</mat-label>
            <input matInput type="date" #toBox [value]="to() ?? ''" />
          </mat-form-field>
          <button mat-flat-button type="submit">
            <mat-icon>filter_alt</mat-icon>{{ t('admin.audit.apply') }}
          </button>
        </form>
      </details>

      <!-- Gráfica y lo más repetido -->
      @if (stats(); as s) {
        <div class="overview">
          <hc-audit-chart
            [stats]="s"
            [total]="total() ?? 0"
            [to]="to()"
            [selected]="from() === to() ? from() : null"
            (day)="filterDay($event)"
          />

          <section class="tops">
            <div class="top">
              <h2>{{ t('admin.audit.topActions') }}</h2>
              @for (a of s.actions; track a.key) {
                <button type="button" class="top-row" (click)="setFilter('action', a.key)">
                  <mat-icon [attr.data-family]="family(a.key)">{{ icon(a.key) }}</mat-icon>
                  <span class="name">{{ label(a.key) }}</span>
                  <span class="n">{{ a.count }}</span>
                </button>
              }
            </div>
            <div class="top">
              <h2>{{ t('admin.audit.topActors') }}</h2>
              @for (a of s.actors; track a.id) {
                <button type="button" class="top-row" (click)="setFilter('actor', a.id)">
                  <mat-icon>person</mat-icon>
                  <span class="name">{{
                    a.username ? '@' + a.username : a.id.substring(0, 8) + '…'
                  }}</span>
                  <span class="n">{{ a.count }}</span>
                </button>
              } @empty {
                <p class="muted small">—</p>
              }
            </div>
            <div class="top">
              <h2>{{ t('admin.audit.topIps') }}</h2>
              @for (a of s.ips; track a.key) {
                <button type="button" class="top-row" (click)="setFilter('ip', a.key)">
                  <mat-icon>lan</mat-icon>
                  <span class="name mono">{{ a.key }}</span>
                  <span class="n">{{ a.count }}</span>
                </button>
              } @empty {
                <p class="muted small">—</p>
              }
            </div>
          </section>
        </div>
      }

      <!-- Línea de tiempo -->
      @if (loading() && entries().length === 0) {
        <hc-skeleton-grid [count]="6" layout="list" />
      } @else {
        @for (g of grouped(); track g.day) {
          <h3 class="day">{{ dayLabel(g.day) }}</h3>
          <ul class="entries">
            @for (e of g.entries; track e.id) {
              <li [class.open]="open() === e.id">
                <div class="row">
                  <span
                    class="badge"
                    [attr.data-family]="family(e.action)"
                    [class.warn]="isWarning(e.action)"
                  >
                    <mat-icon>{{ icon(e.action) }}</mat-icon>
                  </span>
                  <div class="main">
                    <span class="what" [class.warn]="isWarning(e.action)">{{
                      label(e.action)
                    }}</span>
                    <span class="people">
                      @if (e.actorId) {
                        <button type="button" class="link" (click)="setFilter('actor', e.actorId)">
                          {{
                            e.actorUsername
                              ? '@' + e.actorUsername
                              : e.actorId.substring(0, 8) + '…'
                          }}
                        </button>
                      } @else {
                        <span class="muted">{{ t('admin.audit.anonymous') }}</span>
                      }
                      @if (e.targetId && (e.targetType !== 'USER' || e.targetId !== e.actorId)) {
                        <mat-icon class="arrow">arrow_forward</mat-icon>
                        <button
                          type="button"
                          class="link"
                          (click)="setFilter('target', e.targetId)"
                        >
                          {{
                            e.targetUsername
                              ? '@' + e.targetUsername
                              : (e.targetType || '') + ' ' + e.targetId.substring(0, 8) + '…'
                          }}
                        </button>
                      }
                      @if (e.details['identifier']) {
                        <span class="muted">«{{ e.details['identifier'] }}»</span>
                      }
                    </span>
                  </div>
                  @if (e.ip) {
                    <button type="button" class="link ip mono" (click)="setFilter('ip', e.ip)">
                      {{ e.ip }}
                    </button>
                  }
                  <time
                    class="when muted"
                    [attr.datetime]="e.occurredAt"
                    [matTooltip]="
                      (e.occurredAt | date: 'medium' : undefined : lang.current()) ?? ''
                    "
                    >{{ e.occurredAt | date: 'HH:mm' : undefined : lang.current() }}</time
                  >
                  <button
                    mat-icon-button
                    type="button"
                    (click)="toggle(e.id)"
                    [attr.aria-expanded]="open() === e.id"
                    [attr.aria-label]="t('admin.audit.details')"
                  >
                    <mat-icon>{{ open() === e.id ? 'expand_less' : 'expand_more' }}</mat-icon>
                  </button>
                </div>
                @if (open() === e.id) {
                  @if (e.action === REUSED && e.actorId && auth.hasPermission('admin.user.write')) {
                    <hc-audit-sessions [userId]="e.actorId" />
                  }
                  <dl class="details">
                    <dt>{{ t('admin.audit.code') }}</dt>
                    <dd class="mono">{{ e.action }}</dd>
                    <dt>{{ t('admin.audit.when') }}</dt>
                    <dd>{{ e.occurredAt | date: 'full' : undefined : lang.current() }}</dd>
                    @if (e.actorId) {
                      <dt>{{ t('admin.audit.actor') }}</dt>
                      <dd class="mono">{{ e.actorId }}</dd>
                    }
                    @if (e.targetId) {
                      <dt>{{ t('admin.audit.target') }}</dt>
                      <dd class="mono">{{ e.targetType }} · {{ e.targetId }}</dd>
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
            }
          </ul>
        } @empty {
          <hc-empty-state icon="policy" [title]="t('admin.audit.empty')" />
        }
        @if (entries().length < (total() ?? 0)) {
          <div class="more">
            <button mat-stroked-button (click)="load(true)" [disabled]="loading()">
              {{ t('admin.audit.loadMore', { shown: entries().length, total: total() }) }}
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
    .small {
      font: var(--mat-sys-body-small);
    }
    .mono {
      font-family: ui-monospace, monospace;
      font-size: 13px;
    }
    .head {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      gap: 16px;
      flex-wrap: wrap;
    }
    .quick {
      display: flex;
      flex-wrap: wrap;
      gap: 8px 24px;
      margin-bottom: 12px;
    }
    .active {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      align-items: center;
      margin-bottom: 12px;
    }
    .filter {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      padding: 2px 4px 2px 12px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      font: var(--mat-sys-label-large);
      .v {
        max-width: 240px;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
      }
      button {
        all: unset;
        cursor: pointer;
        display: grid;
        place-items: center;
        width: 24px;
        height: 24px;
        border-radius: 50%;
        &:hover,
        &:focus-visible {
          background: color-mix(in srgb, currentColor 14%, transparent);
        }
        mat-icon {
          font-size: 16px;
          width: 16px;
          height: 16px;
        }
      }
    }
    .more-filters {
      margin-bottom: 16px;
      summary {
        cursor: pointer;
        display: inline-flex;
        align-items: center;
        gap: 6px;
        color: var(--mat-sys-primary);
        font: var(--mat-sys-label-large);
      }
    }
    .filters {
      display: flex;
      flex-wrap: wrap;
      gap: 12px;
      align-items: center;
      margin-top: 12px;
      mat-form-field {
        width: 190px;
      }
    }
    .overview {
      display: grid;
      grid-template-columns: minmax(0, 2fr) minmax(0, 1fr);
      gap: 16px;
      margin-bottom: 24px;
    }
    .top {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      padding: 16px;
      background: var(--mat-sys-surface-container-low);
    }
    h2 {
      font: var(--mat-sys-title-small);
      margin: 0 0 8px;
    }
    .tops {
      display: flex;
      flex-direction: column;
      gap: 12px;
    }
    .top-row {
      all: unset;
      box-sizing: border-box;
      cursor: pointer;
      width: 100%;
      display: flex;
      align-items: center;
      gap: 8px;
      padding: 4px 6px;
      border-radius: var(--hc-radius-sm);
      font: var(--mat-sys-body-medium);
      &:hover,
      &:focus-visible {
        background: var(--mat-sys-surface-container-high);
      }
      mat-icon {
        font-size: 18px;
        width: 18px;
        height: 18px;
        color: var(--fam, var(--mat-sys-on-surface-variant));
      }
      .name {
        flex: 1;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
      }
      .n {
        font-weight: 600;
      }
    }
    .day {
      position: sticky;
      top: 0;
      z-index: 1;
      font: var(--mat-sys-title-small);
      margin: 16px 0 8px;
      padding: 4px 0;
      background: var(--mat-sys-surface);
    }
    .entries {
      list-style: none;
      margin: 0;
      padding: 0;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      overflow: hidden;
      li + li {
        border-top: 1px solid var(--mat-sys-outline-variant);
      }
      li.open {
        background: var(--mat-sys-surface-container-low);
      }
    }
    .row {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 8px 8px 8px 12px;
    }
    .badge {
      flex: none;
      width: 36px;
      height: 36px;
      border-radius: 50%;
      display: grid;
      place-items: center;
      color: var(--fam, var(--fam-other));
      background: color-mix(in srgb, var(--fam, var(--fam-other)) 16%, transparent);
      mat-icon {
        font-size: 20px;
        width: 20px;
        height: 20px;
      }
      &.warn {
        color: var(--mat-sys-on-error-container);
        background: var(--mat-sys-error-container);
      }
    }
    .main {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
    }
    .what {
      font: var(--mat-sys-title-small);
      &.warn {
        color: var(--mat-sys-error);
      }
    }
    .people {
      display: flex;
      align-items: center;
      gap: 4px;
      flex-wrap: wrap;
      font: var(--mat-sys-body-small);
      .arrow {
        font-size: 14px;
        width: 14px;
        height: 14px;
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .link {
      all: unset;
      cursor: pointer;
      color: var(--mat-sys-primary);
      &:hover,
      &:focus-visible {
        text-decoration: underline;
      }
    }
    .ip {
      flex: none;
    }
    .when {
      flex: none;
      font: var(--mat-sys-body-small);
      min-width: 40px;
      text-align: right;
    }
    .details {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 4px 16px;
      margin: 0;
      padding: 4px 16px 16px 60px;
      font: var(--mat-sys-body-small);
      dt {
        color: var(--mat-sys-on-surface-variant);
      }
      dd {
        margin: 0;
        word-break: break-all;
      }
    }
    .more {
      display: flex;
      justify-content: center;
      margin: 16px 0;
    }
    @media (max-width: 900px) {
      .overview {
        grid-template-columns: 1fr;
      }
    }
    @media (max-width: 600px) {
      .row {
        flex-wrap: wrap;
      }
      .ip {
        order: 5;
        margin-left: 48px;
      }
      .filters mat-form-field {
        width: 100%;
      }
      .details {
        padding-left: 16px;
      }
    }
  `,
})
export class AdminAudit implements OnInit {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly i18n = inject(TranslocoService);
  protected readonly lang = inject(LanguageService);
  protected readonly auth = inject(AuthService);
  protected readonly REUSED = 'auth.refresh_token_reused';

  // Filtros desde la URL
  readonly action = input<string>();
  readonly actor = input<string>();
  readonly target = input<string>();
  readonly ip = input<string>();
  readonly from = input<string>();
  readonly to = input<string>();

  protected readonly presets = PRESETS;
  protected readonly periods = [1, 7, 30];
  protected readonly entries = signal<AuditEntryView[]>([]);
  protected readonly total = signal<number | null>(null);
  protected readonly stats = signal<AuditStatsView | null>(null);
  protected readonly loading = signal(false);
  protected readonly open = signal<string | null>(null);
  protected readonly actions = signal<string[]>([]);
  private page = 0;

  /** Filtros puestos, con un texto legible (para quitarlos uno a uno). */
  protected readonly active = computed(() => {
    const out: { key: FilterKey; label: string }[] = [];
    for (const key of FILTERS) {
      const value = this[key]();
      if (!value) continue;
      let label = value;
      if (key === 'action') label = this.label(value.endsWith('.') ? value + '*' : value);
      if (key === 'actor') {
        const known = this.stats()?.actors.find((a) => a.id === value)?.username;
        label = known ? '@' + known : value.length > 20 ? value.substring(0, 8) + '…' : value;
      }
      if (key === 'target') label = value.substring(0, 8) + '…';
      out.push({ key, label });
    }
    return out;
  });

  /** «Últimos N días» activo si el filtro de fechas coincide. */
  protected readonly periodDays = computed(() => {
    const from = this.from();
    if (!from || this.to()) return null;
    return this.periods.find((d) => from === isoDay(-d + 1)) ?? null;
  });

  /** Entradas agrupadas por día (local). */
  protected readonly grouped = computed(() => {
    const groups: { day: string; entries: AuditEntryView[] }[] = [];
    for (const e of this.entries()) {
      const day = localDay(new Date(e.occurredAt));
      const last = groups[groups.length - 1];
      if (last?.day === day) last.entries.push(e);
      else groups.push({ day, entries: [e] });
    }
    return groups;
  });

  constructor() {
    effect(() => {
      for (const key of FILTERS) this[key]();
      untracked(() => {
        this.load(false);
        this.loadStats();
      });
    });
  }

  ngOnInit(): void {
    this.api
      .invoke(listAuditActions)
      .then((list) => this.actions.set(list))
      .catch(() => this.actions.set([]));
  }

  private params() {
    return {
      action: this.action() || undefined,
      actor: this.actor() || undefined,
      target: this.target() || undefined,
      ip: this.ip() || undefined,
      from: dayStart(this.from()),
      to: dayStart(this.to(), 1),
    };
  }

  load(more: boolean): void {
    this.page = more ? this.page + 1 : 0;
    this.loading.set(true);
    if (!more) this.entries.set([]);
    this.api
      .invoke(listAuditEntries, { ...this.params(), page: this.page, size: PAGE })
      .then((p) => {
        this.entries.set(more ? [...this.entries(), ...p.content] : p.content);
        this.total.set(p.totalElements);
      })
      .catch(() => this.total.set(null))
      .finally(() => this.loading.set(false));
  }

  private loadStats(): void {
    this.api
      .invoke(getAuditStats, this.params())
      .then((s) => this.stats.set(s))
      .catch(() => this.stats.set(null));
  }

  protected setFilter(key: FilterKey, value: string | null): void {
    this.navigate({ [key]: value });
  }

  protected setPeriod(days: number | null): void {
    this.navigate({ from: days ? isoDay(-days + 1) : null, to: null });
  }

  protected filterDay(day: string): void {
    const on = this.from() === day && this.to() === day;
    this.navigate({ from: on ? null : day, to: on ? null : day });
  }

  protected apply(actor: string, target: string, ip: string, from: string, to: string): void {
    this.navigate({
      actor: actor.trim() || null,
      target: /^[0-9a-f-]{36}$/i.test(target.trim()) ? target.trim() : null,
      ip: ip.trim() || null,
      from: from || null,
      to: to || null,
    });
  }

  protected clear(): void {
    void this.router.navigate([], { queryParams: {} });
  }

  protected toggle(id: string): void {
    this.open.set(this.open() === id ? null : id);
  }

  protected family(action: string): string {
    const f = action.split('.')[0];
    return f in FAMILIES ? f : 'other';
  }

  protected icon(action: string): string {
    if (this.isWarning(action)) return 'warning';
    return FAMILIES[action.split('.')[0]] ?? 'history';
  }

  /** Nombre legible de la acción; si no hay traducción, el código. */
  protected label(action: string): string {
    const key =
      'admin.audit.actions.' + action.replace(/\*$/, '').replace(/\.$/, '').replaceAll('.', '_');
    const text = this.i18n.translate(key);
    const readable = text === key ? action : text;
    return action.endsWith('*')
      ? readable + ' (' + this.i18n.translate('admin.audit.all') + ')'
      : readable;
  }

  /** Acciones que conviene mirar dos veces. */
  protected isWarning(action: string): boolean {
    return /failed|reused|deleted|deletion|status_changed|roles_changed/.test(action);
  }

  protected dayLabel(day: string): string {
    if (day === localDay(new Date())) return this.i18n.translate('admin.audit.today');
    const y = new Date();
    y.setDate(y.getDate() - 1);
    if (day === localDay(y)) return this.i18n.translate('admin.audit.yesterday');
    return new Date(day + 'T12:00:00').toLocaleDateString(this.lang.current(), {
      weekday: 'long',
      day: 'numeric',
      month: 'long',
      year: 'numeric',
    });
  }

  protected show(value: unknown): string {
    return typeof value === 'object' ? JSON.stringify(value) : String(value);
  }

  /** Lo cargado ahora mismo (con los filtros) en CSV. */
  protected exportCsv(): void {
    const head = [
      'occurredAt',
      'action',
      'actor',
      'actorId',
      'targetType',
      'targetId',
      'target',
      'ip',
      'details',
    ];
    const rows = this.entries().map((e) => [
      e.occurredAt,
      e.action,
      e.actorUsername ?? '',
      e.actorId ?? '',
      e.targetType ?? '',
      e.targetId ?? '',
      e.targetUsername ?? '',
      e.ip ?? '',
      JSON.stringify(e.details ?? {}),
    ]);
    const csv = [head, ...rows]
      .map((r) => r.map((v) => '"' + String(v).replaceAll('"', '""') + '"').join(','))
      .join('\n');
    void saveFile(
      new Blob(['﻿' + csv], { type: 'text/csv;charset=utf-8' }),
      `audit-${localDay(new Date())}.csv`,
    );
  }

  private navigate(params: Record<string, string | null>): void {
    this.open.set(null);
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

function localDay(d: Date): string {
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
}

/** Hoy más {@code offset} días, en aaaa-mm-dd local. */
function isoDay(offset: number): string {
  const d = new Date();
  d.setDate(d.getDate() + offset);
  return localDay(d);
}
