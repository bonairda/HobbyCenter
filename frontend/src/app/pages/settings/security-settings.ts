import { saveFile } from '../../shared/files';
import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { DomSanitizer, SafeHtml } from '@angular/platform-browser';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { closeMyOtherSessions } from '../../api/fn/security-controller/close-my-other-sessions';
import { closeMySession } from '../../api/fn/security-controller/close-my-session';
import { confirmMfaSetup } from '../../api/fn/security-controller/confirm-mfa-setup';
import { disableMfa } from '../../api/fn/security-controller/disable-mfa';
import { forgetMyTrustedDevices } from '../../api/fn/security-controller/forget-my-trusted-devices';
import { getMyMfa } from '../../api/fn/security-controller/get-my-mfa';
import { listMySecurityEvents } from '../../api/fn/security-controller/list-my-security-events';
import { listMySessions } from '../../api/fn/security-controller/list-my-sessions';
import { listMyTrustedDevices } from '../../api/fn/security-controller/list-my-trusted-devices';
import { regenerateRecoveryCodes } from '../../api/fn/security-controller/regenerate-recovery-codes';
import { startMfaSetup } from '../../api/fn/security-controller/start-mfa-setup';
import { MfaSetupView } from '../../api/models/mfa-setup-view';
import { MfaStatusView } from '../../api/models/mfa-status-view';
import { OpenSessionView } from '../../api/models/open-session-view';
import { SecurityEventView } from '../../api/models/security-event-view';
import { TrustedDeviceView } from '../../api/models/trusted-device-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemCode } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { Dialogs } from '../../shared/dialogs';

/**
 * Ajustes → Seguridad (/settings/security, ADR-093): verificación en dos pasos con app de códigos
 * y códigos de recuperación, sesiones abiertas y actividad de seguridad. Con `?required=1` viene de
 * una sección (panel o tienda) que la exige; al activarla, vuelve a `returnUrl`.
 */
@Component({
  selector: 'hc-security-settings',
  imports: [
    DatePipe,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @let lang = language.current();
      <section aria-labelledby="mfa-title">
        <h2 id="mfa-title">{{ t('settings.security.mfaTitle') }}</h2>
        <p class="hint">{{ t('settings.security.mfaLead') }}</p>
        @if (status(); as s) {
          @if ((required() || s.required) && !s.enabled) {
            <div class="notice info" role="status">{{ t('settings.security.mfaRequired') }}</div>
          }
          @if (error(); as code) {
            <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
          }
          @if (codes(); as list) {
            <div class="recovery">
              <h3>{{ t('settings.security.recoveryTitle') }}</h3>
              <p>{{ t('settings.security.recoveryLead') }}</p>
              <ul class="codes">
                @for (c of list; track c) {
                  <li>
                    <code>{{ c }}</code>
                  </li>
                }
              </ul>
              <div class="actions">
                <button mat-stroked-button type="button" (click)="copyCodes(list)">
                  <mat-icon>content_copy</mat-icon>{{ t('settings.security.recoveryCopy') }}
                </button>
                <button mat-stroked-button type="button" (click)="downloadCodes(list)">
                  <mat-icon>download</mat-icon>{{ t('settings.security.recoveryDownload') }}
                </button>
                <button mat-flat-button type="button" (click)="codesSaved()">
                  {{ t('settings.security.recoveryDone') }}
                </button>
              </div>
            </div>
          } @else if (setup(); as st) {
            <div class="setup">
              <p>
                <strong>{{ t('settings.security.setupStep1') }}</strong>
              </p>
              <div class="qr" role="img" [attr.aria-label]="t('settings.security.setupStep1')">
                <span [innerHTML]="qr()"></span>
              </div>
              <p class="hint">{{ t('settings.security.setupManual') }}</p>
              <p>
                <code class="secret">{{ grouped(st.secret) }}</code>
              </p>
              <form [formGroup]="codeForm" (ngSubmit)="confirm()">
                <p>
                  <strong>{{ t('settings.security.setupStep2') }}</strong>
                </p>
                <mat-form-field>
                  <mat-label>{{ t('settings.security.code') }}</mat-label>
                  <input
                    matInput
                    formControlName="code"
                    inputmode="numeric"
                    autocomplete="one-time-code"
                    maxlength="6"
                    required
                  />
                </mat-form-field>
                <div class="actions">
                  <button mat-button type="button" (click)="cancelSetup()">
                    {{ t('settings.security.cancel') }}
                  </button>
                  <button mat-flat-button type="submit" [disabled]="busy()">
                    {{ t('settings.security.confirm') }}
                  </button>
                </div>
              </form>
            </div>
          } @else if (disabling()) {
            <form class="setup" [formGroup]="disableForm" (ngSubmit)="disable()">
              <h3>{{ t('settings.security.disableTitle') }}</h3>
              <p>{{ t('settings.security.disableLead') }}</p>
              @if (auth.me()?.hasPassword) {
                <mat-form-field>
                  <mat-label>{{ t('settings.security.password') }}</mat-label>
                  <input
                    matInput
                    type="password"
                    formControlName="password"
                    autocomplete="current-password"
                  />
                </mat-form-field>
              }
              <mat-form-field>
                <mat-label>{{ t('settings.security.codeOrRecovery') }}</mat-label>
                <input matInput formControlName="code" autocomplete="one-time-code" required />
              </mat-form-field>
              <div class="actions">
                <button mat-button type="button" (click)="disabling.set(false)">
                  {{ t('settings.security.cancel') }}
                </button>
                <button mat-flat-button class="danger" type="submit" [disabled]="busy()">
                  {{ t('settings.security.disable') }}
                </button>
              </div>
            </form>
          } @else {
            <div class="state">
              <mat-icon [class.on]="s.enabled" aria-hidden="true">{{
                s.enabled ? 'verified_user' : 'gpp_maybe'
              }}</mat-icon>
              <div>
                <strong>{{
                  s.enabled
                    ? t('settings.security.mfaOn', {
                        date: (s.enabledAt | date: 'longDate' : undefined : lang),
                      })
                    : t('settings.security.mfaOff')
                }}</strong>
                @if (s.enabled) {
                  <p class="hint">
                    {{ t('settings.security.recoveryLeft', { count: s.recoveryCodesLeft }) }}
                  </p>
                }
              </div>
            </div>
            <div class="actions">
              @if (s.enabled) {
                <button mat-stroked-button type="button" (click)="newCodes()">
                  {{ t('settings.security.recoveryNew') }}
                </button>
                @if (!s.required) {
                  <button mat-button type="button" (click)="disabling.set(true)">
                    {{ t('settings.security.disable') }}
                  </button>
                }
              } @else {
                <button mat-flat-button type="button" (click)="start()" [disabled]="busy()">
                  {{ t('settings.security.enable') }}
                </button>
              }
            </div>
          }
        }
      </section>

      @if (trusted().length) {
        <section aria-labelledby="trusted-title">
          <h2 id="trusted-title">{{ t('settings.security.trustedTitle') }}</h2>
          <p class="hint">{{ t('settings.security.trustedLead') }}</p>
          <ul class="list">
            @for (d of trusted(); track d.id) {
              <li>
                <mat-icon aria-hidden="true">{{ icon(d.device) }}</mat-icon>
                <div class="grow">
                  <strong>{{ d.device || t('settings.security.unknownDevice') }}</strong>
                  <small class="hint">{{
                    t('settings.security.trustedUntil', {
                      date: (d.until | date: 'longDate' : undefined : lang),
                    })
                  }}</small>
                </div>
              </li>
            }
          </ul>
          <button mat-stroked-button type="button" (click)="forgetTrusted()">
            <mat-icon>phonelink_erase</mat-icon>{{ t('settings.security.trustedForget') }}
          </button>
        </section>
      }

      <section aria-labelledby="sessions-title">
        <h2 id="sessions-title">{{ t('settings.security.sessionsTitle') }}</h2>
        <p class="hint">{{ t('settings.security.sessionsLead') }}</p>
        <!-- Lo que más se busca aquí va arriba: cerrar todo lo que no sea este dispositivo -->
        @if (sessions().length > 1) {
          <button mat-stroked-button type="button" class="close-others" (click)="closeOthers()">
            <mat-icon>logout</mat-icon>{{ t('settings.security.closeOthers') }}
          </button>
        } @else if (sessions().length === 1) {
          <p class="hint">{{ t('settings.security.noOtherSessions') }}</p>
        }
        <ul class="list">
          @for (s of shownSessions(); track s.id) {
            <li>
              <mat-icon aria-hidden="true">{{ icon(s.device) }}</mat-icon>
              <div class="grow">
                <strong>{{ s.device || t('settings.security.unknownDevice') }}</strong>
                @if (s.current) {
                  <span class="chip">{{ t('settings.security.thisDevice') }}</span>
                }
                @if (s.verified) {
                  <span class="chip">{{ t('settings.security.verified') }}</span>
                }
                <small class="hint">
                  {{
                    t('settings.security.lastUsed', {
                      date: (s.lastUsedAt | date: 'medium' : undefined : lang),
                    })
                  }}
                  @if (s.ip) {
                    · {{ s.ip }}
                  }
                </small>
              </div>
              @if (!s.current) {
                <button mat-button type="button" (click)="close(s)">
                  {{ t('settings.security.close') }}
                </button>
              }
            </li>
          }
        </ul>
        @if (sessions().length > SHOWN_SESSIONS && !allSessions()) {
          <button mat-button type="button" (click)="allSessions.set(true)">
            {{ t('settings.security.showAllSessions', { count: sessions().length }) }}
          </button>
        }
      </section>

      <section aria-labelledby="history-title">
        <h2 id="history-title">{{ t('settings.security.historyTitle') }}</h2>
        <p class="hint">{{ t('settings.security.historyLead') }}</p>
        <ul class="list">
          @for (e of events(); track e.id) {
            <li>
              <mat-icon aria-hidden="true" [class.warn]="warn(e.type)">{{
                eventIcon(e.type)
              }}</mat-icon>
              <div class="grow">
                <strong>{{ t('settings.security.events.' + e.type) }}</strong>
                <small class="hint">
                  {{ e.createdAt | date: 'medium' : undefined : lang }}
                  @if (e.device) {
                    · {{ e.device }}
                  }
                  @if (e.ip) {
                    · {{ e.ip }}
                  }
                </small>
              </div>
            </li>
          } @empty {
            <li class="empty-item">
              <p class="hint">{{ t('settings.security.noHistory') }}</p>
            </li>
          }
        </ul>
        @if (hasMore()) {
          <button mat-button type="button" (click)="loadEvents(page() + 1)">
            {{ t('settings.security.more') }}
          </button>
        }
      </section>
    </ng-container>
  `,
  styles: `
    .close-others {
      margin-bottom: 12px;
    }
    section {
      margin-bottom: 32px;
    }
    .state {
      display: flex;
      gap: 12px;
      align-items: flex-start;
      margin-bottom: 12px;
    }
    .state mat-icon.on {
      color: var(--mat-sys-primary);
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin: 8px 0;
    }
    .setup,
    .recovery {
      max-width: 520px;
    }
    .qr {
      display: inline-block;
      padding: 8px;
      background: #fff;
      border-radius: var(--hc-radius-sm);
      line-height: 0;
    }
    .secret {
      word-break: break-all;
      font-size: 1.05em;
    }
    .codes {
      display: grid;
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: 6px 16px;
      padding: 0;
      list-style: none;
      font-size: 1.05em;
    }
    .list {
      list-style: none;
      padding: 0;
      margin: 0 0 12px;
    }
    .list li {
      display: flex;
      gap: 12px;
      align-items: center;
      padding: 10px 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .grow {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-wrap: wrap;
      gap: 4px 8px;
      align-items: center;
    }
    .grow small {
      flex-basis: 100%;
    }
    .chip {
      font-size: 0.75rem;
      padding: 1px 8px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
    mat-icon.warn {
      color: var(--mat-sys-error);
    }
    .danger {
      background: var(--mat-sys-error);
      color: var(--mat-sys-on-error);
    }
  `,
})
export class SecuritySettings implements OnInit {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);
  private readonly router = inject(Router);
  private readonly sanitizer = inject(DomSanitizer);
  protected readonly auth = inject(AuthService);
  protected readonly language = inject(LanguageService);

  /** Query params: viene de una sección que exige la verificación. */
  readonly required = input<string>();
  readonly returnUrl = input<string>();

  protected readonly status = signal<MfaStatusView | null>(null);
  protected readonly setup = signal<MfaSetupView | null>(null);
  protected readonly qr = signal<SafeHtml>('');
  protected readonly codes = signal<string[] | null>(null);
  protected readonly disabling = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly sessions = signal<OpenSessionView[]>([]);
  /** Dispositivos que no piden el código durante 30 días (ADR-258). */
  protected readonly trusted = signal<TrustedDeviceView[]>([]);
  protected readonly SHOWN_SESSIONS = 5;
  protected readonly allSessions = signal(false);
  /** Este dispositivo primero y luego las más recientes; las viejas, tras «Ver todas». */
  protected readonly shownSessions = computed(() => {
    const sorted = [...this.sessions()].sort(
      (a, b) =>
        Number(b.current) - Number(a.current) ||
        (b.lastUsedAt ?? '').localeCompare(a.lastUsedAt ?? ''),
    );
    return this.allSessions() ? sorted : sorted.slice(0, this.SHOWN_SESSIONS);
  });
  protected readonly events = signal<SecurityEventView[]>([]);
  protected readonly page = signal(0);
  protected readonly hasMore = signal(false);
  /** Se acaba de activar: al guardar los códigos, renovar el token y volver adonde se pidió. */
  private justEnabled = false;

  private readonly fb = inject(FormBuilder).nonNullable;
  protected readonly codeForm = this.fb.group({ code: ['', Validators.required] });
  protected readonly disableForm = this.fb.group({
    password: [''],
    code: ['', Validators.required],
  });

  async ngOnInit(): Promise<void> {
    await Promise.all([
      this.loadStatus(),
      this.loadTrusted(),
      this.loadSessions(),
      this.loadEvents(0),
    ]);
  }

  private async loadStatus(): Promise<void> {
    this.status.set(await this.api.invoke(getMyMfa));
  }

  private async loadTrusted(): Promise<void> {
    this.trusted.set(await this.api.invoke(listMyTrustedDevices));
  }

  async forgetTrusted(): Promise<void> {
    await this.run(async () => {
      await this.api.invoke(forgetMyTrustedDevices);
      this.trusted.set([]);
      this.snack.open(this.i18n.translate('settings.security.trustedForgotten'), undefined, {
        duration: 3000,
      });
    });
  }

  private async loadSessions(): Promise<void> {
    this.sessions.set(await this.api.invoke(listMySessions));
  }

  async loadEvents(page: number): Promise<void> {
    const p = await this.api.invoke(listMySecurityEvents, { page, size: 20 });
    this.events.update((list) => (page === 0 ? p.content : [...list, ...p.content]));
    this.page.set(page);
    this.hasMore.set(page + 1 < p.totalPages);
  }

  async start(): Promise<void> {
    await this.run(async () => {
      const setup = await this.api.invoke(startMfaSetup);
      const qrcode = (await import('qrcode-generator')).default;
      const qr = qrcode(0, 'M');
      qr.addData(setup.otpauthUri);
      qr.make();
      // SVG generado por la librería a partir del enlace otpauth (sin datos de usuario como HTML)
      this.qr.set(
        this.sanitizer.bypassSecurityTrustHtml(qr.createSvgTag({ cellSize: 5, margin: 2 })),
      );
      this.setup.set(setup);
      this.codeForm.reset();
    });
  }

  cancelSetup(): void {
    this.setup.set(null);
    this.error.set(null);
  }

  async confirm(): Promise<void> {
    if (this.codeForm.invalid) return;
    await this.run(async () => {
      const result = await this.api.invoke(confirmMfaSetup, {
        body: { code: this.codeForm.getRawValue().code.trim() },
      });
      this.setup.set(null);
      this.codes.set(result.codes);
      this.justEnabled = true;
      this.snack.open(this.i18n.translate('settings.security.enabled'), undefined, {
        duration: 3000,
      });
      await this.loadStatus();
      void this.loadEvents(0);
    });
  }

  async codesSaved(): Promise<void> {
    this.codes.set(null);
    if (!this.justEnabled) return;
    this.justEnabled = false;
    // La sesión ya cuenta como verificada: el token nuevo lo lleva
    await this.auth.refresh();
    await Promise.all([this.loadStatus(), this.loadSessions()]);
    const url = this.returnUrl();
    if (this.required() && url && url.startsWith('/') && !url.startsWith('//')) {
      await this.router.navigateByUrl(url);
    }
  }

  async newCodes(): Promise<void> {
    const code = await this.dialogs.prompt({
      title: this.i18n.translate('settings.security.recoveryNewTitle'),
      label: this.i18n.translate('settings.security.code'),
      maxLength: 6,
    });
    if (!code) return;
    await this.run(async () => {
      const result = await this.api.invoke(regenerateRecoveryCodes, { body: { code } });
      this.codes.set(result.codes);
      await this.loadStatus();
    });
  }

  async disable(): Promise<void> {
    if (this.disableForm.invalid) return;
    await this.run(async () => {
      const { password, code } = this.disableForm.getRawValue();
      await this.api.invoke(disableMfa, {
        body: { password: password || undefined, code: code.trim() },
      });
      this.disabling.set(false);
      this.disableForm.reset();
      this.snack.open(this.i18n.translate('settings.security.disabled'), undefined, {
        duration: 3000,
      });
      this.trusted.set([]);
      await this.loadStatus();
      void this.loadEvents(0);
    });
  }

  async close(s: OpenSessionView): Promise<void> {
    await this.run(async () => {
      await this.api.invoke(closeMySession, { sessionId: s.id });
      this.snack.open(this.i18n.translate('settings.security.closed'), undefined, {
        duration: 3000,
      });
      await Promise.all([this.loadSessions(), this.loadTrusted()]);
    });
  }

  async closeOthers(): Promise<void> {
    const ok = await this.dialogs.confirm(
      this.i18n.translate('settings.security.closeOthersConfirm'),
      {
        danger: true,
      },
    );
    if (!ok) return;
    await this.run(async () => {
      const r = await this.api.invoke(closeMyOtherSessions);
      this.snack.open(
        this.i18n.translate('settings.security.closedOthers', { count: r.closed }),
        undefined,
        {
          duration: 3000,
        },
      );
      await Promise.all([this.loadSessions(), this.loadTrusted()]);
    });
  }

  async copyCodes(list: string[]): Promise<void> {
    await navigator.clipboard?.writeText(list.join('\n')).catch(() => undefined);
    this.snack.open(this.i18n.translate('settings.security.recoveryCopied'), undefined, {
      duration: 2000,
    });
  }

  downloadCodes(list: string[]): void {
    const text = `HobbyCenter · ${this.i18n.translate('settings.security.recoveryTitle')}\n\n${list.join('\n')}\n`;
    void saveFile(new Blob([text], { type: 'text/plain' }), 'hobbycenter-recovery-codes.txt');
  }

  protected grouped(secret: string): string {
    return secret.replace(/(.{4})/g, '$1 ').trim();
  }

  protected icon(device: string | null | undefined): string {
    const d = device ?? '';
    return /Android|iOS|App/.test(d) ? 'smartphone' : 'computer';
  }

  protected eventIcon(type: string): string {
    if (type.startsWith('MFA') || type === 'RECOVERY_CODE_USED') return 'phonelink_lock';
    if (type === 'DEVICE_TRUSTED') return 'important_devices';
    if (type.startsWith('PASSWORD')) return 'password';
    if (type.includes('STAFF')) return 'support_agent';
    if (type === 'SIGN_IN_FAILED') return 'report';
    if (type === 'NEW_DEVICE') return 'devices';
    return 'login';
  }

  protected warn(type: string): boolean {
    return type === 'SIGN_IN_FAILED' || type === 'MFA_RESET_BY_STAFF' || type === 'NEW_DEVICE';
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.busy.set(false);
    }
  }
}
