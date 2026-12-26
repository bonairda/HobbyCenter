import { Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatRadioModule } from '@angular/material/radio';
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
import { localInput, toIso } from '../../shared/local-date';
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
  placement: 'MAIN' | 'SECONDARY';
  fixed: boolean;
}

/**
 * Anuncios (/admin/announcements, ADR-091, ADR-324): principales, en la barra de arriba de toda la web, o
 * secundarios, en una tarjeta de Inicio; con nivel, público, fechas y si se pueden cerrar.
 */
@Component({
  selector: 'hc-admin-announcements',
  imports: [
    DatePipe,
    FormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatRadioModule,
    MatSelectModule,
    TranslocoDirective,
    EmptyState,
    I18nInput,
  ],
  template: `
    <ng-container *transloco="let t">
      <div class="head">
        <h1 class="page-title">{{ t('admin.announcements.title') }}</h1>
        @if (!form()) {
          <button mat-flat-button (click)="startNew()">
            <mat-icon>add</mat-icon>{{ t('admin.announcements.new') }}
          </button>
        }
      </div>

      @if (form(); as f) {
        <form class="editor" (submit)="$event.preventDefault(); save()">
          <div
            class="preview"
            [class.warning]="f.level === 'WARNING'"
            [class.card]="f.placement === 'SECONDARY'"
            role="note"
          >
            <mat-icon aria-hidden="true">{{
              f.level === 'WARNING' ? 'warning' : 'campaign'
            }}</mat-icon>
            <span>{{
              f.message[lang.current()] || f.message['es'] || t('admin.announcements.previewEmpty')
            }}</span>
            @if (!f.fixed) {
              <mat-icon aria-hidden="true">close</mat-icon>
            }
          </div>
          <hc-i18n-input [label]="t('admin.announcements.message')" [(value)]="f.message" />
          <mat-radio-group
            class="places"
            [attr.aria-label]="t('admin.announcements.placement')"
            [(ngModel)]="f.placement"
            name="placement"
          >
            @for (p of placements; track p) {
              <mat-radio-button [value]="p">
                <strong>{{ t('admin.announcements.placements.' + p) }}</strong>
                <small>{{ t('admin.announcements.where.' + p) }}</small>
              </mat-radio-button>
            }
          </mat-radio-group>
          <div class="row">
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('admin.announcements.level') }}</mat-label>
              <mat-select [(ngModel)]="f.level" name="level">
                @for (l of levels; track l) {
                  <mat-option [value]="l">{{ t('admin.announcements.levels.' + l) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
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
          <mat-checkbox [(ngModel)]="f.fixed" name="fixed">{{
            t('admin.announcements.fixed')
          }}</mat-checkbox>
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

      @for (g of groups(); track g.state) {
        <h2>{{ t('admin.announcements.groups.' + g.state) }}</h2>
        <ul class="list">
          @for (a of g.items; track a.id) {
            <li [class.warning]="a.level === 'WARNING'" [class.off]="g.state === 'ended'">
              <mat-icon aria-hidden="true">{{
                a.level === 'WARNING' ? 'warning' : 'campaign'
              }}</mat-icon>
              <div class="grow">
                <strong>{{ a.message[lang.current()] || a.message['es'] }}</strong>
                <span class="muted small">
                  {{ t('admin.announcements.placements.' + a.placement) }} ·
                  {{ t('admin.announcements.audiences.' + a.audience) }} ·
                  {{ a.startsAt | date: 'short' : undefined : lang.current() }}
                  →
                  {{
                    a.endsAt
                      ? (a.endsAt | date: 'short' : undefined : lang.current())
                      : t('admin.announcements.noEnd')
                  }}
                  @if (!a.dismissible) {
                    · {{ t('admin.announcements.fixedShort') }}
                  }
                </span>
              </div>
              <span class="buttons">
                <button mat-button (click)="edit(a)">{{ t('common.edit') }}</button>
                <button mat-button class="danger" (click)="remove(a)">
                  {{ t('common.delete') }}
                </button>
              </span>
            </li>
          }
        </ul>
      } @empty {
        <hc-empty-state icon="campaign" [title]="t('admin.announcements.empty')" />
      }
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
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(min(190px, 100%), 1fr));
      gap: 12px;
      align-items: start;
      margin: 12px 0 8px;
    }
    .places {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(min(260px, 100%), 1fr));
      gap: 4px 12px;
      small {
        display: block;
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .preview {
      display: flex;
      align-items: center;
      gap: 8px;
      margin-bottom: 16px;
      padding: 10px 14px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
      span {
        flex: 1;
        min-width: 0;
        overflow-wrap: anywhere;
      }
      &.warning {
        background: var(--mat-sys-error-container);
        color: var(--mat-sys-on-error-container);
      }
      &.card {
        max-width: 420px;
        background: var(--mat-sys-surface-container-low);
        color: var(--mat-sys-on-surface);
        border: 1px solid var(--mat-sys-outline-variant);
      }
    }
    h2 {
      margin: 20px 0 8px;
      font: var(--mat-sys-title-medium);
    }
    .list {
      display: grid;
      gap: 8px;
      list-style: none;
      margin: 0;
      padding: 0;
      max-width: 960px;
      li {
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        gap: 4px 12px;
        padding: 10px 14px;
        border-radius: var(--hc-radius);
        border: 1px solid var(--mat-sys-outline-variant);
        background: var(--mat-sys-surface-container-low);
        > mat-icon {
          flex: none;
          color: var(--mat-sys-tertiary);
        }
        &.warning > mat-icon {
          color: var(--mat-sys-error);
        }
        &.off {
          background: none;
        }
      }
    }
    .grow {
      flex: 1 1 220px;
      min-width: 0;
      display: flex;
      flex-direction: column;
      overflow-wrap: anywhere;
    }
    .buttons {
      margin-left: auto;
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
  protected readonly levels: Form['level'][] = ['INFO', 'WARNING'];
  protected readonly placements: Form['placement'][] = ['MAIN', 'SECONDARY'];
  protected readonly items = signal<AnnouncementView[]>([]);
  protected readonly groups = computed(() =>
    (['active', 'scheduled', 'ended'] as const)
      .map((state) => ({ state, items: this.items().filter((a) => this.state(a) === state) }))
      .filter((g) => g.items.length),
  );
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

  private state(a: AnnouncementView): 'active' | 'scheduled' | 'ended' {
    if (a.active) return 'active';
    return new Date(a.startsAt).getTime() > Date.now() ? 'scheduled' : 'ended';
  }

  protected startNew(): void {
    this.form.set({
      id: null,
      message: {},
      level: 'INFO',
      audience: 'ALL',
      startsAt: localInput(new Date().toISOString()),
      endsAt: '',
      placement: 'MAIN',
      fixed: false,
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
      placement: a.placement as Form['placement'],
      fixed: !a.dismissible,
    });
  }

  protected save(): void {
    const f = this.form();
    if (!f) return;
    const body = {
      message: f.message,
      level: f.level,
      audience: f.audience,
      startsAt: toIso(f.startsAt),
      endsAt: toIso(f.endsAt),
      placement: f.placement,
      dismissible: !f.fixed,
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
