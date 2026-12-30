import { CdkDrag, CdkDropList, moveItemInArray } from '@angular/cdk/drag-drop';
import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../../api/api';
import { createMenuItem } from '../../../api/fn/admin-taxonomy-menu-controller/create-menu-item';
import { deleteMenuItem } from '../../../api/fn/admin-taxonomy-menu-controller/delete-menu-item';
import { listHobbies } from '../../../api/fn/admin-config-controller/list-hobbies';
import { listMenuItems } from '../../../api/fn/admin-taxonomy-menu-controller/list-menu-items';
import { listModules } from '../../../api/fn/admin-config-controller/list-modules';
import { reorderMenuItems } from '../../../api/fn/admin-taxonomy-menu-controller/reorder-menu-items';
import { updateMenuItem } from '../../../api/fn/admin-taxonomy-menu-controller/update-menu-item';
import { AdminHobbyView } from '../../../api/models/admin-hobby-view';
import { AdminMenuItemView } from '../../../api/models/admin-menu-item-view';
import { ModuleCatalogView } from '../../../api/models/module-catalog-view';
import { AuthService } from '../../../core/auth/auth.service';
import { LanguageService } from '../../../core/i18n/language.service';
import { NavigationService } from '../../../core/navigation/navigation.service';
import { problemCode } from '../../../core/errors/problem';
import { Grip } from '../../../shared/grip';
import { I18nInput, I18nText, i18nText } from '../../../shared/i18n-input';
import { Dialogs } from '../../../shared/dialogs';

type Scope = 'MAIN' | 'HOBBY' | 'USER' | 'ADMIN';

interface MenuForm {
  id: string | null;
  scope: Scope;
  audience: 'ALL' | 'ANONYMOUS' | 'AUTHENTICATED';
  label: I18nText;
  icon: string;
  route: string;
  hobbyId: string | null;
  parentId: string | null;
  requiredModule: string | null;
  requiredPermission: string;
  requiredFeature: string;
  sortOrder: number;
  visible: boolean;
}

/** Editor de menús con condiciones (Documentacion/06 · Principios de navegación). */
@Component({
  selector: 'hc-admin-navigation',
  imports: [
    CdkDrag,
    CdkDropList,
    Grip,
    NgTemplateOutlet,
    FormsModule,
    MatButtonModule,
    MatCardModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatSlideToggleModule,
    TranslocoDirective,
    I18nInput,
  ],
  templateUrl: './admin-navigation.html',
  styleUrl: './admin-config.scss',
})
export class AdminNavigation implements OnInit {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly navigation = inject(NavigationService);
  protected readonly language = inject(LanguageService);
  protected readonly canWrite = inject(AuthService).hasPermission('config.write');
  private readonly dialogs = inject(Dialogs);

  protected readonly scopes: Scope[] = ['MAIN', 'HOBBY', 'USER', 'ADMIN'];
  protected readonly items = signal<AdminMenuItemView[]>([]);
  protected readonly hobbies = signal<AdminHobbyView[]>([]);
  protected readonly modules = signal<ModuleCatalogView[]>([]);
  protected readonly error = signal<string | null>(null);
  protected form: MenuForm | null = null;
  private saving: Promise<unknown> = Promise.resolve();

  protected readonly byScope = computed(() => {
    const groups: { [scope: string]: AdminMenuItemView[] } = {};
    for (const scope of this.scopes) {
      groups[scope] = this.items()
        .filter((i) => i.scope === scope && !i.parentId)
        .sort((a, b) => a.sortOrder - b.sortOrder);
    }
    return groups;
  });

  protected children(parent: AdminMenuItemView): AdminMenuItemView[] {
    return this.items()
      .filter((c) => c.parentId === parent.id)
      .sort((a, b) => a.sortOrder - b.sortOrder);
  }

  async ngOnInit(): Promise<void> {
    const [items, hobbies, modules] = await Promise.all([
      this.api.invoke(listMenuItems),
      this.api.invoke(listHobbies),
      this.api.invoke(listModules),
    ]);
    this.items.set(items);
    this.hobbies.set(hobbies);
    this.modules.set(modules);
  }

  protected label(texts: I18nText | undefined): string {
    return i18nText(texts, this.language.current());
  }

  protected hobbyName(id: string | null | undefined): string {
    const h = this.hobbies().find((x) => x.id === id);
    return h ? this.label(h.name) : '';
  }

  protected parents(scope: Scope): AdminMenuItemView[] {
    return this.items().filter((i) => i.scope === scope && !i.parentId && i.id !== this.form?.id);
  }

  newItem(scope: Scope): void {
    const siblings = this.items().filter((i) => i.scope === scope);
    this.form = {
      id: null,
      scope,
      audience: scope === 'USER' || scope === 'ADMIN' ? 'AUTHENTICATED' : 'ALL',
      label: {},
      icon: '',
      route: scope === 'HOBBY' ? '/h/:hobby/' : '/',
      hobbyId: null,
      parentId: null,
      requiredModule: null,
      requiredPermission: scope === 'ADMIN' ? 'admin.access' : '',
      requiredFeature: '',
      sortOrder: (Math.max(0, ...siblings.map((s) => s.sortOrder)) || 0) + 10,
      visible: true,
    };
  }

  edit(item: AdminMenuItemView): void {
    this.form = {
      id: item.id,
      scope: item.scope as Scope,
      audience: item.audience as MenuForm['audience'],
      label: { ...item.label },
      icon: item.icon ?? '',
      route: item.route,
      hobbyId: item.hobbyId ?? null,
      parentId: item.parentId ?? null,
      requiredModule: item.requiredModule ?? null,
      requiredPermission: item.requiredPermission ?? '',
      requiredFeature: item.requiredFeature ?? '',
      sortOrder: item.sortOrder,
      visible: item.visible,
    };
  }

  async save(): Promise<void> {
    const f = this.form!;
    const body = {
      scope: f.scope,
      audience: f.audience,
      label: f.label,
      icon: f.icon || undefined,
      route: f.route.trim(),
      hobbyId: f.scope === 'HOBBY' ? (f.hobbyId ?? undefined) : undefined,
      parentId: f.parentId ?? undefined,
      requiredModule: f.requiredModule ?? undefined,
      requiredPermission: f.requiredPermission || undefined,
      requiredFeature: f.requiredFeature || undefined,
      sortOrder: f.sortOrder,
      visible: f.visible,
    };
    await this.run(async () => {
      if (f.id) {
        await this.api.invoke(updateMenuItem, { id: f.id, body });
      } else {
        await this.api.invoke(createMenuItem, { body });
      }
      this.form = null;
    });
  }

  async remove(item: AdminMenuItemView): Promise<void> {
    if (
      !(await this.dialogs.confirm(this.i18n.translate('admin.common.confirmDelete'), {
        danger: true,
      }))
    )
      return;
    await this.run(() => this.api.invoke(deleteMenuItem, { id: item.id }));
  }

  async toggleVisible(item: AdminMenuItemView, visible: boolean): Promise<void> {
    this.edit(item);
    this.form!.visible = visible;
    await this.save();
  }

  /** Coloca una entrada entre las de su nivel: se ve al momento y se guarda detrás (ADR-381). */
  protected place(siblings: AdminMenuItemView[], from: number, to: number): void {
    if (from === to || to < 0 || to >= siblings.length) return;
    const ordered = [...siblings];
    moveItemInArray(ordered, from, to);
    const body = ordered.map((s, i) => ({ id: s.id, sortOrder: (i + 1) * 10 }));
    const order = new Map(body.map((b) => [b.id, b.sortOrder]));
    this.items.update((all) =>
      all.map((i) => ({ ...i, sortOrder: order.get(i.id) ?? i.sortOrder })),
    );
    this.saving = this.saving.then(async () => {
      this.error.set(null);
      try {
        await this.api.invoke(reorderMenuItems, { body });
        void this.navigation.refresh();
      } catch (e) {
        this.error.set(problemCode(e));
        this.items.set(await this.api.invoke(listMenuItems));
      }
    });
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.error.set(null);
    try {
      await action();
      this.items.set(await this.api.invoke(listMenuItems));
      void this.navigation.refresh();
      this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2000 });
    } catch (e) {
      this.error.set(problemCode(e));
    }
  }
}
