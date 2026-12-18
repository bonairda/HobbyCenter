import { KeepTab } from '../../../shared/back-link';
import { Component, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTabsModule } from '@angular/material/tabs';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../../api/api';
import { getNotificationStats } from '../../../api/fn/notification-admin-controller/get-notification-stats';
import { listAccountEmails } from '../../../api/fn/account-emails-controller/list-account-emails';
import { listNotificationChannels } from '../../../api/fn/notification-admin-controller/list-notification-channels';
import { listNotificationTemplates } from '../../../api/fn/notification-admin-controller/list-notification-templates';
import { updateAccountEmail } from '../../../api/fn/account-emails-controller/update-account-email';
import { updateNotificationChannel } from '../../../api/fn/notification-admin-controller/update-notification-channel';
import { updateNotificationTemplate } from '../../../api/fn/notification-admin-controller/update-notification-template';
import { AccountEmailView } from '../../../api/models/account-email-view';
import { NotificationChannelView } from '../../../api/models/notification-channel-view';
import { DeliveryStatsView } from '../../../api/models/delivery-stats-view';
import { NotificationTemplateView } from '../../../api/models/notification-template-view';
import { AuthService } from '../../../core/auth/auth.service';
import { problemKey } from '../../../core/errors/problem';
import { I18nInput } from '../../../shared/i18n-input';

/**
 * Notificaciones (/admin/notifications): interruptor global por canal con estadísticas de
 * entregas, textos de email y push por tipo de aviso (ADR-045) y textos de los emails de
 * cuenta (verificación y recuperación de contraseña, de Identity).
 */
@Component({
  selector: 'hc-admin-notifications',
  imports: [
    KeepTab,
    MatButtonModule,
    MatIconModule,
    MatSlideToggleModule,
    MatTabsModule,
    TranslocoDirective,
    I18nInput,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.notifications.title') }}</h1>
      <mat-tab-group hcKeepTab animationDuration="0ms">
        <mat-tab [label]="t('admin.notifications.channels')">
          <p class="muted">{{ t('admin.notifications.channelsLead') }}</p>
          @for (c of channels(); track c.code) {
            <div class="row">
              <strong class="code">{{ t('admin.notifications.channel.' + c.code) }}</strong>
              <mat-slide-toggle
                [checked]="c.enabled"
                [disabled]="!canWrite || c.code === 'IN_APP'"
                (change)="toggleChannel(c, $event.checked)"
              >
                {{ t(c.enabled ? 'admin.notifications.on' : 'admin.notifications.off') }}
              </mat-slide-toggle>
              @if (!c.configured) {
                <span class="warn"
                  ><mat-icon inline>warning</mat-icon>
                  {{ t('admin.notifications.notConfigured') }}</span
                >
              }
              <span class="stats">{{ stats(c.code) }}</span>
            </div>
          }
        </mat-tab>

        <mat-tab [label]="t('admin.notifications.templates')">
          <p class="muted">{{ t('admin.notifications.templatesLead') }}</p>
          @for (tp of templates(); track tp.code) {
            <div class="template">
              <h2>
                {{
                  tp.code === 'DIGEST'
                    ? t('admin.notifications.digest')
                    : t('settings.notifications.type.' + tp.code)
                }}
              </h2>
              <hc-i18n-input [label]="t('admin.notifications.subject')" [(value)]="tp.title" />
              <hc-i18n-input [label]="t('admin.notifications.body')" [(value)]="tp.body" />
              @if (canWrite) {
                <button mat-stroked-button (click)="saveTemplate(tp)">
                  {{ t('common.save') }}
                </button>
              }
            </div>
          }
        </mat-tab>

        <mat-tab [label]="t('admin.notifications.accountEmails')">
          <p class="muted">{{ t('admin.notifications.accountEmailsLead') }}</p>
          @for (e of accountEmails(); track e.code) {
            <div class="template">
              <h2>{{ t('admin.notifications.accountEmail.' + e.code) }}</h2>
              <hc-i18n-input [label]="t('admin.notifications.subject')" [(value)]="e.subject" />
              <hc-i18n-input [label]="t('admin.notifications.intro')" [(value)]="e.intro" />
              <hc-i18n-input [label]="t('admin.notifications.button')" [(value)]="e.button" />
              <hc-i18n-input [label]="t('admin.notifications.outro')" [(value)]="e.outro" />
              @if (canWrite) {
                <button mat-stroked-button (click)="saveAccountEmail(e)">
                  {{ t('common.save') }}
                </button>
              }
            </div>
          }
        </mat-tab>
      </mat-tab-group>
    </ng-container>
  `,
  styles: `
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 24px;
      padding: 12px 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .code {
      width: 140px;
    }
    .warn {
      color: var(--mat-sys-error);
      font: var(--mat-sys-body-small);
    }
    .stats {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .template {
      padding: 12px 0 16px;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      max-width: 720px;
      display: flex;
      flex-direction: column;
      gap: 8px;
      align-items: flex-start;
      hc-i18n-input {
        width: 100%;
      }
    }
    h2 {
      font: var(--mat-sys-title-small);
      margin: 0;
    }
  `,
})
export class AdminNotifications implements OnInit {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly canWrite = inject(AuthService).hasPermission('config.write');
  protected readonly channels = signal<NotificationChannelView[]>([]);
  protected readonly templates = signal<NotificationTemplateView[]>([]);
  protected readonly accountEmails = signal<AccountEmailView[]>([]);
  private readonly deliveryStats = signal<DeliveryStatsView[]>([]);

  ngOnInit(): void {
    this.api.invoke(listNotificationChannels).then((c) => this.channels.set(c));
    this.api.invoke(getNotificationStats).then((s) => this.deliveryStats.set(s));
    this.api
      .invoke(listNotificationTemplates)
      .then((t) => this.templates.set(t.map((x) => ({ ...x }))));
    this.api
      .invoke(listAccountEmails)
      .then((e) => this.accountEmails.set(e.map((x) => ({ ...x }))));
  }

  protected saveAccountEmail(e: AccountEmailView): void {
    this.api
      .invoke(updateAccountEmail, {
        code: e.code,
        body: { subject: e.subject, intro: e.intro, button: e.button, outro: e.outro },
      })
      .then(() =>
        this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2000 }),
      )
      .catch((err) => this.error(err));
  }

  /** Resumen de entregas de los últimos 7 días del canal. */
  protected stats(channel: string): string {
    const rows = this.deliveryStats().filter((s) => s.channel === channel);
    if (channel === 'IN_APP' || rows.length === 0) return '';
    return this.i18n.translate('admin.notifications.stats', {
      list: rows
        .map((r) => `${this.i18n.translate('admin.notifications.status.' + r.status)}: ${r.count}`)
        .join(' · '),
    });
  }

  protected toggleChannel(c: NotificationChannelView, enabled: boolean): void {
    this.api
      .invoke(updateNotificationChannel, { code: c.code, body: { enabled } })
      .then((v) => this.channels.update((list) => list.map((x) => (x.code === v.code ? v : x))))
      .catch((e) => this.error(e));
  }

  protected saveTemplate(tp: NotificationTemplateView): void {
    this.api
      .invoke(updateNotificationTemplate, {
        code: tp.code,
        body: { title: tp.title, body: tp.body },
      })
      .then(() =>
        this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2000 }),
      )
      .catch((e) => this.error(e));
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
