import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { createRole } from '../../api/fn/admin-roles-controller/create-role';
import { deleteRole } from '../../api/fn/admin-roles-controller/delete-role';
import { listPermissions } from '../../api/fn/admin-roles-controller/list-permissions';
import { listRoleDetails } from '../../api/fn/admin-roles-controller/list-role-details';
import { updateRole } from '../../api/fn/admin-roles-controller/update-role';
import { AdminRoleView } from '../../api/models/admin-role-view';
import { PermissionView } from '../../api/models/permission-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { Dialogs } from '../../shared/dialogs';

interface Draft {
  /** null = rol nuevo */
  original: string | null;
  code: string;
  es: string;
  en: string;
  permissions: Set<string>;
}

/**
 * Roles y permisos (/admin/roles, ADR-089): los del sistema se consultan; los personalizados se
 * crean, editan y borran con admin.role.manage. Los permisos se agrupan por su prefijo
 * (admin, content, moderation…). Los cambios llegan a cada persona en su siguiente renovación de
 * sesión (como mucho 15 minutos).
 */
@Component({
  selector: 'hc-admin-roles',
  imports: [
    FormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatExpansionModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <div class="head">
        <div>
          <h1 class="page-title">{{ t('admin.roles.title') }}</h1>
          <p class="muted">{{ t('admin.roles.lead') }}</p>
        </div>
        @if (canManage && !draft()) {
          <button mat-flat-button (click)="startNew()">
            <mat-icon>add</mat-icon>{{ t('admin.roles.new') }}
          </button>
        }
      </div>

      @if (draft(); as d) {
        <form class="editor" (submit)="$event.preventDefault(); save()">
          <h2>
            {{ d.original ? t('admin.roles.editing', { code: d.original }) : t('admin.roles.new') }}
          </h2>
          <div class="row">
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('admin.roles.code') }}</mat-label>
              <input
                matInput
                name="code"
                [(ngModel)]="d.code"
                [disabled]="!!d.original"
                maxlength="30"
                pattern="[A-Za-z][A-Za-z0-9_]{2,29}"
                required
              />
              <mat-hint>{{ t('admin.roles.codeHint') }}</mat-hint>
            </mat-form-field>
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('admin.roles.nameEs') }}</mat-label>
              <input matInput name="es" [(ngModel)]="d.es" maxlength="80" required />
            </mat-form-field>
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('admin.roles.nameEn') }}</mat-label>
              <input matInput name="en" [(ngModel)]="d.en" maxlength="80" />
            </mat-form-field>
          </div>
          <h3>{{ t('admin.roles.permissions', { count: d.permissions.size }) }}</h3>
          <div class="groups">
            @for (g of groups(); track g.prefix) {
              <fieldset>
                <legend>{{ g.prefix }}</legend>
                @for (p of g.items; track p.code) {
                  <mat-checkbox
                    [checked]="d.permissions.has(p.code)"
                    (change)="togglePermission(p.code, $event.checked)"
                  >
                    <span class="mono">{{ p.code }}</span>
                    @if (p.description) {
                      <span class="muted small"> — {{ p.description }}</span>
                    }
                  </mat-checkbox>
                }
              </fieldset>
            }
          </div>
          <div class="save-bar">
            <button mat-flat-button type="submit" [disabled]="!d.es.trim() || !d.permissions.size">
              {{ t('common.save') }}
            </button>
            <button mat-button type="button" (click)="draft.set(null)">
              {{ t('common.cancel') }}
            </button>
          </div>
        </form>
      }

      <mat-accordion class="roles" multi>
        @for (r of roles(); track r.code) {
          <mat-expansion-panel>
            <mat-expansion-panel-header>
              <mat-panel-title>
                <strong>{{ name(r) }}</strong>
                <span class="mono muted">&nbsp;{{ r.code }}</span>
              </mat-panel-title>
              <mat-panel-description>
                {{ r.system ? t('admin.roles.system') : t('admin.roles.custom') }} ·
                {{ t('admin.roles.memberCount', { count: r.members }) }} ·
                {{ t('admin.roles.permissions', { count: r.permissions.length }) }}
              </mat-panel-description>
            </mat-expansion-panel-header>
            <ul class="perms">
              @for (p of r.permissions; track p) {
                <li class="mono">{{ p }}</li>
              }
            </ul>
            @if (canManage && !r.system) {
              <div class="buttons">
                <button mat-stroked-button (click)="startEdit(r)">
                  <mat-icon>edit</mat-icon>{{ t('common.edit') }}
                </button>
                <button mat-button class="danger" (click)="remove(r)">
                  <mat-icon>delete</mat-icon>{{ t('common.delete') }}
                </button>
              </div>
            }
          </mat-expansion-panel>
        }
      </mat-accordion>
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      align-items: flex-start;
      gap: 12px;
    }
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
    .editor {
      max-width: 960px;
      padding: 16px;
      margin-bottom: 16px;
      border-radius: var(--hc-radius);
      border: 1px solid var(--mat-sys-outline-variant);
      h2 {
        font: var(--mat-sys-title-medium);
        margin: 0 0 12px;
      }
      h3 {
        font: var(--mat-sys-title-small);
        margin: 16px 0 8px;
      }
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: 12px;
      mat-form-field {
        flex: 1;
        min-width: 200px;
      }
    }
    .groups {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
      gap: 12px;
    }
    fieldset {
      margin: 0;
      padding: 8px 12px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      display: flex;
      flex-direction: column;
      legend {
        font: var(--mat-sys-label-large);
        padding: 0 4px;
      }
    }
    .buttons {
      display: flex;
      gap: 8px;
      margin-top: 12px;
    }
    .roles {
      display: block;
      max-width: 960px;
    }
    .perms {
      columns: 2 260px;
      margin: 0;
      padding-left: 18px;
    }
    .danger {
      color: var(--mat-sys-error);
    }
  `,
})
export class AdminRoles {
  private readonly api = inject(Api);
  private readonly dialogs = inject(Dialogs);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly lang = inject(LanguageService);
  protected readonly canManage = inject(AuthService).hasPermission('admin.role.manage');

  protected readonly roles = signal<AdminRoleView[]>([]);
  private readonly permissions = signal<PermissionView[]>([]);
  protected readonly draft = signal<Draft | null>(null);
  protected readonly groups = computed(() => {
    const out = new Map<string, PermissionView[]>();
    for (const p of this.permissions()) {
      const prefix = p.code.split('.')[0];
      out.set(prefix, [...(out.get(prefix) ?? []), p]);
    }
    return [...out.entries()].map(([prefix, items]) => ({ prefix, items }));
  });

  constructor() {
    this.load();
    this.api
      .invoke(listPermissions)
      .then((p) => this.permissions.set(p))
      .catch(() => this.permissions.set([]));
  }

  private load(): void {
    this.api
      .invoke(listRoleDetails)
      .then((r) => this.roles.set(r))
      .catch(() => this.roles.set([]));
  }

  protected name(r: AdminRoleView): string {
    return r.name[this.lang.current()] || r.name['es'] || r.code;
  }

  protected startNew(): void {
    this.draft.set({
      original: null,
      code: '',
      es: '',
      en: '',
      permissions: new Set(['admin.access']),
    });
  }

  protected startEdit(r: AdminRoleView): void {
    this.draft.set({
      original: r.code,
      code: r.code,
      es: r.name['es'] ?? '',
      en: r.name['en'] ?? '',
      permissions: new Set(r.permissions),
    });
  }

  protected togglePermission(code: string, on: boolean): void {
    const d = this.draft();
    if (!d) return;
    const next = new Set(d.permissions);
    if (on) next.add(code);
    else next.delete(code);
    this.draft.set({ ...d, permissions: next });
  }

  protected save(): void {
    const d = this.draft();
    if (!d) return;
    const body = {
      code: d.code.trim().toUpperCase(),
      name: { es: d.es.trim(), en: d.en.trim() || d.es.trim() },
      permissions: [...d.permissions],
    };
    const request = d.original
      ? this.api.invoke(updateRole, { code: d.original, body })
      : this.api.invoke(createRole, { body });
    request
      .then(() => {
        this.snack.open(this.i18n.translate('admin.roles.saved'), undefined, { duration: 4000 });
        this.draft.set(null);
        this.load();
      })
      .catch((e) => this.error(e));
  }

  protected async remove(r: AdminRoleView): Promise<void> {
    const ok = await this.dialogs.confirm(
      this.i18n.translate('admin.roles.deleteConfirm', { code: r.code, count: r.members }),
      { danger: true },
    );
    if (!ok) return;
    this.api
      .invoke(deleteRole, { code: r.code })
      .then(() => this.load())
      .catch((e) => this.error(e));
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
