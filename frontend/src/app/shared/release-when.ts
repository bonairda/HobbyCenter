import { Component, computed, inject, input, output } from '@angular/core';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';
import { LanguageService } from '../core/i18n/language.service';

/** El año más antiguo que sale suelto; lo anterior, junto. */
const OLDEST = 1950;
/** Los últimos tantos días. */
export const RECENT = ['d30', 'd90', 'd365'];

const pad = (n: number) => String(n).padStart(2, '0');
const iso = (d: Date) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;

/** Lo elegido, tal como va en la URL, si se entiende: «d30», «2024», «2024-06» u «old». */
export function validWhen(raw: string | null): string {
  return raw && (raw === 'old' || RECENT.includes(raw) || /^\d{4}(-(0[1-9]|1[0-2]))?$/.test(raw))
    ? raw
    : '';
}

/** Entre qué días, para la API (los dos incluidos). */
export function whenRange(
  when: string,
  today = new Date(),
): { releasedFrom?: string; releasedTo?: string } {
  if (!when) return {};
  if (when === 'old') return { releasedTo: `${OLDEST - 1}-12-31` };
  if (when.startsWith('d')) {
    const from = new Date(today);
    from.setDate(from.getDate() - Number(when.slice(1)));
    return { releasedFrom: iso(from), releasedTo: iso(today) };
  }
  const [year, month] = when.split('-');
  if (!month) return { releasedFrom: `${year}-01-01`, releasedTo: `${year}-12-31` };
  const last = new Date(Number(year), Number(month), 0).getDate();
  return { releasedFrom: `${when}-01`, releasedTo: `${when}-${last}` };
}

/** Cuándo salió (ADR-242): lo último, un año o un mes de ese año. */
@Component({
  selector: 'hc-release-when',
  imports: [MatFormFieldModule, MatSelectModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <mat-form-field subscriptSizing="dynamic">
        <mat-label>{{ t('catalog.when.label') }}</mat-label>
        <mat-select [value]="period()" (selectionChange)="changed.emit($event.value)">
          <mat-option value="">{{ t('catalog.when.always') }}</mat-option>
          @for (r of recent; track r) {
            <mat-option [value]="r">{{ t('catalog.when.' + r) }}</mat-option>
          }
          @for (y of years; track y) {
            <mat-option [value]="y">{{ y }}</mat-option>
          }
          <mat-option value="old">{{ t('catalog.when.old', { year: oldest }) }}</mat-option>
        </mat-select>
      </mat-form-field>
      @if (year(); as y) {
        <mat-form-field subscriptSizing="dynamic">
          <mat-label>{{ t('catalog.when.month') }}</mat-label>
          <mat-select [value]="when()" (selectionChange)="changed.emit($event.value)">
            <mat-option [value]="y">{{ t('catalog.when.wholeYear') }}</mat-option>
            @for (m of months(); track m.value) {
              <mat-option [value]="y + '-' + m.value">{{ m.name }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: flex;
      flex: 0 1 auto;
      gap: 8px;
      min-width: 0;
    }
    mat-form-field {
      flex: 1 1 150px;
      width: 160px;
      min-width: 0;
    }
  `,
})
export class ReleaseWhen {
  private readonly language = inject(LanguageService);
  readonly when = input('');
  readonly changed = output<string>();

  protected readonly recent = RECENT;
  protected readonly oldest = OLDEST;
  /** Desde el que viene: también se busca lo que está por salir. */
  protected readonly years = Array.from({ length: new Date().getFullYear() + 2 - OLDEST }, (_, i) =>
    String(new Date().getFullYear() + 1 - i),
  );
  protected readonly year = computed(() => /^\d{4}/.exec(this.when())?.[0] ?? null);
  protected readonly period = computed(() => this.year() ?? this.when());
  protected readonly months = computed(() => {
    const name = new Intl.DateTimeFormat(this.language.current(), { month: 'long' });
    return Array.from({ length: 12 }, (_, i) => ({
      value: pad(i + 1),
      name: name.format(new Date(2024, i, 1)),
    }));
  });
}
