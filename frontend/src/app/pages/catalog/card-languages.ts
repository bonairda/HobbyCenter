import { Component, computed, inject, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';
import { LanguageService } from '../../core/i18n/language.service';
import { cardLanguageName } from '../../shared/card-language';

/**
 * En qué idioma están mis copias de una carta (ADR-189): con una sola se elige y ya está; con
 * varias, cuántas hay de cada idioma. Se guarda al tocarlo.
 */
@Component({
  selector: 'hc-card-languages',
  imports: [
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatMenuModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (quantity() <= 1) {
        <mat-form-field subscriptSizing="dynamic">
          <mat-label>{{ t('cardLanguage.label') }}</mat-label>
          <mat-select
            [value]="used()[0]?.code ?? null"
            [disabled]="disabled()"
            (selectionChange)="choose($event.value)"
          >
            <mat-option [value]="null">{{ t('cardLanguage.none') }}</mat-option>
            @for (l of all(); track l.code) {
              <mat-option [value]="l.code">{{ l.name }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
      } @else {
        <span class="label">{{ t('cardLanguage.copies') }}</span>
        <div class="rows">
          @for (l of used(); track l.code) {
            <span class="row">
              {{ l.name }}
              <button
                mat-icon-button
                [disabled]="disabled()"
                (click)="set(l.code, l.count - 1)"
                [attr.aria-label]="t('cardLanguage.less', { name: l.name })"
              >
                <mat-icon>remove</mat-icon>
              </button>
              <strong>{{ l.count }}</strong>
              <button
                mat-icon-button
                [disabled]="disabled()"
                (click)="set(l.code, l.count + 1)"
                [attr.aria-label]="t('cardLanguage.more', { name: l.name })"
              >
                <mat-icon>add</mat-icon>
              </button>
            </span>
          }
          @if (unset() > 0) {
            <span class="unset">{{ t('cardLanguage.unset', { count: unset() }) }}</span>
          }
          @if (rest().length) {
            <button mat-button [matMenuTriggerFor]="add" [disabled]="disabled()">
              <mat-icon>translate</mat-icon>{{ t('cardLanguage.add') }}
            </button>
          }
          <mat-menu #add="matMenu">
            @for (l of rest(); track l.code) {
              <button mat-menu-item (click)="set(l.code, 1)">{{ l.name }}</button>
            }
          </mat-menu>
        </div>
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
      margin: 12px 0 4px;
    }
    .label {
      display: block;
      font: var(--mat-sys-label-large);
      margin-bottom: 6px;
    }
    .rows {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;
    }
    .row {
      display: inline-flex;
      align-items: center;
      padding-left: 12px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-control-radius);
      font: var(--mat-sys-label-large);
    }
    .unset {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class CardLanguages {
  private readonly language = inject(LanguageService);
  readonly quantity = input.required<number>();
  readonly value = input.required<{ [code: string]: number }>();
  readonly options = input.required<string[]>();
  readonly disabled = input(false);
  readonly changed = output<{ [code: string]: number }>();

  protected readonly all = computed(() =>
    this.options().map((code) => ({
      code,
      name: cardLanguageName(code, this.language.current()),
      count: this.value()[code] ?? 0,
    })),
  );
  protected readonly used = computed(() => this.all().filter((l) => l.count > 0));
  protected readonly rest = computed(() => this.all().filter((l) => l.count === 0));
  protected readonly unset = computed(
    () => this.quantity() - this.used().reduce((sum, l) => sum + l.count, 0),
  );

  protected choose(code: string | null): void {
    this.changed.emit(code ? { [code]: 1 } : {});
  }

  protected set(code: string, count: number): void {
    this.changed.emit({ ...this.value(), [code]: count });
  }
}
