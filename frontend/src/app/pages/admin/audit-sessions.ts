import { DatePipe } from '@angular/common';
import { Component, effect, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listUserSessions } from '../../api/fn/admin-people-controller/list-user-sessions';
import { revokeAllUserSessions } from '../../api/fn/admin-people-controller/revoke-all-user-sessions';
import { revokeUserSession } from '../../api/fn/admin-people-controller/revoke-user-session';
import { UserSessionView } from '../../api/models/user-session-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { Dialogs } from '../../shared/dialogs';

/**
 * Las sesiones que le quedan abiertas a quien le reutilizaron una (ADR-324). La reutilizada ya se cerró
 * sola al detectarlo: aquí se cierran las demás, de una en una o todas.
 */
@Component({
  selector: 'hc-audit-sessions',
  imports: [DatePipe, MatButtonModule, MatIconModule, RouterLink, TranslocoDirective],
  template: `
    <section *transloco="let t">
      <p>{{ t('admin.audit.sessions.closed') }}</p>
      @if (sessions(); as list) {
        <p>{{ t('admin.audit.sessions.left', { count: list.length }) }}</p>
        <ul>
          @for (s of list; track s.id) {
            <li>
              <span>
                {{ s.userAgent || t('admin.audit.sessions.unknown') }}
                <small
                  >{{ s.ip }} ·
                  {{ s.lastUsedAt | date: 'short' : undefined : lang.current() }}</small
                >
              </span>
              <button mat-button type="button" (click)="close(s)">
                {{ t('admin.person.revoke') }}
              </button>
            </li>
          }
        </ul>
        <div class="buttons">
          @if (list.length) {
            <button mat-flat-button type="button" (click)="close(null)">
              <mat-icon>logout</mat-icon>{{ t('admin.person.revokeAll') }}
            </button>
          }
          <a mat-button [routerLink]="['/admin/users', userId()]">{{
            t('admin.audit.sessions.person')
          }}</a>
        </div>
      }
    </section>
  `,
  styles: `
    section {
      margin: 8px 0 12px;
      padding: 12px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container);
    }
    p {
      margin: 0 0 4px;
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    li {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 12px;
      padding: 6px 0;
      span {
        min-width: 0;
        overflow-wrap: anywhere;
      }
      small {
        display: block;
        color: var(--mat-sys-on-surface-variant);
      }
      button {
        flex: none;
      }
    }
    .buttons {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin-top: 8px;
    }
  `,
})
export class AuditSessions {
  private readonly api = inject(Api);
  private readonly dialogs = inject(Dialogs);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly lang = inject(LanguageService);

  readonly userId = input.required<string>();
  protected readonly sessions = signal<UserSessionView[] | null>(null);

  constructor() {
    effect(() => void this.load(this.userId()));
  }

  private async load(id: string): Promise<void> {
    try {
      this.sessions.set(await this.api.invoke(listUserSessions, { id }));
    } catch (e) {
      this.say(problemKey(e));
    }
  }

  protected async close(s: UserSessionView | null): Promise<void> {
    const text = s ? 'admin.person.revokeConfirm' : 'admin.person.revokeAllConfirm';
    if (!(await this.dialogs.confirm(this.i18n.translate(text), { danger: true }))) return;
    const id = this.userId();
    try {
      await (s
        ? this.api.invoke(revokeUserSession, { id, sessionId: s.id })
        : this.api.invoke(revokeAllUserSessions, { id }));
      this.say('admin.person.revoked');
      await this.load(id);
    } catch (e) {
      this.say(problemKey(e));
    }
  }

  private say(key: string): void {
    this.snack.open(this.i18n.translate(key), undefined, { duration: 4000 });
  }
}
