import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { CdkDragDrop, DragDropModule, moveItemInArray } from '@angular/cdk/drag-drop';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../../api/api';
import { createDraftSchema } from '../../../api/fn/admin-config-controller/create-draft-schema';
import { discardDraftSchema } from '../../../api/fn/admin-config-controller/discard-draft-schema';
import { getContentType } from '../../../api/fn/admin-config-controller/get-content-type';
import { listSchemas } from '../../../api/fn/admin-config-controller/list-schemas';
import { publishSchema } from '../../../api/fn/admin-config-controller/publish-schema';
import { updateDraftSchema } from '../../../api/fn/admin-config-controller/update-draft-schema';
import { validateSchemaValues } from '../../../api/fn/admin-config-controller/validate-schema-values';
import { AdminContentTypeView } from '../../../api/models/admin-content-type-view';
import { AttributeDef } from '../../../api/models/attribute-def';
import { SchemaView } from '../../../api/models/schema-view';
import { AuthService } from '../../../core/auth/auth.service';
import { LanguageService } from '../../../core/i18n/language.service';
import { NavigationService } from '../../../core/navigation/navigation.service';
import { problemCode } from '../../../core/errors/problem';
import {
  AttributeForm,
  AttributeType,
  AttributeValues,
  FormAttribute,
} from '../../../shared/attribute-form';
import { I18nInput, I18nText, i18nText } from '../../../shared/i18n-input';
import { SetGroupingForm } from './set-grouping-form';
import { Dialogs } from '../../../shared/dialogs';
import { Loading } from '../../../shared/loading';

/** Atributo editable (copia local del borrador). */
interface EditableAttribute {
  key: string;
  label: I18nText;
  type: AttributeType;
  required: boolean;
  searchable: boolean;
  filterable: boolean;
  groupKey: string;
  options: { value: string; label: I18nText }[];
  rules: {
    minLength?: number | null;
    maxLength?: number | null;
    min?: number | null;
    max?: number | null;
    pattern?: string | null;
    maxItems?: number | null;
  };
}

const TYPES: AttributeType[] = [
  'STRING',
  'TEXT',
  'INTEGER',
  'DECIMAL',
  'BOOLEAN',
  'DATE',
  'ENUM',
  'MULTI_ENUM',
  'URL',
  'ITEM_REF',
  'MONEY',
];

/**
 * Editor de schema (Documentacion/06 · pantalla 5): lista ordenable de atributos,
 * panel de propiedades, vista previa en vivo del formulario y publicación.
 */
@Component({
  selector: 'hc-schema-editor',
  imports: [
    Loading,
    FormsModule,
    RouterLink,
    DragDropModule,
    MatButtonModule,
    MatCardModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
    I18nInput,
    AttributeForm,
    SetGroupingForm,
  ],
  templateUrl: './schema-editor.html',
  styleUrls: ['./admin-config.scss', './schema-editor.scss'],
})
export class SchemaEditor implements OnInit {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly navigation = inject(NavigationService);
  protected readonly language = inject(LanguageService);
  protected readonly canWrite = inject(AuthService).hasPermission('config.write');
  private readonly dialogs = inject(Dialogs);

  readonly id = input.required<string>();

  protected readonly types = TYPES;
  protected readonly contentType = signal<AdminContentTypeView | null>(null);
  protected readonly schemas = signal<SchemaView[]>([]);
  /** Atributos del esquema publicado (para elegir los de sets, ADR-116); null si no hay. */
  protected readonly publishedAttributes = computed(
    () => this.schemas().find((s) => s.status === 'PUBLISHED')?.attributes ?? null,
  );
  protected readonly selected = signal<SchemaView | null>(null);
  protected readonly attributes = signal<EditableAttribute[]>([]);
  protected readonly selectedIndex = signal<number | null>(null);
  protected readonly dirty = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly previewValues = signal<AttributeValues>({});
  protected readonly previewErrors = signal<{ [key: string]: string }>({});
  protected readonly previewValid = signal<boolean | null>(null);

  protected readonly editable = computed(
    () => this.canWrite && this.selected()?.status === 'DRAFT',
  );
  protected readonly hasDraft = computed(() => this.schemas().some((s) => s.status === 'DRAFT'));
  protected readonly current = computed(() => {
    const i = this.selectedIndex();
    return i === null ? null : (this.attributes()[i] ?? null);
  });

  /** Atributos resueltos al idioma actual para la vista previa. */
  protected readonly preview = computed<FormAttribute[]>(() => {
    const lang = this.language.current();
    return this.attributes().map((a) => ({
      key: a.key,
      label: i18nText(a.label, lang) || a.key,
      type: a.type,
      required: a.required,
      groupKey: a.groupKey || null,
      options: a.options.map((o) => ({
        value: o.value,
        label: i18nText(o.label, lang) || o.value,
      })),
    }));
  });

  async ngOnInit(): Promise<void> {
    this.contentType.set(await this.api.invoke(getContentType, { id: this.id() }));
    await this.loadSchemas();
  }

  protected label(texts: I18nText | undefined): string {
    return i18nText(texts, this.language.current());
  }

  private async loadSchemas(selectId?: string): Promise<void> {
    const schemas = await this.api.invoke(listSchemas, { id: this.id() });
    this.schemas.set(schemas);
    const target =
      schemas.find((s) => s.id === selectId) ??
      schemas.find((s) => s.status === 'DRAFT') ??
      schemas.find((s) => s.status === 'PUBLISHED') ??
      schemas[0] ??
      null;
    this.select(target);
  }

  select(schema: SchemaView | null): void {
    this.selected.set(schema);
    this.attributes.set((schema?.attributes ?? []).map(toEditable));
    this.selectedIndex.set(this.attributes().length ? 0 : null);
    this.dirty.set(false);
    this.previewValues.set({});
    this.previewErrors.set({});
    this.previewValid.set(null);
  }

  // --- Edición de atributos ------------------------------------------------------------

  /** Notifica un cambio hecho por ngModel en el atributo actual. */
  touch(): void {
    this.attributes.set([...this.attributes()]);
    this.dirty.set(true);
  }

  addAttribute(): void {
    const n = this.attributes().length + 1;
    this.attributes.set([
      ...this.attributes(),
      {
        key: `attribute${n}`,
        label: { es: `Atributo ${n}` },
        type: 'STRING',
        required: false,
        searchable: false,
        filterable: false,
        groupKey: '',
        options: [],
        rules: {},
      },
    ]);
    this.selectedIndex.set(this.attributes().length - 1);
    this.dirty.set(true);
  }

  removeAttribute(index: number): void {
    const next = this.attributes().filter((_, i) => i !== index);
    this.attributes.set(next);
    this.selectedIndex.set(next.length ? Math.min(index, next.length - 1) : null);
    this.dirty.set(true);
  }

  drop(event: CdkDragDrop<EditableAttribute[]>): void {
    const next = [...this.attributes()];
    moveItemInArray(next, event.previousIndex, event.currentIndex);
    this.attributes.set(next);
    this.selectedIndex.set(event.currentIndex);
    this.dirty.set(true);
  }

  addOption(attr: EditableAttribute): void {
    attr.options = [...attr.options, { value: '', label: {} }];
    this.touch();
  }

  removeOption(attr: EditableAttribute, index: number): void {
    attr.options = attr.options.filter((_, i) => i !== index);
    this.touch();
  }

  hasOptions(type: AttributeType): boolean {
    return type === 'ENUM' || type === 'MULTI_ENUM';
  }

  hasLength(type: AttributeType): boolean {
    return type === 'STRING' || type === 'TEXT' || type === 'URL';
  }

  hasRange(type: AttributeType): boolean {
    return type === 'INTEGER' || type === 'DECIMAL' || type === 'MONEY';
  }

  // --- Acciones ----------------------------------------------------------------------------

  async newDraft(): Promise<void> {
    await this.run(async () => {
      const draft = await this.api.invoke(createDraftSchema, { id: this.id() });
      await this.loadSchemas(draft.id);
    });
  }

  async save(): Promise<boolean> {
    const schema = this.selected();
    if (!schema) return false;
    return this.run(async () => {
      const saved = await this.api.invoke(updateDraftSchema, {
        id: schema.id,
        body: { attributes: this.attributes().map(toDef) },
      });
      const index = this.selectedIndex();
      this.selected.set(saved);
      this.schemas.set(this.schemas().map((s) => (s.id === saved.id ? saved : s)));
      this.attributes.set(saved.attributes.map(toEditable));
      this.selectedIndex.set(index);
      this.dirty.set(false);
    });
  }

  async publish(): Promise<void> {
    if (this.dirty() && !(await this.save())) return;
    const schema = this.selected()!;
    if (
      !(await this.dialogs.confirm(
        this.i18n.translate('admin.schema.confirmPublish', { version: schema.version }),
      ))
    )
      return;
    await this.run(async () => {
      const published = await this.api.invoke(publishSchema, { id: schema.id });
      await this.loadSchemas(published.id);
      this.contentType.set(await this.api.invoke(getContentType, { id: this.id() }));
      void this.navigation.reload();
    });
  }

  async discard(): Promise<void> {
    if (
      !(await this.dialogs.confirm(this.i18n.translate('admin.schema.confirmDiscard'), {
        danger: true,
      }))
    )
      return;
    await this.run(async () => {
      await this.api.invoke(discardDraftSchema, { id: this.selected()!.id });
      await this.loadSchemas();
    });
  }

  /** Valida los valores de la vista previa contra la versión guardada (backend). */
  async validatePreview(): Promise<void> {
    if (this.editable() && this.dirty() && !(await this.save())) return;
    const res = await this.api.invoke(validateSchemaValues, {
      id: this.selected()!.id,
      body: { values: this.previewValues() },
    });
    const errors: { [key: string]: string } = {};
    res.errors.forEach((e) => (errors[e.key ?? ''] = e.code ?? 'INVALID_TYPE'));
    this.previewErrors.set(errors);
    this.previewValid.set(res.valid);
  }

  private async run(action: () => Promise<void>): Promise<boolean> {
    this.error.set(null);
    try {
      await action();
      this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2000 });
      return true;
    } catch (e) {
      this.error.set(problemCode(e));
      const detail = (e as { error?: { detail?: string } })?.error?.detail;
      if (detail) this.snack.open(detail, undefined, { duration: 6000 });
      return false;
    }
  }
}

function toEditable(def: AttributeDef): EditableAttribute {
  return {
    key: def.key ?? '',
    label: { ...(def.label ?? {}) },
    type: (def.type ?? 'STRING') as AttributeType,
    required: !!def.required,
    searchable: !!def.searchable,
    filterable: !!def.filterable,
    groupKey: def.groupKey ?? '',
    options: (def.options ?? []).map((o) => ({
      value: o.value ?? '',
      label: { ...(o.label ?? {}) },
    })),
    rules: { ...(def.rules ?? {}) },
  };
}

function toDef(a: EditableAttribute): AttributeDef {
  const clean = (n: number | null | undefined) =>
    n === null || n === undefined || `${n}` === '' ? undefined : n;
  return {
    key: a.key.trim(),
    label: a.label,
    type: a.type,
    required: a.required,
    searchable: a.searchable,
    filterable: a.filterable,
    groupKey: a.groupKey.trim() || undefined,
    sortOrder: 0,
    options: a.options,
    rules: {
      minLength: clean(a.rules.minLength),
      maxLength: clean(a.rules.maxLength),
      min: clean(a.rules.min),
      max: clean(a.rules.max),
      maxItems: clean(a.rules.maxItems),
      pattern: a.rules.pattern?.trim() || undefined,
    },
  };
}
