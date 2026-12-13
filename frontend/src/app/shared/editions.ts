import { Component, effect, inject, input, output, signal, untracked } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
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
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../api/api';
import { createItemEdition } from '../api/fn/editions-controller/create-item-edition';
import { listItemEditions } from '../api/fn/editions-controller/list-item-editions';
import { EditionView } from '../api/models/edition-view';
import { problemCode } from '../core/errors/problem';

/** Texto corto de una edición: «Primera edición · 2008 · es · foil». */
export function editionText(e: EditionView): string {
  return [e.label, e.year, e.language, e.format, e.finish]
    .filter((v) => v != null && v !== '')
    .join(' · ');
}

/** Añadir una edición o variante a un item (ADR-099). Devuelve la creada. */
@Component({
  selector: 'hc-edition-dialog',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('editions.add') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="grid">
          @if (error(); as code) {
            <div class="notice error full" role="alert">{{ t('errors.' + code) }}</div>
          }
          <mat-form-field class="full">
            <mat-label>{{ t('editions.label') }}</mat-label>
            <input matInput formControlName="label" maxlength="120" required cdkFocusInitial />
            <mat-hint>{{ t('editions.labelHint') }}</mat-hint>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('editions.year') }}</mat-label>
            <input matInput type="number" formControlName="year" min="1800" max="2200" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('editions.language') }}</mat-label>
            <input matInput formControlName="language" maxlength="10" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('editions.format') }}</mat-label>
            <input matInput formControlName="format" maxlength="60" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('editions.finish') }}</mat-label>
            <input matInput formControlName="finish" maxlength="60" />
          </mat-form-field>
          <mat-form-field class="full">
            <mat-label>{{ t('editions.code') }}</mat-label>
            <input matInput formControlName="code" maxlength="24" />
          </mat-form-field>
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
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: 0 12px;
      min-width: min(460px, 80vw);
    }
    .full {
      grid-column: 1 / -1;
    }
  `,
})
export class EditionDialog {
  private readonly api = inject(Api);
  private readonly ref = inject(MatDialogRef<EditionDialog, EditionView>);
  private readonly data = inject<{ itemId: string }>(MAT_DIALOG_DATA);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    label: ['', [Validators.required, Validators.maxLength(120)]],
    year: [null as number | null],
    language: [''],
    format: [''],
    finish: [''],
    code: [''],
  });

  protected async save(): Promise<void> {
    this.saving.set(true);
    this.error.set(null);
    const v = this.form.getRawValue();
    try {
      const created = await this.api.invoke(createItemEdition, {
        id: this.data.itemId,
        body: {
          label: v.label.trim(),
          year: v.year ?? undefined,
          language: v.language || undefined,
          format: v.format || undefined,
          finish: v.finish || undefined,
          code: v.code || undefined,
        },
      });
      this.ref.close(created);
    } catch (e) {
      this.error.set(problemCode(e));
    } finally {
      this.saving.set(false);
    }
  }
}

/**
 * Elegir la edición de un item, con la opción de añadir otra (ADR-099). Emite el id elegido
 * (o null para «sin especificar»).
 */
@Component({
  selector: 'hc-edition-select',
  imports: [MatFormFieldModule, MatSelectModule, TranslocoDirective],
  template: `
    <mat-form-field *transloco="let t" subscriptSizing="dynamic" class="edition">
      <mat-label>{{ t('editions.edition') }}</mat-label>
      <mat-select [value]="selected()" (selectionChange)="pick($event.value)">
        <mat-option [value]="null">{{ t('editions.unspecified') }}</mat-option>
        @for (e of editions(); track e.id) {
          <mat-option [value]="e.id">{{ text(e) }}</mat-option>
        }
        <mat-option value="__new">{{ t('editions.addOther') }}</mat-option>
      </mat-select>
    </mat-form-field>
  `,
  styles: `
    .edition {
      min-width: 220px;
    }
  `,
})
export class EditionSelect {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  readonly itemId = input.required<string>();
  readonly value = input<string | null | undefined>();
  readonly changed = output<string | null>();
  protected readonly editions = signal<EditionView[]>([]);
  protected readonly selected = signal<string | null>(null);
  protected readonly text = editionText;

  constructor() {
    effect(() => {
      const v = this.value() ?? null;
      untracked(() => this.selected.set(v));
    });
    effect(() => {
      const id = this.itemId();
      untracked(() =>
        this.api
          .invoke(listItemEditions, { id })
          .then((list) => this.editions.set(list))
          .catch(() => this.editions.set([])),
      );
    });
  }

  protected pick(value: string | null): void {
    const previous = this.value() ?? null;
    if (value !== '__new') {
      this.selected.set(value);
      this.changed.emit(value);
      return;
    }
    this.dialog
      .open<EditionDialog, { itemId: string }, EditionView>(EditionDialog, {
        data: { itemId: this.itemId() },
      })
      .afterClosed()
      .subscribe((created) => {
        if (created) {
          this.editions.update((list) => [...list, created]);
          this.selected.set(created.id);
          this.changed.emit(created.id);
        } else {
          // Se canceló: el selector vuelve a la que había
          this.selected.set('__new');
          queueMicrotask(() => this.selected.set(previous));
        }
      });
  }
}

/** Ediciones de un item en su ficha, con «Añadir edición» para quien tiene sesión (ADR-099). */
@Component({
  selector: 'hc-item-editions',
  imports: [MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    @if (editions().length || canAdd()) {
      <ng-container *transloco="let t">
        <h2>{{ t('editions.title') }}</h2>
        @if (editions().length) {
          <ul class="editions">
            @for (e of editions(); track e.id) {
              <li>
                <strong>{{ e.label }}</strong>
                <span class="muted">{{ details(e) }}</span>
              </li>
            }
          </ul>
        } @else {
          <p class="muted">{{ t('editions.none') }}</p>
        }
        @if (canAdd()) {
          <button mat-stroked-button type="button" (click)="add()">
            <mat-icon>add</mat-icon>{{ t('editions.add') }}
          </button>
        }
      </ng-container>
    }
  `,
  styles: `
    .editions {
      list-style: none;
      padding: 0;
      margin: 0 0 12px;
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      li {
        display: flex;
        flex-direction: column;
        padding: 8px 12px;
        border-radius: var(--hc-radius);
        border: 1px solid var(--mat-sys-outline-variant);
        background: var(--mat-sys-surface-container-low);
      }
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    /* El aviso de «sin ediciones», con la letra de los demás bloques de la ficha */
    p.muted {
      font: var(--mat-sys-body-medium);
    }
  `,
})
export class ItemEditions {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  readonly itemId = input.required<string>();
  readonly canAdd = input(false);
  protected readonly editions = signal<EditionView[]>([]);

  constructor() {
    effect(() => {
      const id = this.itemId();
      untracked(() =>
        this.api
          .invoke(listItemEditions, { id })
          .then((list) => this.editions.set(list))
          .catch(() => this.editions.set([])),
      );
    });
  }

  protected details(e: EditionView): string {
    return [e.year, e.language, e.format, e.finish, e.code]
      .filter((v) => v != null && v !== '')
      .join(' · ');
  }

  protected add(): void {
    this.dialog
      .open<EditionDialog, { itemId: string }, EditionView>(EditionDialog, {
        data: { itemId: this.itemId() },
      })
      .afterClosed()
      .subscribe((created) => created && this.editions.update((list) => [...list, created]));
  }
}
