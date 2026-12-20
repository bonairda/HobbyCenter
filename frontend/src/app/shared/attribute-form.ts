import { Component, computed, inject, input, model } from '@angular/core';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

export type AttributeType =
  | 'STRING'
  | 'TEXT'
  | 'INTEGER'
  | 'DECIMAL'
  | 'BOOLEAN'
  | 'DATE'
  | 'ENUM'
  | 'MULTI_ENUM'
  | 'URL'
  | 'ITEM_REF'
  | 'MONEY';

/** Atributo ya resuelto al idioma actual, listo para pintar. */
export interface FormAttribute {
  key: string;
  label: string;
  type: AttributeType;
  required: boolean;
  options: { value: string; label: string }[];
  groupKey?: string | null;
}

export type AttributeValues = { [key: string]: unknown };

interface Money {
  amount: number;
  currency: string;
}

/**
 * Formulario generado a partir de las definiciones de un schema (ADR-004).
 * Valores con el formato que valida el backend (ver DefaultAttributeValidator).
 */
@Component({
  selector: 'hc-attribute-form',
  imports: [
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatSlideToggleModule,
    TranslocoDirective,
  ],
  template: `
    <div class="form" *transloco="let t">
      @for (group of groups(); track group.name) {
        @if (group.name) {
          <h4 class="group">{{ groupName(group.name) }}</h4>
        }
        @for (attr of group.attributes; track attr.key) {
          @let error = errors()[attr.key];
          @switch (attr.type) {
            @case ('BOOLEAN') {
              <mat-slide-toggle
                class="toggle"
                [checked]="values()[attr.key] === true"
                (change)="set(attr.key, $event.checked)"
              >
                {{ attr.label }}
              </mat-slide-toggle>
            }
            @case ('ENUM') {
              <mat-form-field>
                <mat-label>{{ attr.label }}</mat-label>
                @if (!attr.options.length) {
                  <!-- Lista abierta: se escribe el valor (ADR-139) -->
                  <input
                    matInput
                    [value]="values()[attr.key] ?? ''"
                    (input)="set(attr.key, $any($event.target).value.trim() || null)"
                    [required]="attr.required"
                  />
                } @else {
                  <mat-select
                    [value]="values()[attr.key]"
                    (selectionChange)="set(attr.key, $event.value)"
                    [required]="attr.required"
                  >
                    @if (!attr.required) {
                      <mat-option [value]="null">—</mat-option>
                    }
                    @for (o of attr.options; track o.value) {
                      <mat-option [value]="o.value">{{ o.label }}</mat-option>
                    }
                  </mat-select>
                }
                @if (error) {
                  <mat-hint class="error">{{ t('attributeErrors.' + error) }}</mat-hint>
                }
              </mat-form-field>
            }
            @case ('MULTI_ENUM') {
              <mat-form-field>
                <mat-label>{{ attr.label }}</mat-label>
                @if (!attr.options.length) {
                  <input
                    matInput
                    [value]="asList(values()[attr.key]).join(', ')"
                    (change)="set(attr.key, splitList($any($event.target).value))"
                    [required]="attr.required"
                  />
                } @else {
                  <mat-select
                    multiple
                    [value]="values()[attr.key] ?? []"
                    (selectionChange)="set(attr.key, $event.value)"
                    [required]="attr.required"
                  >
                    @for (o of attr.options; track o.value) {
                      <mat-option [value]="o.value">{{ o.label }}</mat-option>
                    }
                  </mat-select>
                }
                @if (error) {
                  <mat-hint class="error">{{ t('attributeErrors.' + error) }}</mat-hint>
                } @else if (!attr.options.length) {
                  <mat-hint>{{ t('attributeForm.commaSeparated') }}</mat-hint>
                }
              </mat-form-field>
            }
            @case ('MONEY') {
              @let money = asMoney(values()[attr.key]);
              <div class="money">
                <mat-form-field>
                  <mat-label>{{ attr.label }}</mat-label>
                  <input
                    matInput
                    type="number"
                    step="0.01"
                    [value]="money ? money.amount / 100 : ''"
                    (input)="
                      setMoney(attr.key, $any($event.target).value, money?.currency ?? 'EUR')
                    "
                    [required]="attr.required"
                  />
                  @if (error) {
                    <mat-hint class="error">{{ t('attributeErrors.' + error) }}</mat-hint>
                  }
                </mat-form-field>
                <mat-form-field class="currency">
                  <mat-label>{{ t('attributeForm.currency') }}</mat-label>
                  <input
                    matInput
                    maxlength="3"
                    [value]="money?.currency ?? 'EUR'"
                    (input)="
                      setMoney(
                        attr.key,
                        money ? money.amount / 100 : '',
                        $any($event.target).value.toUpperCase()
                      )
                    "
                  />
                </mat-form-field>
              </div>
            }
            @default {
              <mat-form-field>
                <mat-label>{{ attr.label }}</mat-label>
                @if (attr.type === 'TEXT') {
                  <textarea
                    matInput
                    rows="3"
                    [value]="values()[attr.key] ?? ''"
                    (input)="set(attr.key, $any($event.target).value)"
                    [required]="attr.required"
                  ></textarea>
                } @else {
                  <input
                    matInput
                    [type]="inputType(attr.type)"
                    [step]="attr.type === 'DECIMAL' ? 'any' : '1'"
                    [value]="values()[attr.key] ?? ''"
                    (input)="setTyped(attr, $any($event.target).value)"
                    [required]="attr.required"
                  />
                }
                @if (error) {
                  <mat-hint class="error">{{ t('attributeErrors.' + error) }}</mat-hint>
                }
              </mat-form-field>
            }
          }
        }
      }
    </div>
  `,
  styles: `
    .form {
      display: flex;
      flex-direction: column;
    }
    .group {
      font: var(--mat-sys-title-small);
      margin: 12px 0 4px;
    }
    .toggle {
      margin: 8px 0 16px;
    }
    .money {
      display: flex;
      gap: 8px;
      mat-form-field:first-child {
        flex: 1;
      }
    }
    .currency {
      width: 96px;
    }
    .error {
      color: var(--mat-sys-error);
    }
  `,
})
export class AttributeForm {
  private readonly transloco = inject(TranslocoService);
  readonly attributes = input.required<FormAttribute[]>();
  /** Código de error por atributo (AttributeValidator del backend). */
  readonly errors = input<{ [key: string]: string }>({});
  readonly values = model<AttributeValues>({});

  protected readonly groups = computed(() => {
    const groups: { name: string; attributes: FormAttribute[] }[] = [];
    for (const attr of this.attributes()) {
      const name = attr.groupKey ?? '';
      let group = groups.find((g) => g.name === name);
      if (!group) {
        group = { name, attributes: [] };
        groups.push(group);
      }
      group.attributes.push(attr);
    }
    return groups;
  });

  /** Los grupos de fábrica tienen su texto; los que escribe el equipo salen tal cual. */
  protected groupName(code: string): string {
    const key = 'attributeForm.groups.' + code;
    const text = this.transloco.translate(key);
    return text === key ? code : text;
  }

  protected inputType(type: AttributeType): string {
    switch (type) {
      case 'INTEGER':
      case 'DECIMAL':
        return 'number';
      case 'DATE':
        return 'date';
      case 'URL':
        return 'url';
      default:
        return 'text';
    }
  }

  protected asList(value: unknown): string[] {
    return Array.isArray(value) ? value.map(String) : [];
  }

  /** «Pikachu, Zekrom» → ['Pikachu', 'Zekrom'] (sin repetidos ni vacíos). */
  protected splitList(text: string): string[] {
    return [
      ...new Set(
        text
          .split(',')
          .map((v) => v.trim())
          .filter((v) => v),
      ),
    ];
  }

  protected asMoney(value: unknown): Money | null {
    return value && typeof value === 'object' ? (value as Money) : null;
  }

  set(key: string, value: unknown): void {
    const next = { ...this.values() };
    if (value === null || value === '' || (Array.isArray(value) && value.length === 0)) {
      delete next[key];
    } else {
      next[key] = value;
    }
    this.values.set(next);
  }

  setTyped(attr: FormAttribute, raw: string): void {
    if (raw === '') {
      this.set(attr.key, null);
    } else if (attr.type === 'INTEGER' || attr.type === 'DECIMAL') {
      this.set(attr.key, Number(raw));
    } else {
      this.set(attr.key, raw);
    }
  }

  setMoney(key: string, amount: string | number, currency: string): void {
    if (amount === '' || amount === null) {
      this.set(key, null);
      return;
    }
    this.set(key, { amount: Math.round(Number(amount) * 100), currency });
  }
}
