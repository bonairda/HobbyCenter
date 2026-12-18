import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { deleteRelease } from '../../api/fn/releases-controller/delete-release';
import { listAdminReleases } from '../../api/fn/releases-controller/list-admin-releases';
import { saveRelease } from '../../api/fn/releases-controller/save-release';
import { AdminReleaseView } from '../../api/models/admin-release-view';
import { problemKey } from '../../core/errors/problem';
import { Dialogs } from '../../shared/dialogs';
import { I18nInput, I18nText } from '../../shared/i18n-input';

type ChangeType = 'NEW' | 'IMPROVED' | 'FIXED' | 'SECURITY';

interface ReleaseForm {
  version: string;
  releasedOn: string;
  title: I18nText;
  changes: { type: ChangeType; text: I18nText }[];
  published: boolean;
  /** Versión guardada que se está editando (null = nueva). */
  original: string | null;
}

/**
 * Novedades (/admin/releases, ADR-060): versiones con fecha, título y cambios en español e
 * inglés. Un borrador no se ve hasta publicarlo; la publicada más alta es «la última».
 */
@Component({
  selector: 'hc-admin-releases',
  imports: [
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatSlideToggleModule,
    TranslocoDirective,
    I18nInput,
  ],
  template: `
    <ng-container *transloco="let t">
      <header class="head">
        <div>
          <h1 class="page-title">{{ t('admin.releases.title') }}</h1>
          <p class="muted">
            {{ t('admin.releases.lead') }}
            <a routerLink="/changelog">{{ t('admin.releases.view') }}</a>
          </p>
        </div>
        @if (!form()) {
          <button mat-flat-button (click)="create()">
            <mat-icon>add</mat-icon>{{ t('admin.releases.new') }}
          </button>
        }
      </header>

      @if (form(); as f) {
        <mat-card appearance="outlined" class="card">
          <mat-card-content>
            <div class="row">
              <mat-form-field class="small-field">
                <mat-label>{{ t('admin.releases.version') }}</mat-label>
                <input
                  matInput
                  [(ngModel)]="f.version"
                  placeholder="1.2.3"
                  [disabled]="f.original !== null"
                  maxlength="20"
                />
              </mat-form-field>
              <mat-form-field class="small-field">
                <mat-label>{{ t('admin.releases.date') }}</mat-label>
                <input matInput type="date" [(ngModel)]="f.releasedOn" />
              </mat-form-field>
              <mat-slide-toggle [(ngModel)]="f.published">{{
                t('admin.releases.published')
              }}</mat-slide-toggle>
            </div>
            <hc-i18n-input [label]="t('admin.releases.releaseTitle')" [(value)]="f.title" />
            <h3>{{ t('admin.releases.changes') }}</h3>
            @for (c of f.changes; track $index; let i = $index) {
              <div class="change">
                <mat-form-field class="small-field">
                  <mat-label>{{ t('admin.releases.type') }}</mat-label>
                  <mat-select [(ngModel)]="c.type">
                    @for (type of types; track type) {
                      <mat-option [value]="type">{{ t('changelog.types.' + type) }}</mat-option>
                    }
                  </mat-select>
                </mat-form-field>
                <hc-i18n-input
                  class="grow"
                  [label]="t('admin.releases.text')"
                  [(value)]="c.text"
                  [multiline]="true"
                />
                <button
                  mat-icon-button
                  (click)="f.changes.splice(i, 1)"
                  [disabled]="f.changes.length === 1"
                  [attr.aria-label]="t('common.delete')"
                >
                  <mat-icon>delete</mat-icon>
                </button>
              </div>
            }
            <button
              mat-button
              (click)="f.changes.push({ type: 'NEW', text: {} })"
              [disabled]="f.changes.length >= 50"
            >
              <mat-icon>add</mat-icon>{{ t('admin.releases.addChange') }}
            </button>
            <div class="save-bar">
              <button mat-button (click)="form.set(null)">{{ t('common.cancel') }}</button>
              <button mat-flat-button (click)="save(f)" [disabled]="saving()">
                {{ t('common.save') }}
              </button>
            </div>
          </mat-card-content>
        </mat-card>
      }

      <ul class="list">
        @for (r of releases(); track r.version) {
          <li>
            <div class="info">
              <strong>v{{ r.version }} · {{ r.title['es'] }}</strong>
              <small
                >{{ r.releasedOn }} · {{ t('admin.releases.count', { count: r.changes.length }) }} ·
                {{ r.published ? t('admin.releases.published') : t('admin.releases.draft') }}</small
              >
            </div>
            <button mat-button (click)="edit(r)">{{ t('common.edit') }}</button>
            <button mat-icon-button (click)="remove(r)" [attr.aria-label]="t('common.delete')">
              <mat-icon>delete</mat-icon>
            </button>
          </li>
        }
      </ul>
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      flex-wrap: wrap;
      gap: 8px 24px;
      align-items: flex-end;
      justify-content: space-between;
    }
    .muted,
    small {
      color: var(--mat-sys-on-surface-variant);
    }
    .card {
      margin: 16px 0;
    }
    .row,
    .change {
      display: flex;
      flex-wrap: wrap;
      gap: 0 12px;
      align-items: center;
    }
    .change {
      align-items: flex-start;
      border-top: 1px solid var(--mat-sys-outline-variant);
      padding-top: 12px;
    }
    .grow {
      flex: 1;
      min-width: 240px;
    }
    .small-field {
      width: 180px;
    }
    .actions {
      display: flex;
      justify-content: flex-end;
      gap: 8px;
    }
    .list {
      list-style: none;
      padding: 0;
      li {
        display: flex;
        align-items: center;
        gap: 8px;
        padding: 8px 0;
        border-top: 1px solid var(--mat-sys-outline-variant);
      }
    }
    .info {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
    }
  `,
})
export class AdminReleases implements OnInit {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);

  protected readonly types: ChangeType[] = ['NEW', 'IMPROVED', 'FIXED', 'SECURITY'];
  protected readonly releases = signal<AdminReleaseView[]>([]);
  protected readonly form = signal<ReleaseForm | null>(null);
  protected readonly saving = signal(false);

  ngOnInit(): void {
    void this.load();
  }

  protected create(): void {
    const latest = this.releases().find((r) => r.published)?.version ?? '0.0.0';
    const [major, minor] = latest.split('.').map(Number);
    this.form.set({
      version: `${major}.${minor + 1}.0`,
      releasedOn: new Date().toISOString().substring(0, 10),
      title: {},
      changes: [{ type: 'NEW', text: {} }],
      published: false,
      original: null,
    });
  }

  protected edit(r: AdminReleaseView): void {
    this.form.set({
      version: r.version,
      releasedOn: r.releasedOn,
      title: { ...r.title },
      changes: r.changes.map((c) => ({ type: c.type as ChangeType, text: { ...c.text } })),
      published: r.published,
      original: r.version,
    });
  }

  protected async save(f: ReleaseForm): Promise<void> {
    this.saving.set(true);
    try {
      await this.api.invoke(saveRelease, {
        version: f.version.trim(),
        body: {
          releasedOn: f.releasedOn,
          title: f.title,
          changes: f.changes,
          published: f.published,
        },
      });
      this.form.set(null);
      this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2000 });
      await this.load();
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
    } finally {
      this.saving.set(false);
    }
  }

  protected async remove(r: AdminReleaseView): Promise<void> {
    const ok = await this.dialogs.confirm(
      this.i18n.translate('admin.releases.deleteConfirm', { version: r.version }),
      {
        danger: true,
      },
    );
    if (!ok) return;
    try {
      await this.api.invoke(deleteRelease, { version: r.version });
      await this.load();
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
    }
  }

  private async load(): Promise<void> {
    this.releases.set(await this.api.invoke(listAdminReleases, {}));
  }
}
