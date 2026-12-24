import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { computed, Component, inject, OnInit, signal } from '@angular/core';
import { DatePipe, NgTemplateOutlet } from '@angular/common';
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
import { HobbyChips, hobbyFilter, NO_SECTION } from '../../shared/hobby-filter';
import { Api } from '../../api/api';
import { createNewsSource } from '../../api/fn/news-controller/create-news-source';
import { deleteNewsSource } from '../../api/fn/news-controller/delete-news-source';
import { fetchNewsSource } from '../../api/fn/news-controller/fetch-news-source';
import { listActiveHobbies } from '../../api/fn/public-config-controller/list-active-hobbies';
import { listNewsSources } from '../../api/fn/news-controller/list-news-sources';
import { updateNewsSource } from '../../api/fn/news-controller/update-news-source';
import { HobbyView } from '../../api/models/hobby-view';
import { NewsSourceRequest } from '../../api/models/news-source-request';
import { NewsSourceView } from '../../api/models/news-source-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { Dialogs } from '../../shared/dialogs';
import { SUGGESTED_NEWS, SuggestedSource } from './suggested-news';

/** Formulario de una fuente (nueva o en edición). */
interface SourceForm {
  name: string;
  url: string;
  hobby: string;
  /** Juego, si el hobby se divide (ADR-124). */
  section: string;
  language: string;
  active: boolean;
  fetchIntervalMinutes: number;
}

const EMPTY: SourceForm = {
  name: '',
  url: '',
  hobby: '',
  section: '',
  language: 'es',
  active: true,
  fetchIntervalMinutes: 60,
};

/**
 * Fuentes de noticias (/admin/news-sources, ADR-048): feeds RSS/Atom por hobby, cada
 * cuánto se importan, importar ahora y el resultado de la última importación.
 */
@Component({
  selector: 'hc-admin-news-sources',
  imports: [
    DatePipe,
    HobbyChips,
    NgTemplateOutlet,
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
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.news.title') }}</h1>
      <p class="muted">{{ t('admin.news.lead') }}</p>

      <ng-template #fields let-f>
        <div class="row">
          <mat-form-field class="grow">
            <mat-label>{{ t('admin.news.name') }}</mat-label>
            <input matInput [(ngModel)]="f.name" maxlength="100" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('admin.news.hobby') }}</mat-label>
            <mat-select [(ngModel)]="f.hobby">
              @for (h of hobbies(); track h.slug) {
                <mat-option [value]="h.slug">{{ h.name }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          @if (sections.of(f.hobby).length) {
            <mat-form-field>
              <mat-label>{{ t('admin.news.section') }}</mat-label>
              <mat-select [(ngModel)]="f.section">
                @for (s of sections.of(f.hobby); track s.code) {
                  <mat-option [value]="s.code">{{ s.label }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          }
        </div>
        <mat-form-field class="full">
          <mat-label>{{ t('admin.news.url') }}</mat-label>
          <input matInput type="url" [(ngModel)]="f.url" placeholder="https://…/feed.xml" />
          <mat-hint>{{ t('admin.news.urlHint') }}</mat-hint>
        </mat-form-field>
        <div class="row">
          <mat-form-field class="small-field">
            <mat-label>{{ t('admin.news.language') }}</mat-label>
            <mat-select [(ngModel)]="f.language">
              <mat-option value="es">Español</mat-option>
              <mat-option value="en">English</mat-option>
            </mat-select>
          </mat-form-field>
          <mat-form-field class="small-field">
            <mat-label>{{ t('admin.news.interval') }}</mat-label>
            <input
              matInput
              type="number"
              min="15"
              max="1440"
              [(ngModel)]="f.fetchIntervalMinutes"
            />
            <mat-hint>{{ t('admin.news.intervalHint') }}</mat-hint>
          </mat-form-field>
          <mat-slide-toggle [(ngModel)]="f.active">{{ t('admin.news.active') }}</mat-slide-toggle>
        </div>
      </ng-template>

      <hc-hobby-chips [filter]="filter" />

      @if (adding()) {
        <mat-card appearance="outlined" class="card">
          <mat-card-header>
            <mat-icon matCardAvatar>add</mat-icon>
            <mat-card-title>{{ t('admin.news.new') }}</mat-card-title>
          </mat-card-header>
          <mat-card-content>
            <ng-container *ngTemplateOutlet="fields; context: { $implicit: draft }" />
            <div class="actions">
              <button mat-flat-button (click)="create()" [disabled]="!valid(draft)">
                {{ t('admin.news.add') }}
              </button>
              <button mat-button (click)="adding.set(false)">{{ t('common.cancel') }}</button>
            </div>
          </mat-card-content>
        </mat-card>
      } @else {
        <button mat-stroked-button class="new" (click)="add()">
          <mat-icon>add</mat-icon>{{ t('admin.news.new') }}
        </button>
      }

      @if (suggested().length) {
        <mat-card appearance="outlined" class="card">
          <mat-card-header>
            <mat-icon matCardAvatar>recommend</mat-icon>
            <mat-card-title>{{ t('admin.news.suggested') }}</mat-card-title>
            <mat-card-subtitle>{{ t('admin.news.suggestedHint') }}</mat-card-subtitle>
          </mat-card-header>
          <mat-card-content>
            <ul class="suggested">
              @for (s of allSuggested() ? suggested() : suggested().slice(0, FEW); track s.url) {
                <li>
                  <span class="grow">
                    <strong>{{ s.name }}</strong>
                    <small class="muted"
                      >{{ hobbyName(s.hobby) }}
                      @if (sectionName(s); as name) {
                        · {{ name }}
                      }
                      · {{ s.language.toUpperCase() }}</small
                    >
                  </span>
                  <button
                    mat-stroked-button
                    [disabled]="!!busy()"
                    [attr.aria-label]="t('admin.news.addSuggested', { name: s.name })"
                    (click)="addSuggested(s)"
                  >
                    <mat-icon>add</mat-icon>{{ t('admin.news.addAndFetch') }}
                  </button>
                </li>
              }
            </ul>
            @if (!allSuggested() && suggested().length > FEW) {
              <button mat-button (click)="allSuggested.set(true)">
                {{ t('admin.news.allSuggested', { count: suggested().length }) }}
              </button>
            }
          </mat-card-content>
        </mat-card>
      }

      @for (s of shown(); track s.id) {
        <mat-card appearance="outlined" class="card">
          <mat-card-header>
            <mat-icon matCardAvatar>rss_feed</mat-icon>
            <mat-card-title>{{ s.name }}</mat-card-title>
            <mat-card-subtitle>
              <a [routerLink]="['/h', s.hobby, 'news']" [queryParams]="{ section: s.section }">{{
                hobbyName(s.hobby)
              }}</a>
              @if (sectionName(s); as name) {
                · {{ name }}
              }
              ·
              {{ t('admin.news.count', { count: s.newsCount }) }}
              @if (s.lastFetchedAt) {
                · {{ t('admin.news.lastFetch') }}
                {{ s.lastFetchedAt | date: 'short' : undefined : language.current() }}
              }
            </mat-card-subtitle>
          </mat-card-header>
          <mat-card-content>
            <div class="status">
              <span class="tag" [class.ok]="s.active">{{
                t(s.active ? 'admin.news.on' : 'admin.news.off')
              }}</span>
              @if (s.lastFetchedAt) {
                <span class="tag" [class.ok]="!s.lastError" [class.bad]="!!s.lastError">
                  {{ t(s.lastError ? 'admin.news.failed' : 'admin.news.ok') }}
                </span>
              }
            </div>
            @if (s.lastError) {
              <p class="error">{{ s.lastError }}</p>
            }
            @if (editing() === s.id) {
              <ng-container *ngTemplateOutlet="fields; context: { $implicit: edit }" />
              <div class="save-bar">
                <button mat-flat-button (click)="save(s)" [disabled]="!valid(edit)">
                  {{ t('common.save') }}
                </button>
                <button mat-button (click)="editing.set(null)">{{ t('common.cancel') }}</button>
              </div>
            } @else {
              <p class="url">{{ s.url }}</p>
              <p class="muted small">
                {{ s.language.toUpperCase() }} ·
                {{ t('admin.news.every', { minutes: s.fetchIntervalMinutes }) }}
              </p>
              <div class="actions">
                <button mat-stroked-button (click)="fetch(s)" [disabled]="busy() === s.id">
                  <mat-icon>download</mat-icon>{{ t('admin.news.fetch') }}
                </button>
                <button mat-button (click)="startEdit(s)">
                  <mat-icon>edit</mat-icon>{{ t('common.edit') }}
                </button>
                <button mat-button class="danger" (click)="remove(s)">
                  <mat-icon>delete</mat-icon>{{ t('common.delete') }}
                </button>
              </div>
            }
          </mat-card-content>
        </mat-card>
      } @empty {
        @if (sources()) {
          <p class="muted">{{ t('admin.news.none') }}</p>
        }
      }
    </ng-container>
  `,
  styles: `
    .suggested {
      list-style: none;
      margin: 8px 0 0;
      padding: 0;
      li {
        display: flex;
        align-items: center;
        gap: 12px;
        padding: 8px 0;
        border-top: 1px solid var(--mat-sys-outline-variant);
      }
      .grow {
        flex: 1;
        min-width: 0;
        display: grid;
      }
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .new {
      margin-bottom: 16px;
    }
    .card {
      margin-bottom: 16px;
      max-width: 860px;
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: 8px 16px;
      align-items: center;
    }
    .grow {
      flex: 1 1 240px;
    }
    .full {
      width: 100%;
    }
    .small-field {
      width: 180px;
    }
    .status {
      display: flex;
      gap: 8px;
      margin-top: 8px;
    }
    .tag {
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-surface-container-high);
      font: var(--mat-sys-label-medium);
    }
    .tag.ok {
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
    .tag.bad {
      background: var(--mat-sys-error-container);
      color: var(--mat-sys-on-error-container);
    }
    .url {
      font-family: ui-monospace, monospace;
      font-size: 13px;
      overflow-wrap: anywhere;
      margin: 12px 0 0;
    }
    .error {
      color: var(--mat-sys-error);
      font: var(--mat-sys-body-small);
      overflow-wrap: anywhere;
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin-top: 12px;
    }
    .danger {
      color: var(--mat-sys-error);
    }
  `,
})
export class AdminNewsSources implements OnInit {
  private readonly api = inject(Api);
  protected readonly sections = inject(HobbySections);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly language = inject(LanguageService);
  private readonly dialogs = inject(Dialogs);
  protected readonly sources = signal<NewsSourceView[] | null>(null);
  /** Hobby y juego de las fuentes (ADR-192). */
  protected readonly filter = hobbyFilter({
    remember: 'admin',
    counts: computed(
      () => this.sources()?.map((s) => ({ hobby: s.hobby, section: s.section, count: 1 })) ?? null,
    ),
    all: true,
    sections: true,
  });
  protected readonly shown = computed(() =>
    this.filter
      .only(this.sources() ?? [], (s) => s.hobby)
      .filter((s) => !this.filter.section() || (s.section ?? NO_SECTION) === this.filter.section()),
  );
  protected readonly hobbies = signal<HobbyView[]>([]);
  /** Las recomendadas que faltan, de los hobbies activos y de lo que se está mirando (ADR-260). */
  protected readonly suggested = computed(() => {
    const have = this.sources();
    if (!have) return [];
    const section = this.filter.section();
    const pending = SUGGESTED_NEWS.filter(
      (s) =>
        this.hobbies().some((h) => h.slug === s.hobby) &&
        !have.some((x) => x.hobby === s.hobby && x.url === s.url) &&
        // Un juego del que aún no hay cartas no es una sección (ADR-124)
        (!s.section ||
          !this.sections.of(s.hobby).length ||
          this.sections.of(s.hobby).some((x) => x.code === s.section)) &&
        (!section || s.section === section),
    );
    return this.filter.only(pending, (s) => s.hobby);
  });
  /** Son muchas: de entrada, unas pocas. */
  protected readonly FEW = 8;
  protected readonly allSuggested = signal(false);
  protected readonly editing = signal<string | null>(null);
  /** El formulario de alta, abierto. */
  protected readonly adding = signal(false);
  protected readonly busy = signal<string | null>(null);
  protected draft: SourceForm = { ...EMPTY };
  protected edit: SourceForm = { ...EMPTY };

  ngOnInit(): void {
    this.api.invoke(listActiveHobbies).then((h) => {
      this.hobbies.set(h);
    });
    this.load();
  }

  protected sectionName(s: { hobby: string; section?: string | null }): string | undefined {
    return this.sections.of(s.hobby).find((x) => x.code === s.section)?.label;
  }

  private load(): void {
    this.api.invoke(listNewsSources).then((s) => this.sources.set(s));
  }

  protected hobbyName(slug: string): string {
    return this.hobbies().find((h) => h.slug === slug)?.name ?? slug;
  }

  protected valid(f: SourceForm): boolean {
    const n = Number(f.fetchIntervalMinutes);
    const sections = this.sections.of(f.hobby);
    return (
      (!sections.length || sections.some((s) => s.code === f.section)) &&
      !!f.name.trim() &&
      /^https?:\/\/\S+$/i.test(f.url.trim()) &&
      !!f.hobby &&
      n >= 15 &&
      n <= 1440
    );
  }

  private body(f: SourceForm): NewsSourceRequest {
    return {
      name: f.name.trim(),
      url: f.url.trim(),
      hobby: f.hobby,
      section: this.sections.of(f.hobby).length ? f.section : undefined,
      language: f.language,
      active: f.active,
      fetchIntervalMinutes: Number(f.fetchIntervalMinutes),
    };
  }

  /** Abre el alta con el hobby (y el juego) que se está mirando. */
  protected add(): void {
    const section = this.filter.section();
    this.draft = {
      ...EMPTY,
      hobby: this.filter.hobby() ?? '',
      section: section && section !== NO_SECTION ? section : '',
    };
    this.adding.set(true);
  }

  protected addSuggested(s: SuggestedSource): void {
    this.insert({ ...EMPTY, ...s }, false);
  }

  protected create(): void {
    this.insert(this.draft, true);
  }

  private insert(form: SourceForm, show: boolean): void {
    this.api
      .invoke(createNewsSource, { body: this.body(form) })
      .then((s) => {
        if (show) {
          this.adding.set(false);
          this.filter.pick(s.hobby);
        }
        this.load();
        this.notify('admin.news.created');
        this.fetch(s);
      })
      .catch((e) => this.error(e));
  }

  protected startEdit(s: NewsSourceView): void {
    this.edit = {
      name: s.name,
      url: s.url,
      hobby: s.hobby,
      section: s.section ?? '',
      language: s.language,
      active: s.active,
      fetchIntervalMinutes: s.fetchIntervalMinutes,
    };
    this.editing.set(s.id);
  }

  protected save(s: NewsSourceView): void {
    this.api
      .invoke(updateNewsSource, { id: s.id, body: this.body(this.edit) })
      .then(() => {
        this.editing.set(null);
        this.load();
        this.notify('common.saved');
      })
      .catch((e) => this.error(e));
  }

  protected fetch(s: NewsSourceView): void {
    this.busy.set(s.id);
    this.api
      .invoke(fetchNewsSource, { id: s.id })
      .then((r) => {
        this.load();
        if (r.error) {
          this.snack.open(
            this.i18n.translate('admin.news.fetchFailed', { error: r.error }),
            undefined,
            { duration: 6000 },
          );
        } else {
          this.snack.open(
            this.i18n.translate('admin.news.fetched', { read: r.read, created: r.created }),
            undefined,
            {
              duration: 4000,
            },
          );
        }
      })
      .catch((e) => this.error(e))
      .finally(() => this.busy.set(null));
  }

  protected async remove(s: NewsSourceView): Promise<void> {
    if (
      !(await this.dialogs.confirm(
        this.i18n.translate('admin.news.deleteConfirm', { name: s.name, count: s.newsCount }),
        { danger: true },
      ))
    )
      return;
    this.api
      .invoke(deleteNewsSource, { id: s.id })
      .then(() => this.load())
      .catch((e) => this.error(e));
  }

  private notify(key: string): void {
    this.snack.open(this.i18n.translate(key), undefined, { duration: 2500 });
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
  }
}
