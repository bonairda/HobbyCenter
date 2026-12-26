import { computed, Component, inject, signal } from '@angular/core';
import { DatePipe, KeyValuePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatTabsModule } from '@angular/material/tabs';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getUserSubscription } from '../../api/fn/entitlements-controller/get-user-subscription';
import { grantEntitlement } from '../../api/fn/entitlements-controller/grant-entitlement';
import { listRoles } from '../../api/fn/admin-user-controller/list-roles';
import { updateUser } from '../../api/fn/admin-user-controller/update-user';
import { lockAgain } from '../../api/fn/entitlements-controller/lock-again';
import { unlockEverything } from '../../api/fn/entitlements-controller/unlock-everything';
import { updateUserSubscription } from '../../api/fn/entitlements-controller/update-user-subscription';
import { userEntitlements } from '../../api/fn/entitlements-controller/user-entitlements';
import { Subscription } from '../../api/models/subscription';
import { GrantRequest } from '../../api/models/grant-request';
import { AdminUserEntitlements } from '../../api/models/admin-user-entitlements';
import { AdminUserView } from '../../api/models/admin-user-view';
import { AuthService } from '../../core/auth/auth.service';
import { LanguageService } from '../../core/i18n/language.service';
import { problemCode } from '../../core/errors/problem';

type EditableStatus = 'PENDING_VERIFICATION' | 'ACTIVE' | 'SUSPENDED';

/** Detalle de usuario: estado, roles y entitlements (concesiones manuales). */
@Component({
  selector: 'hc-admin-user-dialog',
  imports: [
    MatIconModule,
    RouterLink,
    DatePipe,
    KeyValuePipe,
    FormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatSlideToggleModule,
    MatTabsModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>&#64;{{ user.username }}</h2>
      <mat-dialog-content>
        <p class="meta">
          {{ user.email }} · {{ t('admin.users.createdAt') }}
          {{ user.createdAt | date: 'medium' : undefined : language.current() }}
          @if (user.lastLoginAt) {
            · {{ t('admin.users.lastLogin') }}
            {{ user.lastLoginAt | date: 'medium' : undefined : language.current() }}
          }
        </p>
        @if (error(); as code) {
          <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
        }
        <mat-tab-group animationDuration="0ms">
          <mat-tab [label]="t('admin.users.account')">
            <div class="tab">
              @if (user.status === 'DELETED') {
                <div class="notice info">{{ t('admin.users.deletedNotice') }}</div>
              } @else {
                <mat-form-field>
                  <mat-label>{{ t('admin.users.status') }}</mat-label>
                  <mat-select [(ngModel)]="status" [disabled]="!canWrite">
                    @for (s of statuses; track s) {
                      <mat-option [value]="s">{{ t('status.' + s) }}</mat-option>
                    }
                  </mat-select>
                </mat-form-field>
              }
              <h3>{{ t('admin.users.roles') }}</h3>
              @for (role of roles(); track role) {
                <mat-checkbox
                  [checked]="selectedRoles().has(role)"
                  [disabled]="
                    !canWrite || role === 'USER' || (isPrivileged(role) && !canManageRoles)
                  "
                  (change)="toggleRole(role, $event.checked)"
                >
                  {{ role }}
                </mat-checkbox>
              }
            </div>
          </mat-tab>
          <mat-tab [label]="t('admin.users.entitlements')">
            <div class="tab">
              @if (subscription(); as sub) {
                <section class="subscription">
                  <h3>{{ t('admin.users.subscription.title') }}</h3>
                  <p>
                    {{ t('admin.users.subscription.current', { plan: sub.plan }) }}
                    @if (sub.provider) {
                      · {{ t('admin.users.subscription.provider.' + sub.provider) }}
                    }
                    @if (sub.endsAt) {
                      ·
                      {{
                        t('admin.users.subscription.until', {
                          date: (sub.endsAt | date: 'mediumDate'),
                        })
                      }}
                    }
                  </p>
                  @if (sub.provider === 'STRIPE') {
                    <p class="hint">{{ t('admin.users.subscription.stripeHint') }}</p>
                  }
                  @if (canGrant) {
                    <div class="grant">
                      <mat-form-field subscriptSizing="dynamic">
                        <mat-label>{{ t('admin.users.subscription.endsAt') }}</mat-label>
                        <input matInput type="date" [(ngModel)]="premiumUntil" [min]="today" />
                      </mat-form-field>
                      <button
                        mat-flat-button
                        type="button"
                        (click)="setPlan('PREMIUM')"
                        [disabled]="!premiumUntil"
                      >
                        {{
                          sub.plan === 'PREMIUM'
                            ? t('admin.users.subscription.extend')
                            : t('admin.users.subscription.give')
                        }}
                      </button>
                      <button mat-button type="button" (click)="extend(30)">
                        +30 {{ t('admin.users.subscription.days') }}
                      </button>
                      <button mat-button type="button" (click)="extend(365)">
                        +1 {{ t('admin.users.subscription.year') }}
                      </button>
                      @if (sub.plan !== 'FREE') {
                        <button mat-button type="button" class="danger" (click)="setPlan('FREE')">
                          {{ t('admin.users.subscription.remove') }}
                        </button>
                      }
                    </div>
                  }
                </section>
              }
              @if (canGrant && entitlements()) {
                <button
                  mat-stroked-button
                  type="button"
                  class="unlock"
                  (click)="toggleEverything()"
                  [disabled]="saving()"
                >
                  <mat-icon>{{ unlocked() ? 'lock' : 'lock_open' }}</mat-icon>{{
                    t(unlocked() ? 'admin.users.lockAgain' : 'admin.users.unlockAll')
                  }}
                </button>
              }
              @if (entitlements()?.effective; as eff) {
                @if (canGrant) {
                  <mat-slide-toggle
                    class="raffles"
                    [checked]="eff.features['raffles.create'].enabled"
                    (change)="allowRaffles($event.checked)"
                    >{{ t('admin.users.raffles') }}</mat-slide-toggle
                  >
                }
                <p>
                  {{ t('settings.account.plan') }}: <strong>{{ eff.plan }}</strong>
                </p>
                <table class="features">
                  @for (f of eff.features | keyvalue; track f.key) {
                    <tr>
                      <td>{{ f.key }}</td>
                      <td>{{ f.value.enabled ? '✔' : '—' }}</td>
                      <td>{{ f.value.limit ?? (f.value.enabled ? '∞' : '') }}</td>
                      <td class="source">{{ f.value.source }}</td>
                    </tr>
                  }
                </table>
                @if (canGrant) {
                  <h3>{{ t('admin.users.grant') }}</h3>
                  <div class="grant">
                    <mat-form-field>
                      <mat-label>{{ t('admin.users.feature') }}</mat-label>
                      <mat-select [(ngModel)]="grantFeature">
                        @for (f of eff.features | keyvalue; track f.key) {
                          <mat-option [value]="f.key">{{ f.key }}</mat-option>
                        }
                      </mat-select>
                    </mat-form-field>
                    <mat-slide-toggle [(ngModel)]="grantEnabled">{{
                      t('admin.users.enabled')
                    }}</mat-slide-toggle>
                    <mat-form-field>
                      <mat-label>{{ t('admin.users.limit') }}</mat-label>
                      <input matInput type="number" min="0" [(ngModel)]="grantLimit" />
                    </mat-form-field>
                    <mat-form-field>
                      <mat-label>{{ t('admin.users.reason') }}</mat-label>
                      <input matInput maxlength="255" [(ngModel)]="grantReason" />
                    </mat-form-field>
                    <button
                      mat-stroked-button
                      type="button"
                      [disabled]="!grantFeature"
                      (click)="grant()"
                    >
                      {{ t('admin.users.grantButton') }}
                    </button>
                  </div>
                }
              }
            </div>
          </mat-tab>
        </mat-tab-group>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        @if (canAudit) {
          <a
            mat-button
            class="audit-link"
            routerLink="/admin/audit"
            [queryParams]="{ actor: user.id }"
            [mat-dialog-close]="changed"
            ><mat-icon>policy</mat-icon>{{ t('admin.audit.userActivity') }}</a
          >
        }
        <button mat-button type="button" [mat-dialog-close]="changed">
          {{ t('common.close') }}
        </button>
        @if (canWrite && user.status !== 'DELETED') {
          <button mat-flat-button type="button" (click)="save()" [disabled]="saving()">
            {{ t('common.save') }}
          </button>
        }
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .meta {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .tab {
      display: flex;
      flex-direction: column;
      padding-top: 16px;
    }
    h3 {
      font: var(--mat-sys-title-small);
      margin: 16px 0 4px;
    }
    .raffles {
      display: block;
      margin: 16px 0;
    }
    .features {
      width: 100%;
      border-collapse: collapse;
      font: var(--mat-sys-body-small);
      td {
        padding: 4px 8px;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
      }
      .source {
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .subscription .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .unlock {
      align-self: flex-start;
      margin-top: 12px;
    }
    .danger {
      color: var(--mat-sys-error);
    }
    .grant {
      display: flex;
      flex-direction: column;
    }
  `,
})
export class AdminUserDialog {
  private readonly api = inject(Api);
  private readonly ref = inject(MatDialogRef<AdminUserDialog>);
  private readonly auth = inject(AuthService);
  protected readonly language = inject(LanguageService);
  protected user = inject<AdminUserView>(MAT_DIALOG_DATA);

  protected readonly canWrite = this.auth.hasPermission('admin.user.write');
  protected readonly canManageRoles = this.auth.hasPermission('admin.role.manage');
  protected readonly canGrant = this.auth.hasPermission('admin.entitlement.grant');
  protected readonly canAudit = this.auth.hasPermission('audit.read');
  protected readonly statuses: EditableStatus[] = ['PENDING_VERIFICATION', 'ACTIVE', 'SUSPENDED'];
  protected status = this.user.status;
  protected readonly roles = signal<string[]>([]);
  protected readonly selectedRoles = signal(new Set(this.user.roles));
  protected readonly entitlements = signal<AdminUserEntitlements | null>(null);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected changed = false;

  /** Suscripción activa (plan, proveedor y fin). */
  protected readonly subscription = signal<Subscription | null>(null);
  protected premiumUntil = '';
  protected readonly today = new Date().toISOString().substring(0, 10);

  protected grantFeature = '';
  protected grantEnabled = true;
  protected grantLimit: number | null = null;
  protected grantReason = '';

  constructor() {
    void this.api.invoke(listRoles).then((roles) => this.roles.set(roles.map((r) => r.code)));
    void this.loadEntitlements();
  }

  isPrivileged(role: string): boolean {
    return role === 'ADMIN' || role === 'SUPER_ADMIN';
  }

  toggleRole(role: string, checked: boolean): void {
    const next = new Set(this.selectedRoles());
    if (checked) next.add(role);
    else next.delete(role);
    this.selectedRoles.set(next);
  }

  async save(): Promise<void> {
    this.saving.set(true);
    this.error.set(null);
    try {
      this.user = await this.api.invoke(updateUser, {
        id: this.user.id,
        body: { status: this.status, roles: [...this.selectedRoles()] },
      });
      this.changed = true;
      this.ref.close(true);
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.saving.set(false);
    }
  }

  /** Tiene lo que da «Desbloquear todo» (ADR-319). */
  protected readonly unlocked = computed(() =>
    this.entitlements()?.grants?.some((g) => g.reason === 'unlock-all'),
  );

  async toggleEverything(): Promise<void> {
    this.error.set(null);
    this.saving.set(true);
    try {
      this.entitlements.set(
        await this.api.invoke(this.unlocked() ? lockAgain : unlockEverything, {
          userId: this.user.id,
        }),
      );
      this.changed = true;
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.saving.set(false);
    }
  }

  /** Organizar sorteos a su nombre (ADR-326). */
  protected allowRaffles(enabled: boolean): Promise<void> {
    return this.give({ featureKey: 'raffles.create', enabled });
  }

  grant(): Promise<void> {
    return this.give({
      featureKey: this.grantFeature,
      enabled: this.grantEnabled,
      limit: this.grantLimit ?? undefined,
      reason: this.grantReason || undefined,
    });
  }

  private async give(body: GrantRequest): Promise<void> {
    this.error.set(null);
    try {
      const res = await this.api.invoke(grantEntitlement, {
        userId: this.user.id,
        body,
      });
      this.entitlements.set(res);
      this.changed = true;
    } catch (e) {
      this.error.set(problemCode(e));
    }
  }

  private async loadEntitlements(): Promise<void> {
    this.entitlements.set(await this.api.invoke(userEntitlements, { userId: this.user.id }));
    const sub = await this.api
      .invoke(getUserSubscription, { userId: this.user.id })
      .catch(() => null);
    this.subscription.set(sub);
    this.premiumUntil = sub?.endsAt ? sub.endsAt.substring(0, 10) : '';
  }

  /** Alarga desde el fin actual (o desde hoy) los días indicados. */
  extend(days: number): void {
    const sub = this.subscription();
    const base =
      sub?.plan === 'PREMIUM' && sub.endsAt && new Date(sub.endsAt) > new Date()
        ? new Date(sub.endsAt)
        : new Date();
    base.setDate(base.getDate() + days);
    this.premiumUntil = base.toISOString().substring(0, 10);
    void this.setPlan('PREMIUM');
  }

  /** Da, alarga o quita Premium a mano (hasta el final del día elegido). */
  async setPlan(plan: 'PREMIUM' | 'FREE'): Promise<void> {
    this.error.set(null);
    try {
      const endsAt =
        plan === 'PREMIUM' && this.premiumUntil
          ? new Date(this.premiumUntil + 'T23:59:59').toISOString()
          : undefined;
      this.subscription.set(
        await this.api.invoke(updateUserSubscription, {
          userId: this.user.id,
          body: { plan, endsAt },
        }),
      );
      this.entitlements.set(await this.api.invoke(userEntitlements, { userId: this.user.id }));
      this.changed = true;
    } catch (e) {
      this.error.set(problemCode(e));
    }
  }
}
