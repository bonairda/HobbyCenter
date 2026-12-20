import { DatePipe } from '@angular/common';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { FormArray, FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';
import { Api } from '../api/api';
import { createJournalEntry } from '../api/fn/journal-controller/create-journal-entry';
import { listMyJournal } from '../api/fn/journal-controller/list-my-journal';
import { updateJournalEntry } from '../api/fn/journal-controller/update-journal-entry';
import { JournalEntryRequest } from '../api/models/journal-entry-request';
import { JournalEntryView } from '../api/models/journal-entry-view';
import { JournalView } from '../api/models/journal-view';
import { LanguageService } from '../core/i18n/language.service';
import { problemCode } from '../core/errors/problem';

export type JournalKind = JournalEntryRequest['kind'];
export const JOURNAL_KINDS: JournalKind[] = ['PLAY', 'READ', 'WATCH', 'SESSION'];

/** Lo más habitual en cada hobby: en los libros se lee, en las pantallas se ve, en los juegos se juega. */
export function defaultKind(hobby: string): JournalKind {
  if (hobby === 'books') return 'READ';
  if (hobby === 'screen' || hobby === 'anime-manga') return 'WATCH';
  if (hobby === 'gaming' || hobby === 'juegos-de-mesa' || hobby === 'tcg') return 'PLAY';
  return 'SESSION';
}

/** «1 h 30 min», «45 min». */
export function minutesText(minutes: number | null | undefined): string {
  if (!minutes) return '';
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  return h ? (m ? `${h} h ${m} min` : `${h} h`) : `${m} min`;
}

/** Hoy en formato ISO (yyyy-MM-dd) según el reloj local. */
export function todayIso(now = new Date()): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

export interface JournalDialogData {
  itemId: string;
  itemTitle: string;
  hobby: string;
  entry?: JournalEntryView;
}

/** Anotar (o corregir) una partida, lectura, visionado o sesión (ADR-102). */
@Component({
  selector: 'hc-journal-dialog',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatSlideToggleModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{ t(data.entry ? 'journal.edit' : 'journal.add') }} · {{ data.itemTitle }}
      </h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="grid">
          @if (error(); as code) {
            <div class="notice error full" role="alert">{{ t('errors.' + code) }}</div>
          }
          <mat-form-field>
            <mat-label>{{ t('journal.kind') }}</mat-label>
            <mat-select formControlName="kind">
              @for (k of kinds; track k) {
                <mat-option [value]="k">{{ t('journal.kinds.' + k) }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('journal.day') }}</mat-label>
            <input matInput type="date" formControlName="day" [max]="today" required />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('journal.hours') }}</mat-label>
            <input matInput type="number" formControlName="hours" min="0" max="166" step="any" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('journal.minutes') }}</mat-label>
            <input matInput type="number" formControlName="minutes" min="0" max="10000" />
          </mat-form-field>
          <fieldset class="full players" formArrayName="players">
            <legend>{{ t('journal.players') }}</legend>
            @for (p of players.controls; track $index; let i = $index) {
              <div class="player" [formGroupName]="i">
                <mat-form-field>
                  <mat-label>{{ t('journal.playerName', { n: i + 1 }) }}</mat-label>
                  <input matInput formControlName="name" maxlength="60" />
                </mat-form-field>
                <mat-checkbox formControlName="winner">{{ t('journal.winner') }}</mat-checkbox>
                <button
                  mat-icon-button
                  type="button"
                  (click)="players.removeAt(i)"
                  [attr.aria-label]="t('journal.removePlayer', { n: i + 1 })"
                >
                  <mat-icon>close</mat-icon>
                </button>
              </div>
            }
            @if (players.length < 20) {
              <button mat-button type="button" (click)="addPlayer()">
                <mat-icon>person_add</mat-icon>{{ t('journal.addPlayer') }}
              </button>
            }
          </fieldset>
          <mat-form-field class="full">
            <mat-label>{{ t('journal.notes') }}</mat-label>
            <textarea matInput formControlName="notes" rows="3" maxlength="2000"></textarea>
          </mat-form-field>
          <mat-slide-toggle class="full" formControlName="shared">{{
            t('journal.shared')
          }}</mat-slide-toggle>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button mat-button type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button mat-flat-button type="submit" [disabled]="saving() || form.invalid">
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(160px, 1fr));
      gap: 0 12px;
    }
    .full {
      grid-column: 1 / -1;
    }
    .players {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      padding: 8px 12px;
      margin: 0 0 16px;
      legend {
        padding: 0 4px;
      }
    }
    .player {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0 8px;
      mat-form-field {
        flex: 1 1 160px;
      }
    }
  `,
})
export class JournalDialog {
  private readonly api = inject(Api);
  private readonly ref = inject(MatDialogRef<JournalDialog, JournalEntryView>);
  protected readonly data = inject<JournalDialogData>(MAT_DIALOG_DATA);
  private readonly fb = inject(FormBuilder);
  protected readonly kinds = JOURNAL_KINDS;
  protected readonly today = todayIso();
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly form = this.fb.nonNullable.group({
    kind: [this.data.entry?.kind ?? defaultKind(this.data.hobby), Validators.required],
    day: [this.data.entry?.day ?? this.today, Validators.required],
    hours: [
      this.data.entry?.durationMinutes
        ? Math.floor(this.data.entry.durationMinutes / 60) || null
        : null,
    ],
    minutes: [
      this.data.entry?.durationMinutes ? this.data.entry.durationMinutes % 60 || null : null,
    ],
    players: this.fb.array(
      (this.data.entry?.players ?? []).map((p) =>
        this.fb.nonNullable.group({ name: [p.name], winner: [p.winner] }),
      ),
    ),
    notes: [this.data.entry?.notes ?? ''],
    shared: [this.data.entry?.visibility === 'PUBLIC'],
  });

  protected get players(): FormArray {
    return this.form.controls.players;
  }

  protected addPlayer(): void {
    this.form.controls.players.push(
      this.fb.nonNullable.group({ name: [''], winner: [false as boolean] }),
    );
  }

  protected async save(): Promise<void> {
    this.saving.set(true);
    this.error.set(null);
    const v = this.form.getRawValue();
    const body: JournalEntryRequest = {
      itemId: this.data.itemId,
      kind: v.kind as JournalKind,
      day: v.day,
      durationMinutes: Math.round((v.hours ?? 0) * 60 + (v.minutes ?? 0)) || undefined,
      players: v.players.filter((p) => p.name.trim()),
      notes: v.notes.trim() || undefined,
      visibility: v.shared ? 'PUBLIC' : 'PRIVATE',
    };
    try {
      const saved = this.data.entry
        ? await this.api.invoke(updateJournalEntry, { id: this.data.entry.id, body })
        : await this.api.invoke(createJournalEntry, { body });
      this.ref.close(saved);
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.saving.set(false);
    }
  }
}

/** Abre el diálogo y resuelve la entrada guardada (o null si se cancela). */
export function openJournalDialog(
  dialog: MatDialog,
  data: JournalDialogData,
): Promise<JournalEntryView | null> {
  const ref = dialog.open<JournalDialog, JournalDialogData, JournalEntryView>(JournalDialog, {
    data,
    width: '560px',
    maxWidth: '95vw',
  });
  return firstValueFrom(ref.afterClosed()).then((r) => r ?? null);
}

/** «Mi diario» en la ficha de un item: cuántas veces, cuánto tiempo, las últimas y «Anotar». */
@Component({
  selector: 'hc-item-journal',
  imports: [DatePipe, MatButtonModule, MatIconModule, RouterLink, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <h2>{{ t('journal.mine') }}</h2>
      @if (journal(); as j) {
        @if (j.sessions) {
          <p>
            {{ t('journal.count.' + kind(), { count: j.sessions }) }}
            @if (j.minutes) {
              · {{ t('journal.total', { time: time(j.minutes) }) }}
            }
          </p>
          <ul class="last">
            @for (e of j.entries.slice(0, 3); track e.id) {
              <li>
                <span class="day">{{
                  e.day | date: 'mediumDate' : undefined : language.current()
                }}</span>
                {{ t('journal.kinds.' + e.kind) }}
                @if (e.durationMinutes) {
                  · {{ time(e.durationMinutes) }}
                }
                @if (winners(e); as w) {
                  · <mat-icon class="tiny">emoji_events</mat-icon>{{ w }}
                }
              </li>
            }
          </ul>
        } @else {
          <p class="muted">{{ t('journal.never') }}</p>
        }
      }
      <div class="actions">
        <button mat-stroked-button type="button" (click)="add()">
          <mat-icon>edit_calendar</mat-icon>{{ t('journal.addShort') }}
        </button>
        @if (journal()?.sessions) {
          <a mat-button [routerLink]="['/h', hobby(), 'journal']">{{ t('journal.openAll') }}</a>
        }
      </div>
    </ng-container>
  `,
  styles: `
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .last {
      list-style: none;
      padding: 0;
      margin: 0 0 8px;
      li {
        padding: 2px 0;
      }
    }
    .day {
      font-variant-numeric: tabular-nums;
      color: var(--mat-sys-on-surface-variant);
      margin-right: 6px;
    }
    .tiny {
      font-size: 16px;
      width: 16px;
      height: 16px;
      vertical-align: -3px;
    }
    .actions {
      display: flex;
      gap: 8px;
      flex-wrap: wrap;
    }
  `,
})
export class ItemJournal {
  protected readonly language = inject(LanguageService);
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  readonly itemId = input.required<string>();
  readonly itemTitle = input.required<string>();
  readonly hobby = input.required<string>();
  protected readonly journal = signal<JournalView | null>(null);
  protected readonly time = minutesText;

  constructor() {
    effect(() => {
      const id = this.itemId();
      untracked(() => this.load(id));
    });
  }

  protected kind(): JournalKind {
    return defaultKind(this.hobby());
  }

  protected winners(e: JournalEntryView): string {
    return e.players
      .filter((p) => p.winner)
      .map((p) => p.name)
      .join(', ');
  }

  protected async add(): Promise<void> {
    const saved = await openJournalDialog(this.dialog, {
      itemId: this.itemId(),
      itemTitle: this.itemTitle(),
      hobby: this.hobby(),
    });
    if (saved) await this.load(this.itemId());
  }

  private async load(itemId: string): Promise<void> {
    try {
      this.journal.set(await this.api.invoke(listMyJournal, { itemId }));
    } catch {
      this.journal.set(null);
    }
  }
}
