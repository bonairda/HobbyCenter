import { KeepTab } from '../../../shared/back-link';
import { TrackingStatesEditor } from './tracking-states-editor';
import { HobbyMenuEditor } from './hobby-menu-editor';
import { CdkDrag, CdkDropList } from '@angular/cdk/drag-drop';
import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTabsModule } from '@angular/material/tabs';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../../api/api';
import { activateHobby } from '../../../api/fn/admin-config-controller/activate-hobby';
import { changeHobbyVisibility } from '../../../api/fn/admin-config-controller/change-hobby-visibility';
import { archiveHobby } from '../../../api/fn/admin-config-controller/archive-hobby';
import { createCategory } from '../../../api/fn/admin-taxonomy-menu-controller/create-category';
import { createContentType } from '../../../api/fn/admin-config-controller/create-content-type';
import { createTag } from '../../../api/fn/admin-taxonomy-menu-controller/create-tag';
import { deleteCategory } from '../../../api/fn/admin-taxonomy-menu-controller/delete-category';
import { deleteContentType } from '../../../api/fn/admin-config-controller/delete-content-type';
import { deleteHobby } from '../../../api/fn/admin-config-controller/delete-hobby';
import { deleteTag } from '../../../api/fn/admin-taxonomy-menu-controller/delete-tag';
import { getHobby } from '../../../api/fn/admin-config-controller/get-hobby';
import { listCategories } from '../../../api/fn/admin-taxonomy-menu-controller/list-categories';
import { listContentTypes } from '../../../api/fn/admin-config-controller/list-content-types';
import { listModules } from '../../../api/fn/admin-config-controller/list-modules';
import { listTags } from '../../../api/fn/admin-taxonomy-menu-controller/list-tags';
import { setHobbyModule } from '../../../api/fn/admin-config-controller/set-hobby-module';
import { updateCategory } from '../../../api/fn/admin-taxonomy-menu-controller/update-category';
import { updateContentType } from '../../../api/fn/admin-config-controller/update-content-type';
import { updateHobby } from '../../../api/fn/admin-config-controller/update-hobby';
import { AdminCategoryView } from '../../../api/models/admin-category-view';
import { AdminContentTypeView } from '../../../api/models/admin-content-type-view';
import { AdminHobbyView } from '../../../api/models/admin-hobby-view';
import { AdminTagView } from '../../../api/models/admin-tag-view';
import { ModuleCatalogView } from '../../../api/models/module-catalog-view';
import { AuthService } from '../../../core/auth/auth.service';
import { LanguageService } from '../../../core/i18n/language.service';
import { NavigationService } from '../../../core/navigation/navigation.service';
import { problemCode } from '../../../core/errors/problem';
import { I18nInput, I18nText, i18nText } from '../../../shared/i18n-input';
import { Dialogs } from '../../../shared/dialogs';
import { Grip } from '../../../shared/grip';
import { pageTop } from '../../../shared/page-top';
import { Loading } from '../../../shared/loading';

interface TypeForm {
  id: string | null;
  code: string;
  name: I18nText;
  icon: string;
  collectible: boolean;
  trackable: boolean;
  /** Se puede anunciar en el mercado (solo si es coleccionable). */
  sellable: boolean;
}

interface CategoryForm {
  id: string | null;
  slug: string;
  name: I18nText;
  parentId: string | null;
}

@Component({
  selector: 'hc-admin-hobby-detail',
  imports: [
    CdkDrag,
    CdkDropList,
    Grip,
    NgTemplateOutlet,
    Loading,
    KeepTab,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatCheckboxModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatSlideToggleModule,
    MatTabsModule,
    TranslocoDirective,
    I18nInput,
    HobbyMenuEditor,
    TrackingStatesEditor,
  ],
  templateUrl: './admin-hobby-detail.html',
  styleUrl: './admin-config.scss',
})
export class AdminHobbyDetail implements OnInit {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly navigation = inject(NavigationService);
  protected readonly language = inject(LanguageService);
  protected readonly canWrite = inject(AuthService).hasPermission('config.write');
  private readonly dialogs = inject(Dialogs);

  readonly id = input.required<string>();

  protected readonly hobby = signal<AdminHobbyView | null>(null);
  protected readonly modules = signal<ModuleCatalogView[]>([]);
  protected readonly types = signal<AdminContentTypeView[]>([]);
  protected readonly categories = signal<AdminCategoryView[]>([]);
  protected readonly tags = signal<AdminTagView[]>([]);
  protected readonly error = signal<string | null>(null);

  // General
  protected name: I18nText = {};
  protected description: I18nText = {};
  protected icon = '';
  protected color = '#005cbb';

  // Formularios
  protected typeForm: TypeForm | null = null;
  protected categoryForm: CategoryForm | null = null;
  protected tagSlug = '';
  protected tagName: I18nText = {};

  /** Los módulos con secciones en el menú, en ese orden; los demás no se colocan. */
  protected placed(order: string[]): ModuleCatalogView[] {
    return order
      .map((code) => this.modules().find((m) => m.code === code))
      .filter((m): m is ModuleCatalogView => !!m);
  }

  protected loose(order: string[]): ModuleCatalogView[] {
    return this.modules().filter((m) => !order.includes(m.code));
  }

  /** Categorías en orden de árbol con su profundidad. */
  protected readonly categoryTree = computed(() => {
    const all = this.categories();
    const out: { category: AdminCategoryView; depth: number }[] = [];
    const visit = (parentId: string | null | undefined, depth: number) => {
      all
        .filter((c) => (c.parentId ?? null) === (parentId ?? null))
        .forEach((c) => {
          out.push({ category: c, depth });
          visit(c.id, depth + 1);
        });
    };
    visit(null, 0);
    return out;
  });

  async ngOnInit(): Promise<void> {
    await this.loadHobby();
    const id = this.id();
    const [modules, types, categories, tags] = await Promise.all([
      this.api.invoke(listModules),
      this.api.invoke(listContentTypes, { id }),
      this.api.invoke(listCategories, { id }),
      this.api.invoke(listTags, { id }),
    ]);
    this.modules.set(modules);
    this.types.set(types);
    this.categories.set(categories);
    this.tags.set(tags);
  }

  protected label(texts: I18nText | undefined): string {
    return i18nText(texts, this.language.current());
  }

  protected moduleSetting(code: string) {
    return this.hobby()?.modules.find((m) => m.code === code);
  }

  // --- General -------------------------------------------------------------------

  private async loadHobby(): Promise<void> {
    const h = await this.api.invoke(getHobby, { id: this.id() });
    this.setHobby(h);
  }

  /** Tras guardar los estados de seguimiento (ADR-169). */
  protected onStatesSaved(h: AdminHobbyView): void {
    this.setHobby(h);
  }

  private setHobby(h: AdminHobbyView): void {
    this.hobby.set(h);
    this.name = { ...h.name };
    this.description = { ...h.description };
    this.icon = h.icon ?? '';
    this.color = h.color ?? '#005cbb';
  }

  async saveGeneral(): Promise<void> {
    const h = this.hobby()!;
    await this.run(async () => {
      this.setHobby(
        await this.api.invoke(updateHobby, {
          id: h.id,
          body: {
            slug: h.slug,
            name: this.name,
            description: this.description,
            icon: this.icon,
            color: this.color,
            // Se coloca arrastrando en la lista de hobbies (ADR-381)
            sortOrder: this.hobby()?.sortOrder,
          },
        }),
      );
    });
  }

  async activate(): Promise<void> {
    await this.run(async () =>
      this.setHobby(await this.api.invoke(activateHobby, { id: this.id() })),
    );
  }

  protected readonly visibilities = ['AUTO', 'VISIBLE', 'HIDDEN'] as const;

  async changeVisibility(visibility: AdminHobbyView['visibility']): Promise<void> {
    await this.run(async () => {
      this.setHobby(
        await this.api.invoke(changeHobbyVisibility, { id: this.id(), body: { visibility } }),
      );
      await this.navigation.refresh();
    });
  }

  async archive(): Promise<void> {
    await this.run(async () =>
      this.setHobby(await this.api.invoke(archiveHobby, { id: this.id() })),
    );
  }

  async remove(): Promise<void> {
    if (
      !(await this.dialogs.confirm(this.i18n.translate('admin.hobbies.confirmDelete'), {
        danger: true,
      }))
    )
      return;
    await this.run(async () => {
      await this.api.invoke(deleteHobby, { id: this.id() });
      await this.router.navigate(['/admin/hobbies']);
    });
  }

  // --- Módulos ----------------------------------------------------------------------

  async toggleModule(code: string, enabled: boolean): Promise<void> {
    const current = this.moduleSetting(code);
    await this.run(async () => {
      this.setHobby(
        await this.api.invoke(setHobbyModule, {
          id: this.id(),
          code,
          body: {
            enabled,
            config: current?.config ?? {},
            requiredFeature: current?.requiredFeature,
          },
        }),
      );
      await this.navigation.refresh();
    });
  }

  // --- Tipos de contenido --------------------------------------------------------------

  newType(): void {
    this.typeForm = {
      id: null,
      code: '',
      name: {},
      icon: '',
      collectible: true,
      trackable: false,
      sellable: true,
    };
  }

  editType(t: AdminContentTypeView): void {
    this.typeForm = {
      id: t.id,
      code: t.code,
      name: { ...t.name },
      icon: t.icon ?? '',
      collectible: t.collectible,
      trackable: t.trackable,
      sellable: t.sellable,
    };
  }

  async saveType(): Promise<void> {
    const f = this.typeForm!;
    const body = {
      code: f.code.trim().toUpperCase(),
      name: f.name,
      icon: f.icon,
      collectible: f.collectible,
      trackable: f.trackable,
      sellable: f.collectible && f.sellable,
      sortOrder: 0,
    };
    await this.run(async () => {
      if (f.id) {
        await this.api.invoke(updateContentType, { id: f.id, body });
      } else {
        await this.api.invoke(createContentType, { id: this.id(), body });
      }
      this.typeForm = null;
      this.types.set(await this.api.invoke(listContentTypes, { id: this.id() }));
    });
  }

  async removeType(t: AdminContentTypeView): Promise<void> {
    if (
      !(await this.dialogs.confirm(this.i18n.translate('admin.common.confirmDelete'), {
        danger: true,
      }))
    )
      return;
    await this.run(async () => {
      await this.api.invoke(deleteContentType, { id: t.id });
      this.types.set(await this.api.invoke(listContentTypes, { id: this.id() }));
    });
  }

  // --- Categorías ---------------------------------------------------------------------

  newCategory(): void {
    this.categoryForm = { id: null, slug: '', name: {}, parentId: null };
  }

  editCategory(c: AdminCategoryView): void {
    this.categoryForm = {
      id: c.id,
      slug: c.slug,
      name: { ...c.name },
      parentId: c.parentId ?? null,
    };
  }

  async saveCategory(): Promise<void> {
    const f = this.categoryForm!;
    const body = {
      slug: f.slug.trim(),
      name: f.name,
      parentId: f.parentId ?? undefined,
      sortOrder: 0,
    };
    await this.run(async () => {
      if (f.id) {
        await this.api.invoke(updateCategory, { id: f.id, body });
      } else {
        await this.api.invoke(createCategory, { id: this.id(), body });
      }
      this.categoryForm = null;
      this.categories.set(await this.api.invoke(listCategories, { id: this.id() }));
    });
  }

  async removeCategory(c: AdminCategoryView): Promise<void> {
    await this.run(async () => {
      await this.api.invoke(deleteCategory, { id: c.id });
      this.categories.set(await this.api.invoke(listCategories, { id: this.id() }));
    });
  }

  // --- Tags -------------------------------------------------------------------------------

  async addTag(): Promise<void> {
    await this.run(async () => {
      await this.api.invoke(createTag, {
        id: this.id(),
        body: { slug: this.tagSlug.trim(), name: this.tagName },
      });
      this.tagSlug = '';
      this.tagName = {};
      this.tags.set(await this.api.invoke(listTags, { id: this.id() }));
    });
  }

  async removeTag(tag: AdminTagView): Promise<void> {
    await this.run(async () => {
      await this.api.invoke(deleteTag, { id: tag.id });
      this.tags.set(await this.api.invoke(listTags, { id: this.id() }));
    });
  }

  /** Ejecuta una acción mostrando el error de la API y refrescando el menú. */
  private async run(action: () => Promise<void>): Promise<void> {
    this.error.set(null);
    try {
      await action();
      void this.navigation.reload();
      this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2000 });
    } catch (e) {
      this.error.set(problemCode(e));
      pageTop();
    }
  }
}
