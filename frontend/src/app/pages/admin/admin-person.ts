import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { addUserNote } from '../../api/fn/admin-people-controller/add-user-note';
import { deleteUserNote } from '../../api/fn/admin-people-controller/delete-user-note';
import { impersonateUser } from '../../api/fn/admin-people-controller/impersonate-user';
import { listUserFacts } from '../../api/fn/admin-people-controller/list-user-facts';
import { listUserNotes } from '../../api/fn/admin-people-controller/list-user-notes';
import { listUserSessions } from '../../api/fn/admin-people-controller/list-user-sessions';
import { revokeAllUserSessions } from '../../api/fn/admin-people-controller/revoke-all-user-sessions';
import { revokeUserSession } from '../../api/fn/admin-people-controller/revoke-user-session';
import { getUser } from '../../api/fn/admin-user-controller/get-user';
import { getUserSecurity } from '../../api/fn/security-controller/get-user-security';
import { resetUserMfa } from '../../api/fn/security-controller/reset-user-mfa';
import { AdminUserSecurityView } from '../../api/models/admin-user-security-view';
import { listAuditEntries } from '../../api/fn/audit-controller/list-audit-entries';
import { AdminNoteView } from '../../api/models/admin-note-view';
import { AdminUserFact } from '../../api/models/admin-user-fact';
import { AdminUserView } from '../../api/models/admin-user-view';
import { AuditEntryView } from '../../api/models/audit-entry-view';
import { UserSessionView } from '../../api/models/user-session-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { Dialogs } from '../../shared/dialogs';
import { EmptyState } from '../../shared/states';
import { AdminUserDialog } from './admin-user-dialog';
import { Loading } from '../../shared/loading';

/**
 * Ficha de una persona en el panel (/admin/users/:id, ADR-089): sus datos, lo que ha hecho,
 * sesiones abiertas (cerrarlas), notas internas, su historial en la auditoría y «ver como esta
 * persona» para darle soporte.
 */
@Component({
  selector: 'hc-admin-person',
  imports: [
    Loading,
    DatePipe,
    DecimalPipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
    EmptyState,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (user(); as u) {
        <header class="head">
          <div>
            <h1 class="page-title">&#64;{{ u.username }}</h1>
            <p class="muted">
              {{ u.email }} ·
              <span class="chip" [class]="'chip ' + u.status">{{ t('status.' + u.status) }}</span> ·
              {{ [...u.roles].sort().join(', ') }}
            </p>
            <p class="muted small">
              {{
                t('admin.person.since', {
                  date: (u.createdAt | date: 'mediumDate' : undefined : lang.current()),
                })
              }}
              @if (u.lastLoginAt) {
                ·
                {{
                  t('admin.person.lastLogin', {
                    date: (u.lastLoginAt | date: 'short' : undefined : lang.current()),
                  })
                }}
              }
            </p>
          </div>
          <div class="actions">
            <a mat-stroked-button [routerLink]="['/u', u.username]">
              <mat-icon>person</mat-icon>{{ t('admin.person.profile') }}
            </a>
            <button mat-stroked-button (click)="edit(u)">
              <mat-icon>edit</mat-icon>{{ t('admin.person.edit') }}
            </button>
            @if (canImpersonate && u.status === 'ACTIVE') {
              <button mat-flat-button (click)="viewAs(u)">
                <mat-icon>visibility</mat-icon>{{ t('admin.person.viewAs') }}
              </button>
            }
          </div>
        </header>

        <section aria-labelledby="facts-title">
          <h2 id="facts-title">{{ t('admin.person.factsTitle') }}</h2>
          <div class="facts">
            @for (f of facts(); track f.key) {
              @if (f.route) {
                <a class="fact" [routerLink]="route(f, u)">
                  <mat-icon aria-hidden="true">{{ f.icon || 'insights' }}</mat-icon>
                  <span class="value">{{ f.value | number: undefined : lang.current() }}</span>
                  <span class="label">{{ t('admin.person.facts.' + f.key) }}</span>
                </a>
              } @else {
                <div class="fact">
                  <mat-icon aria-hidden="true">{{ f.icon || 'insights' }}</mat-icon>
                  <span class="value">{{ f.value | number: undefined : lang.current() }}</span>
                  <span class="label">{{ t('admin.person.facts.' + f.key) }}</span>
                </div>
              }
            }
          </div>
        </section>

        @if (security(); as sec) {
          <section aria-labelledby="security-title">
            <div class="section-head">
              <h2 id="security-title">{{ t('admin.person.securityTitle') }}</h2>
              @if (canWrite && sec.mfaEnabled) {
                <button mat-button class="danger" (click)="resetMfa()">
                  <mat-icon>phonelink_erase</mat-icon>{{ t('admin.person.mfaReset') }}
                </button>
              }
            </div>
            <p>
              <mat-icon aria-hidden="true" class="inline">{{
                sec.mfaEnabled ? 'verified_user' : 'gpp_maybe'
              }}</mat-icon>
              {{ sec.mfaEnabled ? t('admin.person.mfaOn') : t('admin.person.mfaOff') }}
              @if (sec.mfaRequired) {
                <span class="muted small"> · {{ t('admin.person.mfaNeeded') }}</span>
              }
            </p>
            @if (sec.recent.length) {
              <h3>{{ t('admin.person.securityRecent') }}</h3>
              <ul class="list">
                @for (e of sec.recent; track e.id) {
                  <li>
                    <div class="grow">
                      <strong>{{ t('settings.security.events.' + e.type) }}</strong>
                      <span class="muted small">
                        {{ e.createdAt | date: 'short' : undefined : lang.current() }}
                        @if (e.device) {
                          · {{ e.device }}
                        }
                        @if (e.ip) {
                          · {{ e.ip }}
                        }
                      </span>
                    </div>
                  </li>
                }
              </ul>
            }
          </section>
        }

        <section aria-labelledby="sessions-title">
          <div class="section-head">
            <h2 id="sessions-title">{{ t('admin.person.sessionsTitle') }}</h2>
            @if (canWrite && sessions().length) {
              <button mat-button class="danger" (click)="revoke(null)">
                <mat-icon>logout</mat-icon>{{ t('admin.person.revokeAll') }}
              </button>
            }
          </div>
          @if (sessions().length) {
            <ul class="list">
              @for (s of sessions(); track s.id) {
                <li>
                  <mat-icon aria-hidden="true">devices</mat-icon>
                  <div class="grow">
                    <strong>{{ device(s.userAgent) }}</strong>
                    <span class="muted small">
                      {{ s.ip ?? '—' }} ·
                      {{
                        t('admin.person.lastUsed', {
                          date: (s.lastUsedAt | date: 'short' : undefined : lang.current()),
                        })
                      }}
                      ·
                      {{
                        t('admin.person.started', {
                          date: (s.startedAt | date: 'short' : undefined : lang.current()),
                        })
                      }}
                    </span>
                  </div>
                  @if (canWrite) {
                    <button mat-button (click)="revoke(s)">{{ t('admin.person.revoke') }}</button>
                  }
                </li>
              }
            </ul>
          } @else {
            <p class="muted">{{ t('admin.person.noSessions') }}</p>
          }
        </section>

        <section aria-labelledby="notes-title">
          <h2 id="notes-title">{{ t('admin.person.notesTitle') }}</h2>
          <p class="muted small">{{ t('admin.person.notesLead') }}</p>
          @if (canWrite) {
            <form class="note-form" (submit)="$event.preventDefault(); addNote()">
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('admin.person.newNote') }}</mat-label>
                <textarea
                  matInput
                  rows="2"
                  maxlength="2000"
                  name="note"
                  [(ngModel)]="draft"
                ></textarea>
              </mat-form-field>
              <button mat-flat-button type="submit" [disabled]="!draft.trim()">
                {{ t('common.save') }}
              </button>
            </form>
          }
          <ul class="list">
            @for (n of notes(); track n.id) {
              <li>
                <mat-icon aria-hidden="true">sticky_note_2</mat-icon>
                <div class="grow">
                  <span class="pre">{{ n.body }}</span>
                  <span class="muted small">
                    &#64;{{ n.author ?? '—' }} ·
                    {{ n.createdAt | date: 'short' : undefined : lang.current() }}
                  </span>
                </div>
                @if (canWrite) {
                  <button
                    mat-icon-button
                    (click)="removeNote(n)"
                    [attr.aria-label]="t('admin.person.deleteNote')"
                  >
                    <mat-icon>delete</mat-icon>
                  </button>
                }
              </li>
            } @empty {
              <li class="muted">{{ t('admin.person.noNotes') }}</li>
            }
          </ul>
        </section>

        @if (canAudit) {
          <section aria-labelledby="history-title">
            <div class="section-head">
              <h2 id="history-title">{{ t('admin.person.historyTitle') }}</h2>
              <a mat-button routerLink="/admin/audit" [queryParams]="{ actor: '@' + u.username }">{{
                t('admin.person.allHistory')
              }}</a>
            </div>
            <ul class="list">
              @for (e of history(); track e.id) {
                <li>
                  <mat-icon aria-hidden="true">history</mat-icon>
                  <div class="grow">
                    <span class="mono">{{ e.action }}</span>
                    <span class="muted small">
                      {{ e.occurredAt | date: 'short' : undefined : lang.current()
                      }}{{ e.ip ? ' · ' + e.ip : '' }}
                    </span>
                  </div>
                </li>
              } @empty {
                <li class="muted">{{ t('admin.person.noHistory') }}</li>
              }
            </ul>
          </section>
        }
      } @else if (notFound()) {
        <hc-empty-state icon="person_off" [title]="t('admin.person.notFound')" />
      } @else {
        <hc-loading />
      }
    </ng-container>
  `,
  styles: `
    mat-icon.inline {
      vertical-align: middle;
      margin-right: 4px;
    }
    .head {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      gap: 16px;
      align-items: flex-start;
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
    h2 {
      font: var(--mat-sys-title-medium);
      margin: 24px 0 8px;
    }
    .section-head {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 12px;
      max-width: 860px;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
      margin: 4px 0 0;
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .chip {
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      font: var(--mat-sys-label-medium);
      background: var(--mat-sys-surface-container-highest);
      &.ACTIVE {
        background: var(--mat-sys-primary-container);
        color: var(--mat-sys-on-primary-container);
      }
      &.SUSPENDED {
        background: var(--mat-sys-error-container);
        color: var(--mat-sys-on-error-container);
      }
    }
    .facts {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
      gap: 12px;
      max-width: 860px;
    }
    .fact {
      display: flex;
      flex-direction: column;
      gap: 2px;
      padding: 14px;
      border-radius: var(--hc-radius);
      border: 1px solid var(--mat-sys-outline-variant);
      background: var(--mat-sys-surface-container-low);
      color: inherit;
      text-decoration: none;
      mat-icon {
        color: var(--mat-sys-primary);
      }
      .value {
        font: var(--mat-sys-headline-small);
      }
      .label {
        font: var(--mat-sys-body-small);
        color: var(--mat-sys-on-surface-variant);
      }
    }
    a.fact:hover {
      background: var(--mat-sys-surface-container-high);
    }
    .list {
      list-style: none;
      margin: 0;
      padding: 0;
      max-width: 860px;
      li {
        display: flex;
        align-items: center;
        gap: 12px;
        padding: 10px 0;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
      }
    }
    .grow {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
    }
    .pre {
      white-space: pre-line;
    }
    .mono {
      font-family: ui-monospace, monospace;
      font-size: 13px;
    }
    .note-form {
      display: flex;
      gap: 12px;
      align-items: flex-start;
      max-width: 860px;
      mat-form-field {
        flex: 1;
      }
    }
    .danger {
      color: var(--mat-sys-error);
    }
  `,
})
export class AdminPerson {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly dialog = inject(MatDialog);
  private readonly dialogs = inject(Dialogs);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly auth = inject(AuthService);
  protected readonly lang = inject(LanguageService);

  readonly id = input.required<string>();

  protected readonly canWrite = this.auth.hasPermission('admin.user.write');
  protected readonly canAudit = this.auth.hasPermission('audit.read');
  protected readonly canImpersonate = this.auth.hasPermission('admin.impersonate');
  protected readonly user = signal<AdminUserView | null>(null);
  protected readonly notFound = signal(false);
  protected readonly facts = signal<AdminUserFact[]>([]);
  protected readonly sessions = signal<UserSessionView[]>([]);
  protected readonly security = signal<AdminUserSecurityView | null>(null);
  protected readonly notes = signal<AdminNoteView[]>([]);
  protected readonly history = signal<AuditEntryView[]>([]);
  protected draft = '';

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => void this.load(id));
    });
  }

  private async load(id: string): Promise<void> {
    this.notFound.set(false);
    try {
      const u = await this.api.invoke(getUser, { id });
      this.user.set(u);
      void this.api
        .invoke(listUserFacts, { id })
        .then((f) => this.facts.set(f))
        .catch(() => this.facts.set([]));
      this.loadSessions();
      this.loadSecurity();
      this.loadNotes();
      if (this.canAudit) {
        this.api
          .invoke(listAuditEntries, { actor: '@' + u.username, size: 10 })
          .then((p) => this.history.set(p.content))
          .catch(() => this.history.set([]));
      }
    } catch {
      this.user.set(null);
      this.notFound.set(true);
    }
  }

  private loadSessions(): void {
    this.api
      .invoke(listUserSessions, { id: this.id() })
      .then((s) => this.sessions.set(s))
      .catch(() => this.sessions.set([]));
  }

  private loadSecurity(): void {
    this.api
      .invoke(getUserSecurity, { id: this.id() })
      .then((s) => this.security.set(s))
      .catch(() => this.security.set(null));
  }

  /** Quita la verificación en dos pasos (perdió el móvil y los códigos). */
  protected async resetMfa(): Promise<void> {
    const ok = await this.dialogs.confirm(this.i18n.translate('admin.person.mfaResetConfirm'), {
      danger: true,
    });
    if (!ok) return;
    try {
      await this.api.invoke(resetUserMfa, { id: this.id() });
      this.snack.open(this.i18n.translate('admin.person.mfaResetDone'), undefined, {
        duration: 3000,
      });
      this.loadSecurity();
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    }
  }

  private loadNotes(): void {
    this.api
      .invoke(listUserNotes, { id: this.id() })
      .then((n) => this.notes.set(n))
      .catch(() => this.notes.set([]));
  }

  /** «:username» en las rutas de las cifras. */
  protected route(f: AdminUserFact, u: AdminUserView): string {
    return (f.route ?? '').replace(':username', u.username);
  }

  /** Navegador y sistema, a partir del user agent. */
  protected device(ua?: string | null): string {
    if (!ua) return this.i18n.translate('admin.person.unknownDevice');
    const browser = /Edg\//.test(ua)
      ? 'Edge'
      : /Firefox\//.test(ua)
        ? 'Firefox'
        : /Chrome\//.test(ua)
          ? 'Chrome'
          : /Safari\//.test(ua)
            ? 'Safari'
            : ua.split(/[ /]/)[0];
    const os = /Android/.test(ua)
      ? 'Android'
      : /iPhone|iPad/.test(ua)
        ? 'iOS'
        : /Windows/.test(ua)
          ? 'Windows'
          : /Mac OS/.test(ua)
            ? 'macOS'
            : /Linux/.test(ua)
              ? 'Linux'
              : '';
    return os ? `${browser} · ${os}` : browser;
  }

  protected edit(u: AdminUserView): void {
    this.dialog
      .open(AdminUserDialog, { data: u, width: '640px', maxWidth: '95vw' })
      .afterClosed()
      .subscribe((changed) => changed && this.load(this.id()));
  }

  protected async revoke(s: UserSessionView | null): Promise<void> {
    const ok = await this.dialogs.confirm(
      this.i18n.translate(s ? 'admin.person.revokeConfirm' : 'admin.person.revokeAllConfirm'),
      { danger: true },
    );
    if (!ok) return;
    const request = s
      ? this.api.invoke(revokeUserSession, { id: this.id(), sessionId: s.id })
      : this.api.invoke(revokeAllUserSessions, { id: this.id() });
    request
      .then(() => {
        this.snack.open(this.i18n.translate('admin.person.revoked'), undefined, { duration: 3000 });
        this.loadSessions();
      })
      .catch((e) => this.error(e));
  }

  protected addNote(): void {
    const body = this.draft.trim();
    if (!body) return;
    this.api
      .invoke(addUserNote, { id: this.id(), body: { body } })
      .then(() => {
        this.draft = '';
        this.loadNotes();
      })
      .catch((e) => this.error(e));
  }

  protected async removeNote(n: AdminNoteView): Promise<void> {
    if (
      !(await this.dialogs.confirm(this.i18n.translate('admin.person.deleteNoteConfirm'), {
        danger: true,
      }))
    )
      return;
    this.api
      .invoke(deleteUserNote, { id: this.id(), noteId: n.id })
      .then(() => this.loadNotes())
      .catch((e) => this.error(e));
  }

  /** Pide el motivo, empieza «ver como» y lleva al inicio como esa persona. */
  protected async viewAs(u: AdminUserView): Promise<void> {
    const reason = await this.dialogs.prompt({
      title: this.i18n.translate('admin.person.viewAsTitle', { user: u.username }),
      label: this.i18n.translate('admin.person.viewAsReason'),
      maxLength: 500,
    });
    if (reason === null) return;
    try {
      const v = await this.api.invoke(impersonateUser, { id: u.id, body: { reason } });
      await this.auth.startImpersonation(v.accessToken, v.username, v.expiresInSeconds);
      await this.router.navigateByUrl('/');
    } catch (e) {
      this.error(e);
    }
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
