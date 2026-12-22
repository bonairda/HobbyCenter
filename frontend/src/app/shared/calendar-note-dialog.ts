import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../api/api';
import { createCalendarNote } from '../api/fn/calendar-controller/create-calendar-note';
import { deleteCalendarNote } from '../api/fn/calendar-controller/delete-calendar-note';
import { updateCalendarNote } from '../api/fn/calendar-controller/update-calendar-note';
import { CalendarNoteView } from '../api/models/calendar-note-view';
import { problemCode } from '../core/errors/problem';

export interface CalendarNoteData {
  hobby: string;
  section?: string;
  /** Día en el que se empieza (yyyy-MM-dd). */
  day: string;
  note?: CalendarNoteView;
}

/** Apuntar algo en el calendario de un hobby, cambiarlo o borrarlo (ADR-244). Cierra con el día tocado. */
@Component({
  selector: 'hc-calendar-note-dialog',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t(data.note ? 'releases.note.edit' : 'releases.note.add') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="grid">
          @if (error(); as code) {
            <div class="notice error full" role="alert">{{ t('errors.' + code) }}</div>
          }
          <mat-form-field class="full">
            <mat-label>{{ t('releases.note.title') }}</mat-label>
            <input matInput formControlName="title" maxlength="120" required cdkFocusInitial />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('releases.note.day') }}</mat-label>
            <input matInput type="date" formControlName="day" required />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('releases.note.time') }}</mat-label>
            <input matInput type="time" formControlName="time" />
          </mat-form-field>
          <mat-form-field class="full">
            <mat-label>{{ t('releases.note.remind') }}</mat-label>
            <mat-select formControlName="remindBefore">
              <mat-option [value]="-1">{{ t('releases.note.noRemind') }}</mat-option>
              @for (d of [0, 1, 7]; track d) {
                <mat-option [value]="d">{{ t('releases.note.before.' + d) }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field class="full">
            <mat-label>{{ t('releases.note.notes') }}</mat-label>
            <textarea matInput formControlName="notes" rows="3" maxlength="1000"></textarea>
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          @if (data.note) {
            <button
              mat-button
              type="button"
              class="delete"
              [disabled]="saving()"
              (click)="remove()"
            >
              <mat-icon>delete</mat-icon>{{ t('common.delete') }}
            </button>
          }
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
      grid-template-columns: repeat(auto-fit, minmax(140px, 1fr));
      gap: 0 12px;
    }
    .full {
      grid-column: 1 / -1;
    }
    .delete {
      color: var(--mat-sys-error);
      margin-right: auto;
    }
  `,
})
export class CalendarNoteDialog {
  private readonly api = inject(Api);
  private readonly ref = inject<MatDialogRef<CalendarNoteDialog, string>>(MatDialogRef);
  protected readonly data = inject<CalendarNoteData>(MAT_DIALOG_DATA);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly form = inject(FormBuilder).nonNullable.group({
    title: [this.data.note?.title ?? '', [Validators.required, Validators.pattern(/\S/)]],
    day: [this.data.note?.day ?? this.data.day, Validators.required],
    time: [this.data.note?.time ?? ''],
    // -1 = sin aviso (mat-select no muestra la opción con valor null)
    remindBefore: [this.data.note ? (this.data.note.remindBefore ?? -1) : 0],
    notes: [this.data.note?.notes ?? ''],
  });

  protected save(): Promise<void> {
    const v = this.form.getRawValue();
    const body = {
      title: v.title.trim(),
      day: v.day,
      time: v.time || undefined,
      notes: v.notes.trim() || undefined,
      remindBefore: v.remindBefore < 0 ? undefined : v.remindBefore,
      section: this.data.section,
    };
    const { hobby, note } = this.data;
    return this.run(
      () =>
        note
          ? this.api.invoke(updateCalendarNote, { hobby, id: note.id, body })
          : this.api.invoke(createCalendarNote, { hobby, body }),
      v.day,
    );
  }

  protected remove(): Promise<void> {
    const note = this.data.note!;
    return this.run(
      () => this.api.invoke(deleteCalendarNote, { hobby: this.data.hobby, id: note.id }),
      note.day,
    );
  }

  private async run(action: () => Promise<unknown>, day: string): Promise<void> {
    if (this.saving()) return;
    this.saving.set(true);
    this.error.set(null);
    try {
      await action();
      this.ref.close(day);
    } catch (e) {
      this.error.set(problemCode(e));
      this.saving.set(false);
    }
  }
}
