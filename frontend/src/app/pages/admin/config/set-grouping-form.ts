import { Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../../api/api';
import { updateContentTypeSetGrouping } from '../../../api/fn/admin-config-controller/update-content-type-set-grouping';
import { AdminContentTypeView } from '../../../api/models/admin-content-type-view';
import { AttributeDef } from '../../../api/models/attribute-def';
import { problemKey } from '../../../core/errors/problem';
import { LanguageService } from '../../../core/i18n/language.service';

type Role = 'key' | 'name' | 'number' | 'rarity' | 'group' | 'cover' | 'price';

const ROLES: Role[] = ['key', 'name', 'number', 'rarity', 'group', 'cover', 'price'];

/**
 * Sets de un tipo de contenido (ADR-116): qué atributos del esquema publicado hacen de set (código
 * y nombre), de número, de rareza y de grupo. Sin código ni nombre, el tipo no tiene sets.
 */
@Component({
  selector: 'hc-set-grouping-form',
  imports: [
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <section class="sets" *transloco="let t">
      <h2>{{ t('admin.setGrouping.title') }}</h2>
      <p class="muted">{{ t('admin.setGrouping.lead') }}</p>
      <div class="fields">
        @for (role of roles; track role) {
          <mat-form-field>
            <mat-label>{{ t('admin.setGrouping.' + role) }}</mat-label>
            <mat-select
              [value]="value()[role] ?? null"
              [disabled]="!canWrite()"
              (selectionChange)="set(role, $event.value)"
            >
              <mat-option [value]="null">{{ t('admin.setGrouping.none') }}</mat-option>
              @for (a of options(role); track a.key) {
                <mat-option [value]="a.key">{{ label(a) }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
        }
        @if (value().cover) {
          <mat-form-field>
            <mat-label>{{ t('admin.setGrouping.coverValue') }}</mat-label>
            <input
              matInput
              [value]="value().coverValue ?? ''"
              [disabled]="!canWrite()"
              (input)="setCoverValue($any($event.target).value)"
            />
          </mat-form-field>
        }
      </div>
      @if (canWrite()) {
        <button mat-stroked-button type="button" [disabled]="!dirty()" (click)="save()">
          {{ t('common.save') }}
        </button>
      }
    </section>
  `,
  styles: `
    .sets {
      margin-top: 24px;
    }
    h2 {
      font: var(--mat-sys-title-medium);
      margin: 0 0 4px;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
      margin: 0 0 12px;
    }
    .fields {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
      gap: 0 12px;
    }
  `,
})
export class SetGroupingForm {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  private readonly language = inject(LanguageService);
  readonly contentType = input.required<AdminContentTypeView>();
  /** Atributos del esquema publicado. */
  readonly attributes = input.required<AttributeDef[]>();
  readonly canWrite = input(false);
  readonly saved = output<AdminContentTypeView>();

  protected readonly roles = ROLES;
  protected readonly value = signal<Partial<Record<Role | 'coverValue', string>>>({});
  protected readonly dirty = signal(false);
  private readonly byType = computed(() => this.attributes().filter((a) => !!a.key));

  constructor() {
    effect(() => {
      this.value.set({ ...(this.contentType().setGrouping ?? {}) });
      this.dirty.set(false);
    });
  }

  /** Rareza y grupo solo pueden ser listas de opciones (se muestran sus etiquetas). */
  protected options(role: Role): AttributeDef[] {
    if (role === 'price') return this.byType().filter((a) => a.type === 'MONEY');
    return role === 'rarity' || role === 'group'
      ? this.byType().filter((a) => a.type === 'ENUM')
      : this.byType().filter(
          (a) => a.type === 'STRING' || a.type === 'ENUM' || a.type === 'INTEGER',
        );
  }

  protected label(a: AttributeDef): string {
    return a.label?.[this.language.current()] || a.label?.['es'] || a.key || '';
  }

  protected set(role: Role, key: string | null): void {
    this.value.update((v) => ({ ...v, [role]: key ?? undefined }));
    this.dirty.set(true);
  }

  /** El valor de la carta que hace de portada, p. ej. la rareza de las SAR (ADR-173). */
  protected setCoverValue(text: string): void {
    this.value.update((v) => ({ ...v, coverValue: text.trim() || undefined }));
    this.dirty.set(true);
  }

  protected async save(): Promise<void> {
    const body: { [key: string]: string } = {};
    for (const [k, v] of Object.entries(this.value())) if (v) body[k] = v;
    try {
      const updated = await this.api.invoke(updateContentTypeSetGrouping, {
        id: this.contentType().id,
        body,
      });
      this.dirty.set(false);
      this.saved.emit(updated);
      this.snack.open(this.transloco.translate('admin.setGrouping.saved'), undefined, {
        duration: 3000,
      });
    } catch (e) {
      this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 });
    }
  }
}
