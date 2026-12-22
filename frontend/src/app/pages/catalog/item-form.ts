import { BackService } from '../../core/navigation/back.service';
import { BackLink } from '../../shared/back-link';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { DropImages } from '../../shared/drop-images';
import { NativePhoto } from '../../shared/native-photo';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { autocompleteItems } from '../../api/fn/items-controller/autocomplete-items';
import { suggestItemAttributes } from '../../api/fn/item-scan-controller/suggest-item-attributes';
import { createPublishedItem } from '../../api/fn/admin-items-controller/create-published-item';
import { getActiveHobby } from '../../api/fn/public-config-controller/get-active-hobby';
import { getItem } from '../../api/fn/items-controller/get-item';
import { getPublishedSchema } from '../../api/fn/public-config-controller/get-published-schema';
import { listHobbyCategories } from '../../api/fn/public-config-controller/list-hobby-categories';
import { listHobbyTags } from '../../api/fn/public-config-controller/list-hobby-tags';
import { proposeItem } from '../../api/fn/items-controller/propose-item';
import { updateItem } from '../../api/fn/items-controller/update-item';
import { uploadFile } from '../../api/fn/files-controller/upload-file';
import { AttributeView } from '../../api/models/attribute-view';
import { CategoryView } from '../../api/models/category-view';
import { HobbyDetailView } from '../../api/models/hobby-detail-view';
import { ItemDetailView } from '../../api/models/item-detail-view';
import { TagView } from '../../api/models/tag-view';
import { AuthService } from '../../core/auth/auth.service';
import { AiStatus } from '../../core/ai/ai-status';
import { ItemSuggestionView } from '../../api/models/item-suggestion-view';
import { LanguageService } from '../../core/i18n/language.service';
import { problemKey } from '../../core/errors/problem';
import {
  AttributeForm,
  AttributeType,
  AttributeValues,
  FormAttribute,
} from '../../shared/attribute-form';
import { I18nInput, I18nText } from '../../shared/i18n-input';

/** Las mismas que admite el servidor, sin contar la portada. */
const MAX_IMAGES = 20;

interface Image {
  fileId: string;
  url: string;
}

/**
 * Proponer un item (/h/:hobby/items/new) o editarlo (/h/:hobby/items/:id/edit). Los
 * atributos se pintan con hc-attribute-form a partir del schema publicado del tipo.
 */
@Component({
  selector: 'hc-item-form',
  imports: [
    BackLink,
    NativePhoto,
    DropImages,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatProgressBarModule,
    TranslocoDirective,
    AttributeForm,
    I18nInput,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ id() ? t('itemForm.editTitle') : t('itemForm.newTitle') }}</h1>
      @if (!id() && !canWrite()) {
        <p class="lead">{{ t('itemForm.proposeHelp') }}</p>
      }
      @if (hobbyDetail(); as d) {
        <form class="form" (submit)="$event.preventDefault(); save()">
          @if (!id()) {
            <mat-form-field>
              <mat-label>{{ t('itemForm.type') }}</mat-label>
              <mat-select
                [value]="typeCode()"
                (selectionChange)="selectType($event.value)"
                required
              >
                @for (ct of d.contentTypes; track ct.code) {
                  <mat-option [value]="ct.code">{{ ct.name }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          }

          @if (typeCode()) {
            <mat-form-field>
              <mat-label>{{ t('itemForm.title') }}</mat-label>
              <input
                matInput
                required
                maxlength="300"
                [value]="title()"
                (input)="title.set($any($event.target).value)"
              />
              <mat-hint>{{ t('itemForm.titleHint') }}</mat-hint>
            </mat-form-field>
            @if (!id()) {
              @if (similar().length) {
                <div class="similar" role="status">
                  <mat-icon>content_copy</mat-icon>
                  <div>
                    <strong>{{ t('itemForm.similar') }}</strong>
                    <ul>
                      @for (s of similar(); track s.id) {
                        <li>
                          <a [routerLink]="['/h', hobby(), 'items', s.id]" target="_blank">{{
                            s.title
                          }}</a>
                          @if (s.detail) {
                            <small>{{ s.detail }}</small>
                          }
                        </li>
                      }
                    </ul>
                  </div>
                </div>
              }
              @if (ai.available('AUTOCOMPLETE')) {
                <div class="ai">
                  @if (ai.allowed()) {
                    <button
                      mat-stroked-button
                      type="button"
                      (click)="fillWithAi()"
                      [disabled]="!title().trim() || aiBusy()"
                    >
                      <mat-icon>auto_awesome</mat-icon>{{ t('itemForm.ai.fill') }}
                    </button>
                    <small>{{ t('itemForm.ai.hint') }}</small>
                  } @else {
                    <a mat-button routerLink="/upgrade" [queryParams]="{ feature: 'ai.assist' }">
                      <mat-icon>auto_awesome</mat-icon>{{ t('itemForm.ai.premium') }}
                    </a>
                  }
                </div>
                @if (aiBusy()) {
                  <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
                }
                @if (aiFilled() !== null) {
                  <p class="notice ai-notice">
                    {{ t('itemForm.ai.review', { count: aiFilled() }) }}
                  </p>
                }
              }
            }
            <hc-i18n-input
              [label]="t('itemForm.localizedTitle')"
              [required]="false"
              [(value)]="titleI18n"
            />

            <mat-form-field>
              <mat-label>{{ t('itemForm.description') }}</mat-label>
              <textarea
                matInput
                rows="4"
                maxlength="10000"
                [value]="description()"
                (input)="description.set($any($event.target).value)"
              ></textarea>
            </mat-form-field>
            <hc-i18n-input
              [label]="t('itemForm.localizedDescription')"
              [required]="false"
              [multiline]="true"
              [(value)]="descriptionI18n"
            />

            <mat-form-field>
              <mat-label>{{ t('itemForm.releaseDate') }}</mat-label>
              <input
                matInput
                type="date"
                [value]="releaseDate()"
                (input)="releaseDate.set($any($event.target).value)"
              />
            </mat-form-field>

            @if (categories().length) {
              <mat-form-field>
                <mat-label>{{ t('itemForm.categories') }}</mat-label>
                <mat-select
                  multiple
                  [value]="categoryIds()"
                  (selectionChange)="categoryIds.set($event.value)"
                >
                  @for (c of categories(); track c.id) {
                    <mat-option [value]="c.id">{{ c.parentId ? '— ' : '' }}{{ c.name }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
            }
            @if (tags().length) {
              <mat-form-field>
                <mat-label>{{ t('itemForm.tags') }}</mat-label>
                <mat-select
                  multiple
                  [value]="tagSlugs()"
                  (selectionChange)="tagSlugs.set($event.value)"
                >
                  @for (tag of tags(); track tag.slug) {
                    <mat-option [value]="tag.slug">{{ tag.name || tag.slug }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
            }

            <h2>{{ t('itemForm.images') }}</h2>
            <div
              class="images"
              [hcDropImages]="!uploading()"
              [dropLabel]="t('itemForm.dropHere')"
              (dropped)="addImages($event, !cover())"
              (refused)="say('errors.unsupported-file-type')"
            >
              <div class="cover">
                @if (cover(); as c) {
                  <img [src]="c.url" alt="" />
                  <button
                    mat-icon-button
                    type="button"
                    class="remove"
                    (click)="cover.set(null)"
                    [attr.aria-label]="t('common.delete')"
                  >
                    <mat-icon>close</mat-icon>
                  </button>
                } @else {
                  <label class="upload">
                    <mat-icon>add_photo_alternate</mat-icon>
                    <span>{{ t('itemForm.cover') }}</span>
                    <input
                      type="file"
                      hcNativePhoto
                      accept="image/jpeg,image/png,image/gif,image/webp"
                      (change)="upload($event, true)"
                      hidden
                    />
                  </label>
                }
              </div>
              @for (img of gallery(); track img.fileId) {
                <div class="thumb">
                  <img [src]="img.url" alt="" />
                  <button
                    mat-icon-button
                    type="button"
                    class="remove"
                    (click)="removeImage(img.fileId)"
                    [attr.aria-label]="t('common.delete')"
                  >
                    <mat-icon>close</mat-icon>
                  </button>
                </div>
              }
              <label class="upload thumb">
                <mat-icon>add</mat-icon>
                <input
                  type="file"
                  multiple
                  hcNativePhoto
                  accept="image/jpeg,image/png,image/gif,image/webp"
                  (change)="upload($event, false)"
                  hidden
                />
              </label>
            </div>
            @if (uploading()) {
              <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
            }
            <p class="hint">{{ t('itemForm.imagesHint') }} {{ t('itemForm.dropHint') }}</p>

            @if (formAttributes().length) {
              <h2>{{ t('item.attributes') }}</h2>
              <hc-attribute-form
                [attributes]="formAttributes()"
                [errors]="attributeErrors()"
                [(values)]="attributes"
              />
            }

            @if (!id() && canWrite()) {
              <mat-checkbox [checked]="publishNow()" (change)="publishNow.set($event.checked)">
                {{ t('itemForm.publishNow') }}
              </mat-checkbox>
            }

            @if (error()) {
              <p class="notice error">{{ t(error()!) }}</p>
            }
            <div class="save-bar">
              <button
                mat-flat-button
                type="submit"
                [disabled]="saving() || uploading() || !title().trim()"
              >
                {{
                  id()
                    ? t('common.save')
                    : canWrite() && publishNow()
                      ? t('itemForm.create')
                      : t('itemForm.submit')
                }}
              </button>
              <a
                mat-button
                [hcBack]="id() ? ['/h', hobby(), 'items', id()] : ['/h', hobby(), 'catalog']"
                >{{ t('common.cancel') }}</a
              >
            </div>
          }
        </form>
      }
    </ng-container>
  `,
  styles: `
    .similar {
      display: flex;
      gap: 8px;
      padding: 8px 12px;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
      ul {
        margin: 4px 0 0;
        padding-left: 18px;
      }
      a {
        color: inherit;
      }
    }
    .ai {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 4px 12px;
      small {
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .ai-notice {
      color: var(--mat-sys-on-surface-variant);
    }
    .lead {
      color: var(--mat-sys-on-surface-variant);
      margin: -8px 0 16px;
    }
    .form {
      display: flex;
      flex-direction: column;
      max-width: 640px;
    }
    h2 {
      font: var(--mat-sys-title-medium);
      margin: 16px 0 8px;
    }
    .images {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      align-items: flex-end;
    }
    .cover,
    .thumb {
      position: relative;
      border-radius: var(--hc-radius-sm);
      overflow: hidden;
      background: var(--mat-sys-surface-container);
    }
    .cover {
      width: 120px;
      height: 160px;
    }
    .thumb {
      width: 80px;
      height: 80px;
    }
    .cover img,
    .thumb img {
      width: 100%;
      height: 100%;
      object-fit: contain;
    }
    .remove {
      position: absolute;
      top: 0;
      right: 0;
      background: color-mix(in srgb, var(--mat-sys-surface) 80%, transparent);
    }
    .upload {
      width: 100%;
      height: 100%;
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      gap: 4px;
      cursor: pointer;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-label-medium);
      border: 1px dashed var(--mat-sys-outline);
      border-radius: var(--hc-radius-sm);
      box-sizing: border-box;
    }
    .hint {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .notice.error {
      background: var(--mat-sys-error-container);
      color: var(--mat-sys-on-error-container);
    }
    .buttons {
      display: flex;
      gap: 8px;
      margin-top: 16px;
    }
  `,
})
export class ItemForm {
  private readonly back = inject(BackService);
  private readonly api = inject(Api);
  private readonly sections = inject(HobbySections);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  private readonly language = inject(LanguageService);
  private readonly auth = inject(AuthService);

  readonly hobby = input.required<string>();
  /** Item a editar; sin él, alta nueva. */
  readonly id = input<string | undefined>();
  /** `?title=`: título propuesto (p. ej. desde la importación de la colección). */
  readonly suggestedTitle = input<string | undefined>(undefined, { alias: 'title' });
  /** Tipo preseleccionado (?type=GAME). */
  readonly type = input<string | undefined>();

  protected readonly canWrite = computed(() => this.auth.hasPermission('content.item.write'));
  protected readonly hobbyDetail = signal<HobbyDetailView | null>(null);
  protected readonly categories = signal<CategoryView[]>([]);
  protected readonly tags = signal<TagView[]>([]);
  protected readonly schema = signal<AttributeView[]>([]);
  /** Al proponer en un hobby que se divide (ADR-124), el juego ya está elegido: no se pregunta. */
  private readonly fixedSection = computed(() =>
    this.id() ? null : this.sections.current(this.hobby()),
  );
  protected readonly formAttributes = computed<FormAttribute[]>(() =>
    this.schema()
      .filter((a) => a.key !== this.fixedSection()?.attribute)
      .map((a) => ({
        key: a.key,
        label: a.label,
        type: a.type as AttributeType,
        required: a.required,
        options: a.options,
        groupKey: a.groupKey,
      })),
  );

  protected readonly typeCode = signal<string | null>(null);
  protected readonly title = signal('');
  protected readonly titleI18n = signal<I18nText>({});
  protected readonly description = signal('');
  protected readonly descriptionI18n = signal<I18nText>({});
  protected readonly releaseDate = signal('');
  protected readonly categoryIds = signal<string[]>([]);
  protected readonly tagSlugs = signal<string[]>([]);
  protected readonly cover = signal<Image | null>(null);
  protected readonly gallery = signal<Image[]>([]);
  protected readonly attributes = signal<AttributeValues>({});
  protected readonly attributeErrors = signal<{ [key: string]: string }>({});
  protected readonly publishNow = signal(true);
  protected readonly ai = inject(AiStatus);
  /** Items publicados con un título parecido (posibles duplicados al proponer). */
  protected readonly similar = signal<ItemSuggestionView[]>([]);
  protected readonly aiBusy = signal(false);
  /** Campos rellenados con IA en la última sugerencia (null = no se ha usado). */
  protected readonly aiFilled = signal<number | null>(null);
  private similarTimer: ReturnType<typeof setTimeout> | null = null;

  protected readonly saving = signal(false);
  protected readonly uploading = signal(false);
  protected readonly error = signal<string | null>(null);
  private version: number | null = null;

  constructor() {
    effect(() => {
      const suggested = this.suggestedTitle();
      untracked(() => {
        if (suggested && !this.id() && !this.title()) this.title.set(suggested.slice(0, 300));
      });
    });
    // Posibles duplicados mientras se escribe el título de una propuesta
    effect(() => {
      const q = this.title().trim();
      const hobby = this.hobby();
      untracked(() => {
        if (this.id()) return;
        if (this.similarTimer) clearTimeout(this.similarTimer);
        if (q.length < 3) {
          this.similar.set([]);
          return;
        }
        this.similarTimer = setTimeout(() => {
          this.api
            .invoke(autocompleteItems, {
              q,
              hobby,
              section: this.sections.current(hobby)?.code,
              limit: 5,
            })
            .then((list) => this.similar.set(list))
            .catch(() => this.similar.set([]));
        }, 400);
      });
    });
    effect(() => {
      const slug = this.hobby();
      const id = this.id();
      this.language.current();
      untracked(() => this.load(slug, id));
    });
  }

  private async load(slug: string, id: string | undefined): Promise<void> {
    try {
      const [detail, categories, tags] = await Promise.all([
        this.api.invoke(getActiveHobby, { slug }),
        this.api.invoke(listHobbyCategories, { slug }),
        this.api.invoke(listHobbyTags, { slug }),
      ]);
      this.hobbyDetail.set(detail);
      this.categories.set(categories);
      this.tags.set(tags);
      if (id) {
        this.fill(await this.api.invoke(getItem, { id }));
      } else {
        const preselected =
          this.type() ??
          this.fixedSection()?.contentType ??
          (detail.contentTypes.length === 1 ? detail.contentTypes[0].code : null);
        if (preselected) this.selectType(preselected);
      }
    } catch (e) {
      this.error.set(problemKey(e));
    }
  }

  private fill(item: ItemDetailView): void {
    this.version = item.version;
    this.title.set(item.originalTitle);
    this.titleI18n.set(item.titleI18n);
    this.description.set(item.description ?? '');
    this.descriptionI18n.set(item.descriptionI18n ?? {});
    this.releaseDate.set(item.releaseDate ?? '');
    this.categoryIds.set(item.categories.map((c) => c.id));
    this.tagSlugs.set(item.tags.map((t) => t.slug));
    this.cover.set(
      item.coverFileId && item.coverUrl ? { fileId: item.coverFileId, url: item.coverUrl } : null,
    );
    this.gallery.set(item.images.map((i) => ({ fileId: i.fileId, url: i.url })));
    this.attributes.set({ ...item.attributes });
    this.selectType(item.contentType);
  }

  protected selectType(code: string): void {
    this.typeCode.set(code);
    this.attributeErrors.set({});
    this.api
      .invoke(getPublishedSchema, { slug: this.hobby(), code })
      .then((s) => {
        this.schema.set(s.attributes);
        // Al cambiar de tipo solo se conservan los atributos que existen en el nuevo schema
        const keys = new Set(s.attributes.map((a) => a.key));
        this.attributes.update((v) =>
          Object.fromEntries(Object.entries(v).filter(([k]) => keys.has(k))),
        );
      })
      .catch((e) => this.error.set(problemKey(e)));
  }

  protected upload(event: Event, asCover: boolean): void {
    const inputEl = event.target as HTMLInputElement;
    const files = [...(inputEl.files ?? [])];
    inputEl.value = '';
    void this.addImages(files, asCover);
  }

  /**
   * Sube las imágenes de una en una. La primera es la portada si se pide o, al soltarlas
   * (ADR-156), si todavía no hay.
   */
  protected async addImages(files: File[], asCover: boolean): Promise<void> {
    if (!files.length || this.uploading()) return;
    this.uploading.set(true);
    try {
      for (const file of files) {
        if (!asCover && this.gallery().length >= MAX_IMAGES) {
          this.say('itemForm.tooManyImages');
          break;
        }
        const f = await this.api.invoke(uploadFile, { purpose: 'ITEM_IMAGE', body: { file } });
        const image = { fileId: f.id, url: f.url };
        if (asCover) this.cover.set(image);
        else this.gallery.update((g) => [...g, image]);
        asCover = false;
      }
    } catch (e) {
      this.say(problemKey(e));
    } finally {
      this.uploading.set(false);
    }
  }

  protected say(key: string): void {
    this.snack.open(this.transloco.translate(key), undefined, { duration: 5000 });
  }

  protected removeImage(fileId: string): void {
    this.gallery.update((g) => g.filter((i) => i.fileId !== fileId));
  }

  private withSection(values: AttributeValues): AttributeValues {
    const s = this.fixedSection();
    return s && this.schema().some((a) => a.key === s.attribute)
      ? { ...values, [s.attribute]: s.code }
      : values;
  }

  protected async save(): Promise<void> {
    const type = this.typeCode();
    if (!type) return;
    this.saving.set(true);
    this.error.set(null);
    this.attributeErrors.set({});
    const fields = {
      title: this.title().trim(),
      titleI18n: this.titleI18n(),
      descriptionI18n: this.descriptionI18n(),
      description: this.description().trim() || undefined,
      attributes: this.withSection(this.attributes()),
      releaseDate: this.releaseDate() || undefined,
      coverFileId: this.cover()?.fileId,
      categoryIds: this.categoryIds(),
      tags: this.tagSlugs(),
      images: this.gallery().map((i) => ({ fileId: i.fileId, kind: 'PHOTO' as const })),
    };
    try {
      let item: ItemDetailView;
      const id = this.id();
      if (id) {
        item = await this.api.invoke(updateItem, {
          id,
          'If-Match': this.version === null ? undefined : `"${this.version}"`,
          body: { ...fields, removeCover: !this.cover(), description: this.description().trim() },
        });
      } else {
        const body = { ...fields, hobby: this.hobby(), type };
        item = await this.api.invoke(
          this.canWrite() && this.publishNow() ? createPublishedItem : proposeItem,
          { body },
        );
        if (item.status === 'PENDING_REVIEW') {
          this.snack.open(this.transloco.translate('itemForm.submitted'), undefined, {
            duration: 5000,
          });
        }
      }
      const page = ['/h', item.hobby, 'items', item.id];
      if (id) {
        // De vuelta a donde se estaba (la ficha, o la lista que se iba completando)
        this.snack.open(this.transloco.translate('common.saved'), undefined, { duration: 2500 });
        this.back.leave(page);
      } else {
        void this.router.navigate(page, { replaceUrl: true });
      }
    } catch (e) {
      this.handleError(e);
    } finally {
      this.saving.set(false);
    }
  }

  /**
   * Rellena con IA (Premium, ADR-062) los atributos y la descripción vacíos a partir del título
   * y la descripción; lo que ya escribió el usuario no se cambia.
   */
  protected async fillWithAi(): Promise<void> {
    const type = this.typeCode();
    if (!type || !this.title().trim()) return;
    this.aiBusy.set(true);
    try {
      const s = await this.api.invoke(suggestItemAttributes, {
        body: {
          hobby: this.hobby(),
          type,
          title: this.title().trim(),
          description: this.description().trim() || undefined,
        },
      });
      let filled = 0;
      const current = { ...this.attributes() } as Record<string, unknown>;
      for (const [key, value] of Object.entries(s.attributes)) {
        const existing = current[key];
        const empty =
          existing === undefined ||
          existing === null ||
          existing === '' ||
          (Array.isArray(existing) && existing.length === 0);
        if (empty) {
          current[key] = value;
          filled++;
        }
      }
      this.attributes.set(current as AttributeValues);
      if (s.description && !this.description().trim()) {
        this.description.set(s.description);
        filled++;
      }
      this.aiFilled.set(filled);
    } catch (e) {
      this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 });
    } finally {
      this.aiBusy.set(false);
    }
  }

  /** 400 con `errors[{field: "attributes.x", code}]` → errores junto a cada atributo. */
  private handleError(e: unknown): void {
    if (e instanceof HttpErrorResponse && Array.isArray(e.error?.errors)) {
      const errors: { [key: string]: string } = {};
      for (const err of e.error.errors as { field?: string; code?: string }[]) {
        if (err.field?.startsWith('attributes.') && err.code) {
          errors[err.field.substring('attributes.'.length)] = err.code;
        }
      }
      this.attributeErrors.set(errors);
    }
    this.error.set(problemKey(e));
  }
}
