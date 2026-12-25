import { Component, computed, inject, Injector, OnInit, signal } from '@angular/core';
import { SwPush } from '@angular/service-worker';
import { firstValueFrom } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { RouterLink } from '@angular/router';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getMyNotificationPreferences } from '../../api/fn/notification-controller/get-my-notification-preferences';
import { getMyNotificationSettings } from '../../api/fn/notification-controller/get-my-notification-settings';
import { getPushConfig } from '../../api/fn/notification-controller/get-push-config';
import { registerMyDevice } from '../../api/fn/notification-controller/register-my-device';
import { removeMyDevice } from '../../api/fn/notification-controller/remove-my-device';
import { sendTestPush } from '../../api/fn/notification-controller/send-test-push';
import { updateMyNotificationPreferences } from '../../api/fn/notification-controller/update-my-notification-preferences';
import { updateMyNotificationSettings } from '../../api/fn/notification-controller/update-my-notification-settings';
import { AuthService } from '../../core/auth/auth.service';
import { previewMyDigest } from '../../api/fn/digest-controller/preview-my-digest';
import { DigestPreviewView } from '../../api/models/digest-preview-view';
import { NotificationPreferenceView } from '../../api/models/notification-preference-view';
import { problemKey } from '../../core/errors/problem';
import type { AppPushState } from '../../core/native/native-app';
import { isNativeApp } from '../../core/native/platform';

type Channel = 'inApp' | 'email' | 'push';

/**
 * Ajustes de notificaciones (/settings/notifications): qué avisos llegan por cada canal
 * (bandeja, email, push), resumen por email (con la opción de agrupar en él los avisos y su vista
 * previa, ADR-083) y avisos push en este navegador (ADR-045).
 */
@Component({
  selector: 'hc-notification-settings',
  imports: [
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatSelectModule,
    MatSlideToggleModule,
    RouterLink,
    TranslocoDirective,
  ],
  template: `
    <div class="form-grid" *transloco="let t">
      <p class="lead">{{ t('settings.notifications.lead') }}</p>

      <table class="prefs">
        <caption class="sr-only">
          {{
            t('settings.notifications.tableCaption')
          }}
        </caption>
        <thead>
          <tr>
            <th scope="col"></th>
            <th scope="col">{{ t('settings.notifications.channel.inApp') }}</th>
            <th scope="col">{{ t('settings.notifications.channel.email') }}</th>
            <th scope="col">{{ t('settings.notifications.channel.push') }}</th>
          </tr>
        </thead>
        <tbody>
          @for (p of shown(); track p.type) {
            <tr>
              <th scope="row">{{ t('settings.notifications.type.' + p.type) }}</th>
              @for (c of channels; track c) {
                <td>
                  <mat-checkbox
                    [checked]="!!p[c]"
                    (change)="toggle(p.type, c, $event.checked)"
                    [aria-label]="
                      t('settings.notifications.type.' + p.type) +
                      ' · ' +
                      t('settings.notifications.channel.' + c)
                    "
                  />
                </td>
              }
            </tr>
          }
        </tbody>
      </table>
      @if (dirty()) {
        <div class="save-bar">
          <button mat-flat-button (click)="save()" [disabled]="saving()">
            {{ t('common.save') }}
          </button>
        </div>
      }

      <h2>{{ t('settings.notifications.digestTitle') }}</h2>
      <p class="lead">{{ t('settings.notifications.digestLead') }}</p>
      <mat-form-field class="digest">
        <mat-label>{{ t('settings.notifications.digest') }}</mat-label>
        <mat-select [value]="digest()" (selectionChange)="setDigest($event.value, groupEmails())">
          @for (d of digests; track d) {
            <mat-option [value]="d">{{ t('settings.notifications.digestOption.' + d) }}</mat-option>
          }
        </mat-select>
      </mat-form-field>
      <mat-slide-toggle
        [checked]="groupEmails()"
        [disabled]="digest() === 'NONE'"
        (change)="setDigest(digest(), $event.checked)"
        >{{ t('settings.notifications.groupEmails') }}</mat-slide-toggle
      >
      <p class="hint">{{ t('settings.notifications.groupEmailsHint') }}</p>

      @if (preview(); as p) {
        <section class="preview" [attr.aria-label]="t('settings.notifications.previewTitle')">
          <h3>{{ t('settings.notifications.previewTitle') }}</h3>
          @if (!p.unreadCount && !p.sections.length) {
            <p class="hint">{{ t('settings.notifications.previewEmpty') }}</p>
          } @else {
            @if (p.unreadCount) {
              <p>
                <a routerLink="/notifications">{{
                  t('settings.notifications.previewUnread', { count: p.unreadCount })
                }}</a>
              </p>
            }
            @for (s of p.sections; track s.key) {
              <h4>{{ s.title }}</h4>
              <ul>
                @for (e of s.entries; track e.path + e.title) {
                  <li>
                    <a [routerLink]="e.path">{{ e.title }}</a>
                    @if (e.detail) {
                      <span class="hint"> · {{ e.detail }}</span>
                    }
                  </li>
                }
              </ul>
              @if (s.total > s.entries.length) {
                <p class="hint">
                  {{
                    t('settings.notifications.previewMore', { count: s.total - s.entries.length })
                  }}
                </p>
              }
            }
          }
        </section>
      }

      <h2>{{ t('settings.notifications.pushTitle') }}</h2>
      @if (native) {
        <p class="lead" role="status">
          {{ t('settings.notifications.app.' + (appPush() ?? 'checking')) }}
        </p>
        @if (appPush() === 'denied') {
          <a mat-stroked-button routerLink="/settings/app">{{ t('settings.app.title') }}</a>
        }
      } @else if (!pushAvailable()) {
        <p class="lead">
          <mat-icon inline>info</mat-icon> {{ t('settings.notifications.pushUnavailable') }}
        </p>
      } @else if (subscribed()) {
        <p class="lead">{{ t('settings.notifications.pushOn') }}</p>
        <div>
          <button mat-stroked-button (click)="unsubscribe()">
            {{ t('settings.notifications.pushDisable') }}
          </button>
        </div>
      } @else {
        <p class="lead">{{ t('settings.notifications.pushOff') }}</p>
        <div>
          <button mat-flat-button (click)="subscribe()">
            <mat-icon>notifications_active</mat-icon>{{ t('settings.notifications.pushEnable') }}
          </button>
        </div>
      }
      @if (subscribed() || appPush() === 'on') {
        <div>
          <button mat-stroked-button type="button" (click)="testPush()" [disabled]="testing()">
            <mat-icon>send</mat-icon>{{ t('settings.notifications.test') }}
          </button>
        </div>
        @if (testResult(); as r) {
          <p class="hint" role="status">{{ r }}</p>
        }
      }
    </div>
  `,
  styles: `
    .lead {
      color: var(--mat-sys-on-surface-variant);
    }
    h2 {
      font: var(--mat-sys-title-medium);
      margin: 24px 0 0;
    }
    .prefs {
      border-collapse: collapse;
      max-width: 640px;
      th,
      td {
        padding: 2px 8px;
        text-align: center;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
      }
      th[scope='row'] {
        text-align: left;
        font-weight: normal;
      }
      thead th {
        font: var(--mat-sys-label-large);
      }
    }
    .sr-only {
      position: absolute;
      width: 1px;
      height: 1px;
      overflow: hidden;
      clip: rect(0 0 0 0);
    }
    .digest {
      max-width: 280px;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
      margin: 4px 0 0;
    }
    .preview {
      max-width: 640px;
      margin-top: 16px;
      padding: 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      h3 {
        font: var(--mat-sys-title-small);
        margin: 0 0 8px;
      }
      h4 {
        font: var(--mat-sys-label-large);
        margin: 12px 0 4px;
      }
      ul {
        margin: 0;
        padding-left: 20px;
      }
    }
    .actions {
      margin-top: 16px;
    }
  `,
})
export class NotificationSettings implements OnInit {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly swPush = inject(SwPush);
  private readonly injector = inject(Injector);

  protected readonly channels: Channel[] = ['inApp', 'email', 'push'];
  protected readonly digests = ['NONE', 'DAILY', 'WEEKLY'];
  protected readonly prefs = signal<NotificationPreferenceView[]>([]);
  /** El aviso del trabajo pendiente solo le sirve al equipo. */
  protected readonly shown = computed(() =>
    this.prefs().filter(
      (p) => p.type !== 'STAFF_REVIEW' || this.auth.hasPermission('admin.access'),
    ),
  );
  protected readonly dirty = signal(false);
  protected readonly saving = signal(false);
  protected readonly digest = signal('NONE');
  /** Con resumen activo, los avisos van en él y no en un email cada uno (ADR-083). */
  protected readonly groupEmails = signal(false);
  protected readonly preview = signal<DigestPreviewView | null>(null);
  /** Web Push configurado en el servidor y service worker activo (build de producción). */
  protected readonly pushAvailable = signal(false);
  protected readonly subscribed = signal(false);
  /** Dentro de la app Android no hay service worker: los avisos van por Firebase (ADR-058). */
  protected readonly native = isNativeApp();
  protected readonly appPush = signal<AppPushState | null>(null);
  protected readonly testing = signal(false);
  protected readonly testResult = signal<string | null>(null);
  private publicKey: string | null = null;

  ngOnInit(): void {
    this.api.invoke(getMyNotificationPreferences).then((p) => this.prefs.set(p));
    this.api.invoke(getMyNotificationSettings).then((s) => {
      this.digest.set(s.digest);
      this.groupEmails.set(!!s.groupEmails);
    });
    this.loadPreview();
    this.api.invoke(getPushConfig).then((c) => {
      this.publicKey = c.publicKey ?? null;
      this.pushAvailable.set(c.enabled && !!c.publicKey && this.swPush.isEnabled);
      if (this.native) void this.checkApp(c.mobile);
    });
    if (this.swPush.isEnabled) {
      this.swPush.subscription.subscribe((s) => this.subscribed.set(!!s));
    }
  }

  protected toggle(type: string, channel: Channel, value: boolean): void {
    this.prefs.update((list) =>
      list.map((p) => (p.type === type ? { ...p, [channel]: value } : p)),
    );
    this.dirty.set(true);
  }

  protected save(): void {
    this.saving.set(true);
    this.api
      .invoke(updateMyNotificationPreferences, { body: this.prefs() })
      .then((p) => {
        this.prefs.set(p);
        this.dirty.set(false);
        this.saved();
      })
      .catch((e) => this.error(e))
      .finally(() => this.saving.set(false));
  }

  protected setDigest(digest: string, groupEmails: boolean): void {
    this.api
      .invoke(updateMyNotificationSettings, { body: { digest, groupEmails } })
      .then((s) => {
        this.digest.set(s.digest);
        this.groupEmails.set(!!s.groupEmails);
        this.saved();
        this.loadPreview();
      })
      .catch((e) => this.error(e));
  }

  private loadPreview(): void {
    this.api
      .invoke(previewMyDigest)
      .then((p) => this.preview.set(p))
      .catch(() => this.preview.set(null));
  }

  /** Pide permiso al navegador, crea la suscripción y la registra en el servidor. */
  protected async subscribe(): Promise<void> {
    if (!this.publicKey) return;
    try {
      const sub = await this.swPush.requestSubscription({ serverPublicKey: this.publicKey });
      const json = sub.toJSON();
      await this.api.invoke(registerMyDevice, {
        body: { endpoint: json.endpoint!, keys: (json.keys ?? {}) as { [key: string]: string } },
      });
      this.subscribed.set(true);
      this.saved();
    } catch (e) {
      this.snack.open(this.i18n.translate('settings.notifications.pushDenied'), undefined, {
        duration: 5000,
      });
    }
  }

  protected async unsubscribe(): Promise<void> {
    const sub = await firstValueFrom(this.swPush.subscription);
    if (sub) {
      await this.api
        .invoke(removeMyDevice, { body: { endpoint: sub.endpoint } })
        .catch(() => undefined);
    }
    await this.swPush.unsubscribe().catch(() => undefined);
    this.subscribed.set(false);
  }

  /** Envía un aviso a mis dispositivos y dice cómo ha ido. */
  protected async testPush(): Promise<void> {
    this.testing.set(true);
    this.testResult.set(null);
    try {
      const r = await this.api.invoke(sendTestPush);
      this.testResult.set(
        r.error
          ? this.i18n.translate('settings.notifications.testFailed', { error: r.error })
          : this.i18n.translate('settings.notifications.testSent', { count: r.sent }),
      );
    } catch (e) {
      this.error(e);
    } finally {
      this.testing.set(false);
    }
  }

  private async checkApp(serverReady: boolean): Promise<void> {
    if (!serverReady) {
      this.appPush.set('server');
      return;
    }
    const { NativeApp } = await import('../../core/native/native-app');
    this.appPush.set(await this.injector.get(NativeApp).pushState());
  }

  private saved(): void {
    this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2500 });
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
