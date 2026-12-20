import { Component, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { cancelBroadcast } from '../../api/fn/broadcasts-controller/cancel-broadcast';
import { countAudience } from '../../api/fn/broadcasts-controller/count-audience';
import { createBroadcast } from '../../api/fn/broadcasts-controller/create-broadcast';
import { deleteBroadcast } from '../../api/fn/broadcasts-controller/delete-broadcast';
import { listAudienceSegments } from '../../api/fn/broadcasts-controller/list-audience-segments';
import { listBroadcasts } from '../../api/fn/broadcasts-controller/list-broadcasts';
import { scheduleBroadcast } from '../../api/fn/broadcasts-controller/schedule-broadcast';
import { sendTestBroadcast } from '../../api/fn/broadcasts-controller/send-test-broadcast';
import { updateBroadcast } from '../../api/fn/broadcasts-controller/update-broadcast';
import { listActiveHobbies } from '../../api/fn/public-config-controller/list-active-hobbies';
import { BroadcastAudienceView } from '../../api/models/broadcast-audience-view';
import { BroadcastSegment } from '../../api/models/broadcast-segment';
import { BroadcastView } from '../../api/models/broadcast-view';
import { HobbyView } from '../../api/models/hobby-view';
import { SegmentInfo } from '../../api/models/segment-info';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { Dialogs } from '../../shared/dialogs';
import { EmptyState } from '../../shared/states';
import { I18nInput, I18nText } from '../../shared/i18n-input';

interface Form {
  id: string | null;
  title: I18nText;
  body: I18nText;
  link: string;
  push: boolean;
  email: boolean;
  segments: BroadcastSegment[];
}

/**
 * Comunicaciones a grupos de personas (/admin/broadcasts, ADR-091): texto en dos idiomas, enlace,
 * canales (la bandeja siempre; push y email según lo que acepte cada persona), segmentos que se
 * combinan, recuento de destinatarios, prueba a una misma, envío ahora o programado y, al final,
 * cuántos se entregaron y cuántos fallaron.
 */
@Component({
  selector: 'hc-admin-broadcasts',
  imports: [
    DatePipe,
    DecimalPipe,
    FormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
    EmptyState,
    I18nInput,
  ],
  template: `
    <ng-container *transloco="let t">
      <div class="head">
        <div>
          <h1 class="page-title">{{ t('admin.broadcasts.title') }}</h1>
          <p class="muted">{{ t('admin.broadcasts.lead') }}</p>
        </div>
        @if (!form()) {
          <button mat-flat-button (click)="startNew()">
            <mat-icon>add</mat-icon>{{ t('admin.broadcasts.new') }}
          </button>
        }
      </div>

      @if (form(); as f) {
        <form class="editor" (submit)="$event.preventDefault(); save()">
          <hc-i18n-input [label]="t('admin.broadcasts.subject')" [(value)]="f.title" />
          <hc-i18n-input
            [label]="t('admin.broadcasts.body')"
            [(value)]="f.body"
            [multiline]="true"
          />
          <mat-form-field subscriptSizing="dynamic" class="link">
            <mat-label>{{ t('admin.broadcasts.link') }}</mat-label>
            <input
              matInput
              name="link"
              [(ngModel)]="f.link"
              placeholder="/changelog"
              maxlength="300"
            />
            <mat-hint>{{ t('admin.broadcasts.linkHint') }}</mat-hint>
          </mat-form-field>

          <fieldset>
            <legend>{{ t('admin.broadcasts.channels') }}</legend>
            <mat-checkbox [checked]="true" [disabled]="true">{{
              t('admin.broadcasts.channel.IN_APP')
            }}</mat-checkbox>
            <mat-checkbox [(ngModel)]="f.push" name="push">{{
              t('admin.broadcasts.channel.PUSH')
            }}</mat-checkbox>
            <mat-checkbox [(ngModel)]="f.email" name="email">{{
              t('admin.broadcasts.channel.EMAIL')
            }}</mat-checkbox>
            <p class="muted small">{{ t('admin.broadcasts.emailConsent') }}</p>
          </fieldset>

          <fieldset>
            <legend>{{ t('admin.broadcasts.who') }}</legend>
            <p class="muted small">{{ t('admin.broadcasts.whoLead') }}</p>
            @for (s of f.segments; track $index; let i = $index) {
              <div class="segment">
                <mat-form-field subscriptSizing="dynamic">
                  <mat-label>{{ t('admin.broadcasts.segment') }}</mat-label>
                  <mat-select
                    [(ngModel)]="s.key"
                    [name]="'seg' + i"
                    (selectionChange)="s.param = undefined; recount()"
                  >
                    @for (o of segmentInfo(); track o.key) {
                      <mat-option [value]="o.key">{{
                        t('admin.broadcasts.segments.' + o.key)
                      }}</mat-option>
                    }
                  </mat-select>
                </mat-form-field>
                @switch (paramOf(s.key)) {
                  @case ('HOBBY') {
                    <mat-form-field subscriptSizing="dynamic">
                      <mat-label>{{ t('admin.items.hobby') }}</mat-label>
                      <mat-select
                        [(ngModel)]="s.param"
                        [name]="'p' + i"
                        (selectionChange)="recount()"
                      >
                        @for (h of hobbies(); track h.slug) {
                          <mat-option [value]="h.slug">{{ h.name }}</mat-option>
                        }
                      </mat-select>
                    </mat-form-field>
                  }
                  @case ('LANGUAGE') {
                    <mat-form-field subscriptSizing="dynamic">
                      <mat-label>{{ t('admin.broadcasts.language') }}</mat-label>
                      <mat-select
                        [(ngModel)]="s.param"
                        [name]="'p' + i"
                        (selectionChange)="recount()"
                      >
                        <mat-option value="es">Español</mat-option>
                        <mat-option value="en">English</mat-option>
                      </mat-select>
                    </mat-form-field>
                  }
                }
                <button
                  mat-icon-button
                  type="button"
                  (click)="f.segments.splice(i, 1); recount()"
                  [attr.aria-label]="t('admin.broadcasts.removeSegment')"
                >
                  <mat-icon>close</mat-icon>
                </button>
              </div>
            }
            <button
              mat-button
              type="button"
              (click)="f.segments.push({ key: 'NEW_ACCOUNTS' }); recount()"
            >
              <mat-icon>add</mat-icon>{{ t('admin.broadcasts.addSegment') }}
            </button>
            @if (audience(); as a) {
              <p class="count" role="status">
                <mat-icon aria-hidden="true">groups</mat-icon>
                {{
                  t('admin.broadcasts.recipients', {
                    count: (a.recipients | number: undefined : lang.current()),
                    email: (a.email | number: undefined : lang.current()),
                  })
                }}
              </p>
            }
          </fieldset>

          <div class="save-bar">
            <button mat-flat-button type="submit" [disabled]="!valid(f)">
              {{ t('admin.broadcasts.saveDraft') }}
            </button>
            <button mat-button type="button" (click)="form.set(null)">
              {{ t('common.cancel') }}
            </button>
          </div>
        </form>
      }

      <ul class="list">
        @for (b of items(); track b.id) {
          <li>
            <span class="state" [class]="'state ' + b.status">{{
              t('admin.broadcasts.status.' + b.status)
            }}</span>
            <div class="grow">
              <strong>{{ b.title['es'] }}</strong>
              <span class="muted small">
                {{ segmentsText(b) }} · {{ channelsText(b) }}
                @if (b.scheduledAt && b.status === 'SCHEDULED') {
                  ·
                  {{
                    t('admin.broadcasts.at', {
                      date: (b.scheduledAt | date: 'short' : undefined : lang.current()),
                    })
                  }}
                }
                @if (b.sentAt) {
                  ·
                  {{
                    t('admin.broadcasts.sentStats', {
                      date: (b.sentAt | date: 'short' : undefined : lang.current()),
                      recipients: b.recipients,
                      delivered: b.delivered,
                      failed: b.failed,
                      pending: b.pending,
                    })
                  }}
                }
              </span>
            </div>
            @switch (b.status) {
              @case ('DRAFT') {
                <button mat-button (click)="edit(b)">{{ t('common.edit') }}</button>
                <button mat-button (click)="test(b)">{{ t('admin.broadcasts.test') }}</button>
                <button mat-flat-button (click)="send(b, false)">
                  {{ t('admin.broadcasts.sendNow') }}
                </button>
                <button mat-stroked-button (click)="send(b, true)">
                  {{ t('admin.broadcasts.schedule') }}
                </button>
                <button
                  mat-icon-button
                  class="danger"
                  (click)="remove(b)"
                  [attr.aria-label]="t('common.delete')"
                >
                  <mat-icon>delete</mat-icon>
                </button>
              }
              @case ('SCHEDULED') {
                <button mat-button (click)="cancel(b)">{{ t('admin.broadcasts.cancel') }}</button>
              }
            }
          </li>
        } @empty {
          <li><hc-empty-state icon="forward_to_inbox" [title]="t('admin.broadcasts.empty')" /></li>
        }
      </ul>
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      gap: 12px;
      align-items: flex-start;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .editor {
      max-width: 860px;
      padding: 16px;
      margin-bottom: 16px;
      border-radius: var(--hc-radius);
      border: 1px solid var(--mat-sys-outline-variant);
      display: flex;
      flex-direction: column;
      gap: 8px;
    }
    .link {
      max-width: 420px;
    }
    fieldset {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      padding: 8px 12px 12px;
      margin: 8px 0 0;
      legend {
        font: var(--mat-sys-label-large);
        padding: 0 4px;
      }
      p {
        margin: 4px 0;
      }
    }
    .segment {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      align-items: center;
      margin: 6px 0;
    }
    .count {
      display: flex;
      align-items: center;
      gap: 8px;
      font: var(--mat-sys-title-small);
      color: var(--mat-sys-primary);
    }
    .buttons {
      display: flex;
      gap: 8px;
      margin-top: 8px;
    }
    .list {
      list-style: none;
      margin: 0;
      padding: 0;
      max-width: 960px;
      li {
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        gap: 8px 12px;
        padding: 10px 0;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
      }
    }
    .grow {
      flex: 1;
      min-width: 220px;
      display: flex;
      flex-direction: column;
    }
    .state {
      font: var(--mat-sys-label-small);
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-surface-container-highest);
      &.SENT {
        background: var(--mat-sys-primary-container);
        color: var(--mat-sys-on-primary-container);
      }
      &.SCHEDULED,
      &.SENDING {
        background: var(--mat-sys-tertiary-container);
        color: var(--mat-sys-on-tertiary-container);
      }
    }
    .danger {
      color: var(--mat-sys-error);
    }
  `,
})
export class AdminBroadcasts {
  private readonly api = inject(Api);
  private readonly dialogs = inject(Dialogs);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly lang = inject(LanguageService);

  protected readonly items = signal<BroadcastView[]>([]);
  protected readonly form = signal<Form | null>(null);
  protected readonly segmentInfo = signal<SegmentInfo[]>([]);
  protected readonly hobbies = signal<HobbyView[]>([]);
  protected readonly audience = signal<BroadcastAudienceView | null>(null);
  private debounce: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    this.load();
    this.api
      .invoke(listAudienceSegments)
      .then((s) => this.segmentInfo.set(s.filter((x) => x.key !== 'ALL')))
      .catch(() => this.segmentInfo.set([]));
    this.api
      .invoke(listActiveHobbies)
      .then((h) => this.hobbies.set(h))
      .catch(() => this.hobbies.set([]));
  }

  private load(): void {
    this.api
      .invoke(listBroadcasts)
      .then((b) => this.items.set(b))
      .catch((e) => this.error(e));
  }

  protected paramOf(key: string): string | null {
    return this.segmentInfo().find((s) => s.key === key)?.param ?? null;
  }

  protected valid(f: Form): boolean {
    return (
      !!f.title['es']?.trim() &&
      !!f.body['es']?.trim() &&
      f.segments.every((s) => !this.paramOf(s.key) || !!s.param)
    );
  }

  protected segmentsText(b: BroadcastView): string {
    if (!b.segments.length) return this.i18n.translate('admin.broadcasts.segments.ALL');
    return b.segments
      .map(
        (s) =>
          this.i18n.translate('admin.broadcasts.segments.' + s.key) +
          (s.param ? ` (${s.param})` : ''),
      )
      .join(' + ');
  }

  protected channelsText(b: BroadcastView): string {
    return [...b.channels]
      .sort()
      .map((c) => this.i18n.translate('admin.broadcasts.channel.' + c))
      .join(', ');
  }

  protected startNew(): void {
    this.form.set({
      id: null,
      title: {},
      body: {},
      link: '',
      push: true,
      email: false,
      segments: [],
    });
    this.recount();
  }

  protected edit(b: BroadcastView): void {
    this.form.set({
      id: b.id,
      title: { ...b.title },
      body: { ...b.body },
      link: b.link ?? '',
      push: b.channels.includes('PUSH'),
      email: b.channels.includes('EMAIL'),
      segments: b.segments.map((s) => ({ ...s })),
    });
    this.recount();
  }

  /** Recuento de destinatarios mientras se eligen los segmentos. */
  protected recount(): void {
    clearTimeout(this.debounce);
    this.debounce = setTimeout(() => {
      const f = this.form();
      if (!f || !f.segments.every((s) => !this.paramOf(s.key) || !!s.param)) return;
      this.api
        .invoke(countAudience, { body: f.segments })
        .then((a) => this.audience.set(a))
        .catch(() => this.audience.set(null));
    }, 250);
  }

  protected save(): void {
    const f = this.form();
    if (!f) return;
    const body = {
      title: f.title,
      body: f.body,
      link: f.link.trim() || undefined,
      channels: ['IN_APP', ...(f.push ? ['PUSH'] : []), ...(f.email ? ['EMAIL'] : [])],
      segments: f.segments,
    };
    const request = f.id
      ? this.api.invoke(updateBroadcast, { id: f.id, body })
      : this.api.invoke(createBroadcast, { body });
    request
      .then(() => {
        this.form.set(null);
        this.snack.open(this.i18n.translate('admin.broadcasts.saved'), undefined, {
          duration: 3000,
        });
        this.load();
      })
      .catch((e) => this.error(e));
  }

  protected test(b: BroadcastView): void {
    this.api
      .invoke(sendTestBroadcast, { id: b.id })
      .then(() =>
        this.snack.open(this.i18n.translate('admin.broadcasts.tested'), undefined, {
          duration: 4000,
        }),
      )
      .catch((e) => this.error(e));
  }

  /** Enviar ahora o programar, confirmando cuántas personas lo recibirán. */
  protected async send(b: BroadcastView, later: boolean): Promise<void> {
    let scheduledAt: string | undefined;
    if (later) {
      const value = await this.dialogs.prompt({
        title: this.i18n.translate('admin.broadcasts.scheduleTitle'),
        label: this.i18n.translate('admin.broadcasts.scheduleLabel'),
        value: new Date(Date.now() + 3600_000).toISOString().substring(0, 16).replace('T', ' '),
      });
      if (value === null) return;
      const when = new Date(value.replace(' ', 'T'));
      if (Number.isNaN(when.getTime())) {
        this.snack.open(this.i18n.translate('errors.validation'), undefined, { duration: 4000 });
        return;
      }
      scheduledAt = when.toISOString();
    }
    let count: BroadcastAudienceView;
    try {
      count = await this.api.invoke(countAudience, { body: b.segments });
    } catch (e) {
      this.error(e);
      return;
    }
    const ok = await this.dialogs.confirm(
      this.i18n.translate(
        later ? 'admin.broadcasts.scheduleConfirm' : 'admin.broadcasts.sendConfirm',
        {
          count: count.recipients,
          email: count.email,
        },
      ),
      { danger: !later },
    );
    if (!ok) return;
    this.api
      .invoke(scheduleBroadcast, { id: b.id, body: { scheduledAt } })
      .then(() => {
        this.snack.open(
          this.i18n.translate(later ? 'admin.broadcasts.scheduled' : 'admin.broadcasts.queued'),
          undefined,
          {
            duration: 4000,
          },
        );
        this.load();
      })
      .catch((e) => this.error(e));
  }

  protected cancel(b: BroadcastView): void {
    this.api
      .invoke(cancelBroadcast, { id: b.id })
      .then(() => this.load())
      .catch((e) => this.error(e));
  }

  protected async remove(b: BroadcastView): Promise<void> {
    if (
      !(await this.dialogs.confirm(this.i18n.translate('admin.broadcasts.deleteConfirm'), {
        danger: true,
      }))
    )
      return;
    this.api
      .invoke(deleteBroadcast, { id: b.id })
      .then(() => this.load())
      .catch((e) => this.error(e));
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
