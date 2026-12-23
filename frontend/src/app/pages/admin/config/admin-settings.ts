import { Component, computed, inject, signal } from '@angular/core';
import { DatePipe, JsonPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../../api/api';
import { listSystemSettingHistory } from '../../../api/fn/admin-taxonomy-menu-controller/list-system-setting-history';
import { listSystemSettings } from '../../../api/fn/admin-taxonomy-menu-controller/list-system-settings';
import { revertSystemSetting } from '../../../api/fn/admin-taxonomy-menu-controller/revert-system-setting';
import { updateSystemSetting } from '../../../api/fn/admin-taxonomy-menu-controller/update-system-setting';
import { SettingChangeView } from '../../../api/models/setting-change-view';
import { SettingView } from '../../../api/models/setting-view';
import { AuthService } from '../../../core/auth/auth.service';
import { problemKey } from '../../../core/errors/problem';
import { LanguageService } from '../../../core/i18n/language.service';
import { Dialogs } from '../../../shared/dialogs';
import { I18nInput, I18nText } from '../../../shared/i18n-input';

/** Valor en edición de un ajuste (según su tipo). */
interface Draft {
  bool?: boolean;
  num?: number | null;
  list?: string[];
  map?: Record<string, number | null>;
  text?: string;
  texts?: I18nText;
}

/**
 * Ajustes del sistema (/admin/settings, ADR-090): formularios según el tipo que declara cada
 * módulo (interruptores, números con límites, listas de dominios como chips y una cifra por
 * tipo de contenido), agrupados, con quién los cambió por última vez, su historial y «volver a
 * este valor». Un ajuste que ningún módulo declara se muestra en solo lectura.
 */
@Component({
  selector: 'hc-admin-settings',
  imports: [
    DatePipe,
    JsonPipe,
    FormsModule,
    I18nInput,
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSlideToggleModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.settings.title') }}</h1>
      <p class="muted">{{ t('admin.settings.lead') }}</p>

      @for (g of groups(); track g.name) {
        <section class="group" [attr.aria-labelledby]="'sg-' + g.name">
          <h2 [id]="'sg-' + g.name">{{ t('admin.settings.groups.' + g.name) }}</h2>
          @for (s of g.settings; track s.key) {
            @let d = drafts()[s.key];
            <div class="setting">
              <div class="label">
                <strong>{{ t('admin.settings.keys.' + s.key) }}</strong>
                @if (s.description) {
                  <span class="muted small">{{ s.description }}</span>
                }
                <span class="muted small mono">{{ s.key }}</span>
              </div>
              <div class="control">
                @switch (s.definition?.type) {
                  @case ('BOOLEAN') {
                    <mat-slide-toggle
                      [checked]="!!d.bool"
                      [disabled]="!canWrite"
                      (change)="save(s, $event.checked)"
                      [aria-label]="t('admin.settings.keys.' + s.key)"
                    />
                  }
                  @case ('INTEGER') {
                    <mat-form-field subscriptSizing="dynamic" class="num">
                      <input
                        matInput
                        type="number"
                        [min]="s.definition?.min ?? null"
                        [max]="s.definition?.max ?? null"
                        [(ngModel)]="d.num"
                        [disabled]="!canWrite"
                        [attr.aria-label]="t('admin.settings.keys.' + s.key)"
                      />
                      <mat-hint>{{
                        t('admin.settings.range', {
                          min: s.definition?.min,
                          max: s.definition?.max,
                        })
                      }}</mat-hint>
                    </mat-form-field>
                    @if (canWrite) {
                      <button
                        mat-stroked-button
                        (click)="save(s, d.num)"
                        [disabled]="d.num === s.value"
                      >
                        {{ t('common.save') }}
                      </button>
                    }
                  }
                  @case ('DOMAIN_LIST') {
                    <div class="wide">
                      @if (d.list?.length) {
                        <mat-chip-set [attr.aria-label]="t('admin.settings.keys.' + s.key)">
                          @for (v of d.list; track v) {
                            <mat-chip (removed)="removeDomain(s, v)" [removable]="canWrite">
                              {{ v }}
                              @if (canWrite) {
                                <button
                                  matChipRemove
                                  [attr.aria-label]="t('admin.settings.remove', { value: v })"
                                >
                                  <mat-icon>cancel</mat-icon>
                                </button>
                              }
                            </mat-chip>
                          }
                        </mat-chip-set>
                      } @else {
                        <p class="muted small">{{ t('admin.settings.emptyList') }}</p>
                      }
                      @if (canWrite) {
                        <mat-form-field subscriptSizing="dynamic" class="add">
                          <mat-label>{{ t('admin.settings.addDomain') }}</mat-label>
                          <input
                            #domain
                            matInput
                            (keydown.enter)="
                              $event.preventDefault(); addDomain(s, domain.value); domain.value = ''
                            "
                          />
                        </mat-form-field>
                      }
                    </div>
                  }
                  @case ('INTEGER_MAP') {
                    <div class="map">
                      @for (k of s.definition?.options ?? []; track k) {
                        <mat-form-field subscriptSizing="dynamic" class="num">
                          <mat-label>{{ t('admin.settings.mapKeys.' + k) }}</mat-label>
                          <input
                            matInput
                            type="number"
                            [min]="s.definition?.min ?? null"
                            [max]="s.definition?.max ?? null"
                            [(ngModel)]="d.map![k]"
                            [disabled]="!canWrite"
                          />
                        </mat-form-field>
                      }
                    </div>
                    @if (canWrite) {
                      <button mat-stroked-button (click)="save(s, cleanMap(d.map!))">
                        {{ t('common.save') }}
                      </button>
                    }
                  }
                  @case ('EMAIL') {
                    <mat-form-field subscriptSizing="dynamic" class="email">
                      <input
                        matInput
                        type="email"
                        maxlength="254"
                        [(ngModel)]="d.text"
                        [disabled]="!canWrite"
                        [attr.aria-label]="t('admin.settings.keys.' + s.key)"
                      />
                    </mat-form-field>
                    @if (canWrite) {
                      <button
                        mat-stroked-button
                        (click)="save(s, d.text)"
                        [disabled]="d.text === s.value"
                      >
                        {{ t('common.save') }}
                      </button>
                    }
                  }
                  @case ('TEXT_I18N') {
                    <hc-i18n-input
                      class="wide"
                      [label]="t('admin.settings.text')"
                      [multiline]="true"
                      [required]="false"
                      [(value)]="d.texts!"
                    />
                    @if (canWrite) {
                      <button mat-stroked-button (click)="save(s, d.texts)">
                        {{ t('common.save') }}
                      </button>
                    }
                  }
                  @default {
                    <code class="mono">{{ s.value | json }}</code>
                  }
                }
              </div>
              <div class="meta muted small">
                @if (s.updatedBy) {
                  {{
                    t('admin.settings.lastChange', {
                      user: s.updatedBy,
                      date: (s.updatedAt | date: 'short' : undefined : lang.current()),
                    })
                  }}
                }
                <button
                  mat-button
                  class="small-btn"
                  (click)="toggleHistory(s.key)"
                  [attr.aria-expanded]="open() === s.key"
                >
                  <mat-icon>history</mat-icon>{{ t('admin.settings.history') }}
                </button>
              </div>
              @if (open() === s.key) {
                <ul class="history">
                  @for (c of history(); track c.id) {
                    <li>
                      <span class="mono">{{ c.oldValue | json }} → {{ c.newValue | json }}</span>
                      <span class="muted small">
                        &#64;{{ c.changedBy ?? '—' }} ·
                        {{ c.changedAt | date: 'short' : undefined : lang.current() }}
                      </span>
                      @if (canWrite) {
                        <button mat-button (click)="revert(s, c)">
                          {{ t('admin.settings.revert') }}
                        </button>
                      }
                    </li>
                  } @empty {
                    <li class="muted">{{ t('admin.settings.noHistory') }}</li>
                  }
                </ul>
              }
            </div>
          }
        </section>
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
      font-size: 12px;
    }
    .group {
      max-width: 960px;
      margin-bottom: 24px;
      h2 {
        font: var(--mat-sys-title-medium);
        margin: 16px 0 8px;
      }
    }
    .setting {
      display: grid;
      grid-template-columns: minmax(200px, 1fr) minmax(0, 1.4fr);
      gap: 8px 24px;
      padding: 14px 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      .meta {
        grid-column: 1 / -1;
        display: flex;
        align-items: center;
        gap: 8px;
      }
      .history {
        grid-column: 1 / -1;
      }
    }
    .label {
      display: flex;
      flex-direction: column;
      gap: 2px;
    }
    .control {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      align-items: center;
    }
    .num {
      width: 140px;
    }
    .email {
      flex: 1 1 240px;
    }
    .wide {
      width: 100%;
      .add {
        width: 100%;
        margin-top: 8px;
      }
    }
    .map {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
    .small-btn {
      margin-left: auto;
    }
    .history {
      list-style: none;
      margin: 0;
      padding: 0 0 0 12px;
      border-left: 2px solid var(--mat-sys-outline-variant);
      li {
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        gap: 4px 12px;
        padding: 4px 0;
      }
    }
    @media (max-width: 719.98px) {
      .setting {
        grid-template-columns: minmax(0, 1fr);
      }
    }
  `,
})
export class AdminSettings {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);
  protected readonly lang = inject(LanguageService);
  protected readonly canWrite = inject(AuthService).hasPermission('config.settings.write');

  private readonly settings = signal<SettingView[]>([]);
  protected readonly drafts = signal<Record<string, Draft>>({});
  protected readonly open = signal<string | null>(null);
  protected readonly history = signal<SettingChangeView[]>([]);
  protected readonly groups = computed(() => {
    const out = new Map<string, SettingView[]>();
    for (const s of this.settings()) {
      const g = s.definition?.group ?? 'other';
      out.set(g, [...(out.get(g) ?? []), s]);
    }
    return [...out.entries()]
      .sort(([a], [b]) => (a === 'other' ? 1 : b === 'other' ? -1 : a.localeCompare(b)))
      .map(([name, settings]) => ({
        name,
        settings: settings.sort((a, b) => (a.definition?.order ?? 0) - (b.definition?.order ?? 0)),
      }));
  });

  constructor() {
    this.load();
  }

  private load(): void {
    this.api
      .invoke(listSystemSettings)
      .then((list) => {
        this.settings.set(list);
        const drafts: Record<string, Draft> = {};
        for (const s of list) drafts[s.key] = this.draftOf(s);
        this.drafts.set(drafts);
      })
      .catch((e) => this.error(e));
  }

  private draftOf(s: SettingView): Draft {
    const v = s.value as unknown;
    switch (s.definition?.type) {
      case 'BOOLEAN':
        return { bool: v === true };
      case 'INTEGER':
        return { num: typeof v === 'number' ? v : null };
      case 'DOMAIN_LIST':
        return { list: Array.isArray(v) ? (v as string[]) : [] };
      case 'INTEGER_MAP': {
        const map: Record<string, number | null> = {};
        const current = (v ?? {}) as Record<string, number>;
        for (const k of s.definition.options ?? []) map[k] = current[k] ?? null;
        return { map };
      }
      case 'EMAIL':
        return { text: typeof v === 'string' ? v : '' };
      case 'TEXT_I18N':
        return { texts: { ...((v ?? {}) as I18nText) } };
      default:
        return {};
    }
  }

  protected cleanMap(map: Record<string, number | null>): Record<string, number> {
    const out: Record<string, number> = {};
    for (const [k, v] of Object.entries(map)) if (v !== null && v !== undefined) out[k] = Number(v);
    return out;
  }

  protected addDomain(s: SettingView, raw: string): void {
    const value = raw.trim();
    if (!value) return;
    const list = [...(this.drafts()[s.key].list ?? []), value];
    this.save(s, list);
  }

  protected removeDomain(s: SettingView, value: string): void {
    this.save(
      s,
      (this.drafts()[s.key].list ?? []).filter((v) => v !== value),
    );
  }

  protected save(s: SettingView, value: unknown): void {
    this.api
      .invoke(updateSystemSetting, { key: s.key, body: { value: value as object } })
      .then((updated) => {
        this.replace(updated);
        this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2500 });
        if (this.open() === s.key) this.loadHistory(s.key);
      })
      .catch((e) => {
        this.error(e);
        this.drafts.update((d) => ({ ...d, [s.key]: this.draftOf(s) }));
      });
  }

  private replace(updated: SettingView): void {
    this.settings.update((list) => list.map((x) => (x.key === updated.key ? updated : x)));
    this.drafts.update((d) => ({ ...d, [updated.key]: this.draftOf(updated) }));
  }

  protected toggleHistory(key: string): void {
    if (this.open() === key) {
      this.open.set(null);
      return;
    }
    this.open.set(key);
    this.loadHistory(key);
  }

  private loadHistory(key: string): void {
    this.history.set([]);
    this.api
      .invoke(listSystemSettingHistory, { key })
      .then((h) => this.history.set(h))
      .catch(() => this.history.set([]));
  }

  protected async revert(s: SettingView, c: SettingChangeView): Promise<void> {
    const ok = await this.dialogs.confirm(
      this.i18n.translate('admin.settings.revertConfirm', { value: JSON.stringify(c.oldValue) }),
    );
    if (!ok) return;
    this.api
      .invoke(revertSystemSetting, { key: s.key, body: { changeId: c.id } })
      .then((updated) => {
        this.replace(updated);
        this.loadHistory(s.key);
      })
      .catch((e) => this.error(e));
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
