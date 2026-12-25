import { keepSignals } from '../../core/navigation/back.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { deleteJournalEntry } from '../../api/fn/journal-controller/delete-journal-entry';
import { listMyJournal } from '../../api/fn/journal-controller/list-my-journal';
import { JournalEntryView } from '../../api/models/journal-entry-view';
import { JournalView } from '../../api/models/journal-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { Dialogs } from '../../shared/dialogs';
import { minutesText, openJournalDialog } from '../../shared/journal';
import { EmptyState, SkeletonGrid } from '../../shared/states';

/** Agrupa las entradas por mes (yyyy-MM), conservando el orden (las más recientes primero). */
export function byMonth(
  entries: JournalEntryView[],
): { month: string; entries: JournalEntryView[] }[] {
  const out: { month: string; entries: JournalEntryView[] }[] = [];
  for (const e of entries) {
    const month = e.day.slice(0, 7);
    const last = out[out.length - 1];
    if (last?.month === month) last.entries.push(e);
    else out.push({ month, entries: [e] });
  }
  return out;
}

/**
 * Diario de actividad de un hobby (/h/:hobby/journal, ADR-102): cada partida, lectura, visionado o
 * sesión anotada, por meses, con el total del año. Se anota desde la ficha del item.
 */
@Component({
  selector: 'hc-journal-page',
  imports: [
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatSelectModule,
    TranslocoDirective,
    EmptyState,
    SkeletonGrid,
  ],
  template: `
    <ng-container *transloco="let t">
      <div class="head">
        <div>
          <h1 class="page-title">{{ t('journal.title') }}</h1>
        </div>
        <mat-form-field class="year" subscriptSizing="dynamic">
          <mat-label>{{ t('journal.year') }}</mat-label>
          <mat-select [ngModel]="year()" (ngModelChange)="year.set($event)">
            @for (y of years; track y) {
              <mat-option [value]="y">{{ y }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
      </div>
      @if (loading()) {
        <hc-skeleton-grid [count]="3" layout="list" />
      } @else if (journal(); as j) {
        @if (j.sessions) {
          <p class="totals">
            <strong>{{ t('journal.sessions', { count: j.sessions }) }}</strong>
            @if (j.minutes) {
              · {{ t('journal.total', { time: time(j.minutes) }) }}
            }
          </p>
          @for (g of months(); track g.month) {
            <section>
              <h2>{{ monthName(g.month) }}</h2>
              <ul class="entries">
                @for (e of g.entries; track e.id) {
                  <li>
                    <span class="day">{{ e.day.slice(8) }}</span>
                    <div class="body">
                      <a [routerLink]="['/h', hobby(), 'items', e.item.id]">{{ e.item.title }}</a>
                      <span class="meta">
                        {{ t('journal.kinds.' + e.kind) }}
                        @if (e.durationMinutes) {
                          · {{ time(e.durationMinutes) }}
                        }
                        @if (e.players.length) {
                          · {{ players(e) }}
                        }
                        @if (e.visibility === 'PUBLIC') {
                          ·
                          <mat-icon class="tiny" [attr.aria-label]="t('journal.isShared')"
                            >public</mat-icon
                          >
                        }
                      </span>
                      @if (e.notes) {
                        <p class="notes">{{ e.notes }}</p>
                      }
                    </div>
                    <button
                      mat-icon-button
                      type="button"
                      (click)="edit(e)"
                      [attr.aria-label]="t('journal.editEntry', { title: e.item.title })"
                    >
                      <mat-icon>edit</mat-icon>
                    </button>
                    <button
                      mat-icon-button
                      type="button"
                      (click)="remove(e)"
                      [attr.aria-label]="t('journal.deleteEntry', { title: e.item.title })"
                    >
                      <mat-icon>delete</mat-icon>
                    </button>
                  </li>
                }
              </ul>
            </section>
          }
        } @else {
          <hc-empty-state
            icon="edit_calendar"
            [title]="t('journal.emptyTitle')"
            [text]="t('journal.emptyText')"
          >
            @if (navigation.hobbyHas(hobby(), '/collection')) {
              <a mat-flat-button [routerLink]="['/h', hobby(), 'collection']">{{
                t('journal.toCollection')
              }}</a>
            } @else {
              <a mat-flat-button [routerLink]="['/h', hobby(), 'catalog']">{{
                t('shelf.goToCatalog')
              }}</a>
            }
          </hc-empty-state>
        }
      }
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      align-items: flex-start;
      gap: 12px;
    }
    .lead {
      color: var(--mat-sys-on-surface-variant);
      margin: -8px 0 16px;
    }
    .year {
      width: 120px;
    }
    .totals {
      margin: 0 0 8px;
    }
    h2 {
      font: var(--mat-sys-title-medium);
      margin: 16px 0 4px;
    }
    h2::first-letter {
      text-transform: uppercase;
    }
    .entries {
      list-style: none;
      padding: 0;
      margin: 0;
      li {
        display: flex;
        align-items: flex-start;
        gap: 12px;
        padding: 8px 0;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
      }
    }
    .day {
      font: var(--mat-sys-title-medium);
      font-variant-numeric: tabular-nums;
      color: var(--mat-sys-primary);
      min-width: 2ch;
    }
    .body {
      flex: 1;
      min-width: 0;
    }
    .meta {
      display: block;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .notes {
      margin: 4px 0 0;
      white-space: pre-line;
    }
    .tiny {
      font-size: 14px;
      width: 14px;
      height: 14px;
      vertical-align: -2px;
    }
  `,
})
export class JournalPage {
  protected readonly navigation = inject(NavigationService);
  private readonly api = inject(Api);
  private readonly sections = inject(HobbySections);
  private readonly dialog = inject(MatDialog);
  private readonly dialogs = inject(Dialogs);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly language = inject(LanguageService);
  readonly hobby = input.required<string>();
  protected readonly years = Array.from({ length: 5 }, (_, i) => new Date().getFullYear() - i);
  protected readonly year = signal(new Date().getFullYear());
  protected readonly journal = signal<JournalView | null>(null);
  protected readonly loading = signal(true);
  protected readonly months = computed(() => byMonth(this.journal()?.entries ?? []));
  protected readonly time = minutesText;

  constructor() {
    keepSignals('journal', { year: this.year });
    effect(() => {
      const hobby = this.hobby();
      const year = this.year();
      this.sections.current(hobby);
      untracked(() => this.load(hobby, year));
    });
  }

  protected monthName(month: string): string {
    const [y, m] = month.split('-').map(Number);
    return new Intl.DateTimeFormat(this.language.current(), {
      month: 'long',
      year: 'numeric',
    }).format(new Date(y, m - 1, 1));
  }

  protected players(e: JournalEntryView): string {
    return e.players.map((p) => (p.winner ? `🏆 ${p.name}` : p.name)).join(', ');
  }

  protected async edit(e: JournalEntryView): Promise<void> {
    const saved = await openJournalDialog(this.dialog, {
      itemId: e.item.id,
      itemTitle: e.item.title,
      hobby: this.hobby(),
      entry: e,
    });
    if (saved) await this.load(this.hobby(), this.year());
  }

  protected async remove(e: JournalEntryView): Promise<void> {
    const ok = await this.dialogs.confirm(
      this.i18n.translate('journal.confirmDelete', { title: e.item.title, day: e.day }),
      { danger: true, confirmKey: 'common.delete' },
    );
    if (!ok) return;
    try {
      await this.api.invoke(deleteJournalEntry, { id: e.id });
      await this.load(this.hobby(), this.year());
    } catch (err) {
      this.snack.open(this.i18n.translate(problemKey(err)), undefined, { duration: 4000 });
    }
  }

  private async load(hobby: string, year: number): Promise<void> {
    this.loading.set(true);
    try {
      this.journal.set(
        await this.api.invoke(listMyJournal, {
          hobby,
          section: this.sections.current(hobby)?.code,
          year,
        }),
      );
    } catch {
      this.journal.set(null);
    } finally {
      this.loading.set(false);
    }
  }
}
