import { CdkDragDrop, DragDropModule, moveItemInArray } from '@angular/cdk/drag-drop';
import { Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';
import { ShortcutView } from '../../api/models/shortcut-view';
import { Place, Places } from '../../core/navigation/places.service';
import { MAX_SHORTCUTS, ShortcutsService } from '../../core/navigation/shortcuts.service';

/** Elegir y ordenar los accesos rápidos (ADR-347). Se guarda solo, como la apariencia. */
@Component({
  selector: 'hc-shortcuts-dialog',
  imports: [
    DragDropModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{ t('shortcuts.title') }}
        <span class="count">{{ chosen().length }} / {{ max }}</span>
      </h2>
      <mat-dialog-content>
        <ul class="chosen" cdkDropList (cdkDropListDropped)="drop($event)">
          @for (p of chosen(); track p.route + p.section; let i = $index) {
            <li cdkDrag animate.leave="hc-leave-row">
              <mat-icon class="handle" cdkDragHandle aria-hidden="true">drag_indicator</mat-icon>
              <mat-icon aria-hidden="true" class="hc-hobby-icon" [style.--hc-icon]="p.color">{{
                p.icon
              }}</mat-icon>
              <span class="text"
                >{{ p.title }}
                @if (p.of) {
                  <small>{{ p.of }}</small>
                }
              </span>
              <!-- Con el teclado, en lugar de arrastrar -->
              <button
                mat-icon-button
                [disabled]="i === 0"
                (click)="move(i, i - 1)"
                [attr.aria-label]="t('shortcuts.up', { name: p.title })"
              >
                <mat-icon>arrow_upward</mat-icon>
              </button>
              <button
                mat-icon-button
                (click)="toggle(p)"
                [attr.aria-label]="t('shortcuts.remove', { name: p.title })"
              >
                <mat-icon>close</mat-icon>
              </button>
            </li>
          }
        </ul>
        <mat-form-field class="from" subscriptSizing="dynamic">
          <mat-label>{{ t('shortcuts.from') }}</mat-label>
          <mat-select [value]="from()" (valueChange)="from.set($event)">
            <mat-option value="">{{ t('shortcuts.general') }}</mat-option>
            @for (h of places.hobbies(); track h.key) {
              <mat-option [value]="h.key">{{ h.label }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <div class="offer" role="group" [attr.aria-label]="t('shortcuts.add')">
          @for (p of offer(); track p.route + p.section) {
            @let on = start.pinned(p);
            <button
              type="button"
              [class.on]="on"
              [attr.aria-pressed]="on"
              [disabled]="!on && chosen().length >= max"
              (click)="toggle(p)"
            >
              <mat-icon aria-hidden="true">{{ on ? 'check' : p.icon }}</mat-icon>{{ p.title }}
            </button>
          }
        </div>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-flat-button mat-dialog-close>{{ t('shortcuts.done') }}</button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .count {
      margin-left: 8px;
      font: var(--mat-sys-label-large);
      color: var(--mat-sys-on-surface-variant);
    }
    .chosen {
      display: grid;
      gap: 6px;
      margin: 0 0 16px;
      padding: 0;
      list-style: none;
      &:empty {
        display: none;
      }
    }
    .chosen li {
      display: flex;
      align-items: center;
      gap: 8px;
      padding: 2px 4px 2px 8px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-surface-container-low);
      color: var(--mat-sys-on-surface);
    }
    mat-icon {
      flex: none;
    }
    .handle {
      cursor: grab;
      touch-action: none;
      color: var(--mat-sys-on-surface-variant);
    }
    .text {
      flex: 1;
      min-width: 0;
      overflow-wrap: anywhere;
      small {
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .from {
      width: 100%;
      margin-bottom: 12px;
    }
    .offer {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      button {
        display: inline-flex;
        align-items: center;
        gap: 6px;
        min-height: 40px;
        padding: 0 12px 0 8px;
        border: 1px solid var(--mat-sys-outline-variant);
        border-radius: var(--hc-control-radius);
        background: none;
        color: var(--mat-sys-on-surface);
        font: var(--mat-sys-label-large);
        cursor: pointer;
        &:disabled {
          opacity: 0.5;
          cursor: default;
        }
        &:focus-visible {
          outline: 2px solid var(--mat-sys-primary);
          outline-offset: 2px;
        }
      }
      .on {
        border-color: transparent;
        background: var(--mat-sys-secondary-container);
        color: var(--mat-sys-on-secondary-container);
      }
    }
  `,
})
export class ShortcutsDialog {
  protected readonly start = inject(ShortcutsService);
  protected readonly places = inject(Places);
  protected readonly max = MAX_SHORTCUTS;
  /** De dónde se elige: '' = lo que no es de un hobby. */
  protected readonly from = signal(this.places.hobbies()[0]?.key ?? '');
  protected readonly chosen = computed(() =>
    this.start.shortcuts().map((s) => this.places.resolve(s)),
  );
  protected readonly offer = computed<Place[]>(() => {
    const hobby = this.places.hobbies().find((h) => h.key === this.from());
    return hobby ? this.places.of(hobby) : this.places.general();
  });

  protected toggle(p: ShortcutView): void {
    this.start.toggle({ route: p.route, section: p.section });
  }

  protected drop(e: CdkDragDrop<unknown>): void {
    this.move(e.previousIndex, e.currentIndex);
  }

  protected move(from: number, to: number): void {
    const next = [...this.start.shortcuts()];
    moveItemInArray(next, from, to);
    this.start.save({ shortcuts: next });
  }
}
