import { Component, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { createAnnouncement } from '../../api/fn/announcements-controller/create-announcement';
import { deleteAnnouncement } from '../../api/fn/announcements-controller/delete-announcement';
import { listAnnouncements } from '../../api/fn/announcements-controller/list-announcements';
import { updateAnnouncement } from '../../api/fn/announcements-controller/update-announcement';
import { AnnouncementView } from '../../api/models/announcement-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { Dialogs } from '../../shared/dialogs';
import { EmptyState } from '../../shared/states';
import { I18nInput, I18nText } from '../../shared/i18n-input';

interface Form {
  id: string | null;
  message: I18nText;
  level: 'INFO' | 'WARNING';
  audience: 'ALL' | 'AUTHENTICATED' | 'PREMIUM' | 'SHOP_TEAM';
  /** datetime-local (hora del navegador) */
  startsAt: string;
  endsAt: string;
}

/** «2026-11-29T10:30» en la hora local, para un input datetime-local. */
function localInput(iso?: string | null): string {
  if (!iso) return '';
  const d = new Date(iso);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

/**
 * Anuncios de la cabecera (/admin/announcements, ADR-091): texto en dos idiomas, nivel, público y
 * fechas de inicio y fin. Se ven los vigentes, los programados y los pasados.
 */
@Component({
  selector: 'hc-admin-announcements',
  imports: [
    DatePipe,
    FormsModule,
    MatButtonModule,
    MatButtonToggleModule,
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
          <h1 class="page-title">{{ t('admin.announcements.title') }}</h1>
          <p class="muted">{{ t('admin.announcements.lead') }}</p>
        </div>
        @if (!form()) {
          <button mat-flat-button (click)="startNew()">
            <mat-icon>add</mat-icon>{{ t('admin.announcements.new') }}
          </button>
        }
      </div>

      @if (form(); as f) {
        <form class="editor" (submit)="$event.preventDefault(); save()">
          <hc-i18n-input [label]="t('admin.announcements.message')" [(value)]="f.message" />
          <div class="row">
            <mat-button-toggle-group
              [attr.aria-label]="t('admin.announcements.level')"
              [(ngModel)]="f.level"
              name="level"
            >
              <mat-button-toggle value="INFO"
                ><mat-icon>info</mat-icon>
                {{ t('admin.announcements.levels.INFO') }}</mat-button-toggle
              >
              <mat-button-toggle value="WARNING"
                ><mat-icon>warning</mat-icon>
                {{ t('admin.announcements.levels.WARNING') }}</mat-button-toggle
              >
            </mat-button-toggle-group>
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('admin.announcements.audience') }}</mat-label>
              <mat-select [(ngModel)]="f.audience" name="audience">
                @for (a of audiences; track a) {
                  <mat-option [value]="a">{{ t('admin.announcements.audiences.' + a) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('admin.announcements.startsAt') }}</mat-label>
              <input matInput type="datetime-local" name="startsAt" [(ngModel)]="f.startsAt" />
            </mat-form-field>
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('admin.announcements.endsAt') }}</mat-label>
              <input matInput type="datetime-local" name="endsAt" [(ngModel)]="f.endsAt" />
              <mat-hint>{{ t('admin.announcements.endsAtHint') }}</mat-hint>
            </mat-form-field>
          </div>
          <div class="preview" [class.warning]="f.level === 'WARNING'" role="note">
            <mat-icon aria-hidden="true">{{
              f.level === 'WARNING' ? 'warning' : 'campaign'
            }}</mat-icon>
            {{
              f.message[lang.current()] || f.message['es'] || t('admin.announcements.previewEmpty')
            }}
          </div>
          <div class="save-bar">
            <button mat-flat-button type="submit" [disabled]="!f.message['es']?.trim()">
              {{ t('common.save') }}
            </button>
            <button mat-button type="button" (click)="form.set(null)">
              {{ t('common.cancel') }}
            </button>
          </div>
        </form>
      }

      <ul class="list">
        @for (a of items(); track a.id) {
          <li>
            <span class="state" [class.on]="a.active">{{
              a.active
                ? t('admin.announcements.active')
                : future(a)
                  ? t('admin.announcements.scheduled')
                  : t('admin.announcements.ended')
            }}</span>
            <div class="grow">
              <strong>{{ a.message['es'] }}</strong>
              <span class="muted small">
                {{ t('admin.announcements.levels.' + a.level) }} ·
                {{ t('admin.announcements.audiences.' + a.audience) }} ·
                {{ a.startsAt | date: 'short' : undefined : lang.current() }}
                →
                {{
                  a.endsAt
                    ? (a.endsAt | date: 'short' : undefined : lang.current())
                    : t('admin.announcements.noEnd')
                }}
              </span>
            </div>
            <button mat-button (click)="edit(a)">{{ t('common.edit') }}</button>
            <button mat-button class="danger" (click)="remove(a)">{{ t('common.delete') }}</button>
          </li>
        } @empty {
          <li><hc-empty-state icon="campaign" [title]="t('admin.announcements.empty')" /></li>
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
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: 12px;
      align-items: center;
      margin-top: 8px;
    }
    .preview {
      display: flex;
      align-items: center;
      gap: 8px;
      margin-top: 12px;
      padding: 10px 14px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      &.warning {
        background: var(--mat-sys-error-container);
        color: var(--mat-sys-on-error-container);
      }
    }
    .buttons {
      display: flex;
      gap: 8px;
      margin-top: 12px;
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
    .state {
      font: var(--mat-sys-label-small);
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-surface-container-highest);
      &.on {
        background: var(--mat-sys-primary-container);
        color: var(--mat-sys-on-primary-container);
      }
    }
    .danger {
      color: var(--mat-sys-error);
    }
  `,
})
export class AdminAnnouncements {
  private readonly api = inject(Api);
  private readonly dialogs = inject(Dialogs);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly lang = inject(LanguageService);

  protected readonly audiences: Form['audience'][] = [
    'ALL',
    'AUTHENTICATED',
    'PREMIUM',
    'SHOP_TEAM',
  ];
  protected readonly items = signal<AnnouncementView[]>([]);
  protected readonly form = signal<Form | null>(null);

  constructor() {
    this.load();
  }

  private load(): void {
    this.api
      .invoke(listAnnouncements)
      .then((a) => this.items.set(a))
      .catch((e) => this.error(e));
  }

  protected future(a: AnnouncementView): boolean {
    return new Date(a.startsAt).getTime() > Date.now();
  }

  protected startNew(): void {
    this.form.set({
      id: null,
      message: {},
      level: 'INFO',
      audience: 'ALL',
      startsAt: localInput(new Date().toISOString()),
      endsAt: '',
    });
  }

  protected edit(a: AnnouncementView): void {
    this.form.set({
      id: a.id,
      message: { ...a.message },
      level: a.level as Form['level'],
      audience: a.audience as Form['audience'],
      startsAt: localInput(a.startsAt),
      endsAt: localInput(a.endsAt),
    });
  }

  protected save(): void {
    const f = this.form();
    if (!f) return;
    const body = {
      message: f.message,
      level: f.level,
      audience: f.audience,
      startsAt: f.startsAt ? new Date(f.startsAt).toISOString() : undefined,
      endsAt: f.endsAt ? new Date(f.endsAt).toISOString() : undefined,
    };
    const request = f.id
      ? this.api.invoke(updateAnnouncement, { id: f.id, body })
      : this.api.invoke(createAnnouncement, { body });
    request
      .then(() => {
        this.form.set(null);
        this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2500 });
        this.load();
      })
      .catch((e) => this.error(e));
  }

  protected async remove(a: AnnouncementView): Promise<void> {
    if (
      !(await this.dialogs.confirm(this.i18n.translate('admin.announcements.deleteConfirm'), {
        danger: true,
      }))
    )
      return;
    this.api
      .invoke(deleteAnnouncement, { id: a.id })
      .then(() => this.load())
      .catch((e) => this.error(e));
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
