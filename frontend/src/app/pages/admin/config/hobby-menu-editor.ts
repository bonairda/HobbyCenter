import { CdkDrag, CdkDragDrop, CdkDropList, moveItemInArray } from '@angular/cdk/drag-drop';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../../api/api';
import { listHobbyMenu } from '../../../api/fn/hobby-menu-controller/list-hobby-menu';
import { orderHobbyMenu } from '../../../api/fn/hobby-menu-controller/order-hobby-menu';
import { updateHobbyMenuEntry } from '../../../api/fn/hobby-menu-controller/update-hobby-menu-entry';
import { HobbyMenuEntryView } from '../../../api/models/hobby-menu-entry-view';
import { ModuleCatalogView } from '../../../api/models/module-catalog-view';
import { problemKey } from '../../../core/errors/problem';
import { LanguageService } from '../../../core/i18n/language.service';
import { NavigationService } from '../../../core/navigation/navigation.service';
import { Grip } from '../../../shared/grip';
import { I18nInput, I18nText } from '../../../shared/i18n-input';
import { moduleOrder, moveModule } from './menu-order';

/**
 * Menú de un hobby, independiente de los demás: mostrar u ocultar cada entrada, cambiarle el
 * texto y colocarla arrastrando, solo en este hobby (ADR-381). Las entradas comunes siguen siendo la plantilla de los
 * hobbies nuevos; las de un módulo desactivado no se ven aunque estén activas aquí.
 */
@Component({
  selector: 'hc-hobby-menu-editor',
  imports: [
    CdkDrag,
    CdkDropList,
    Grip,
    MatButtonModule,
    MatIconModule,
    MatSlideToggleModule,
    MatTooltipModule,
    TranslocoDirective,
    I18nInput,
  ],
  template: `
    <ng-container *transloco="let t">
      <p class="muted">{{ t('admin.hobbyMenu.lead') }}</p>
      <ul
        class="entries"
        cdkDropList
        cdkDropListLockAxis="y"
        [cdkDropListDisabled]="!canWrite()"
        (cdkDropListDropped)="drop($event)"
      >
        @for (e of entries(); track e.id; let i = $index) {
          <li class="entry" cdkDrag [class.hidden]="!e.visible || !e.moduleEnabled">
            @if (canWrite()) {
              <button
                hcGrip
                (step)="place(i, i + $event)"
                [attr.aria-label]="t('common.drag', { name: name(e) })"
              ></button>
            }
            <mat-icon class="icon">{{ e.icon || 'link' }}</mat-icon>
            <div class="info">
              @if (editing() === e.id) {
                <hc-i18n-input [label]="t('admin.hobbyMenu.label')" [(value)]="draft" />
                <div class="row">
                  <button mat-flat-button (click)="saveLabel(e)">{{ t('common.save') }}</button>
                  @if (e.customLabel) {
                    <button mat-button (click)="resetLabel(e)">
                      {{ t('admin.hobbyMenu.resetLabel') }}
                    </button>
                  }
                  <button mat-button (click)="editing.set(null)">{{ t('common.cancel') }}</button>
                </div>
              } @else {
                <strong>{{ name(e) }}</strong>
                @if (!e.moduleEnabled) {
                  <small class="warn">{{
                    t('admin.hobbyMenu.moduleOff', { module: moduleNames(e) })
                  }}</small>
                } @else if (!e.shared) {
                  <small>{{ t('admin.hobbyMenu.own') }}</small>
                }
              }
            </div>
            @if (canWrite()) {
              <span class="tools">
                <button
                  mat-icon-button
                  [class.primary]="e.primary"
                  (click)="save(e, { primary: !e.primary })"
                  [attr.aria-pressed]="e.primary"
                  [attr.aria-label]="t('admin.hobbyMenu.primary')"
                  [matTooltip]="t('admin.hobbyMenu.primaryHelp')"
                >
                  <mat-icon>{{ e.primary ? 'star' : 'star_border' }}</mat-icon>
                </button>
                <button
                  mat-icon-button
                  (click)="edit(e)"
                  [attr.aria-label]="t('admin.hobbyMenu.rename')"
                  [matTooltip]="t('admin.hobbyMenu.rename')"
                >
                  <mat-icon>edit</mat-icon>
                </button>
              </span>
              <mat-slide-toggle
                [checked]="e.visible && e.moduleEnabled"
                [disabled]="!e.moduleEnabled"
                (change)="save(e, { visible: $event.checked })"
                [aria-label]="t('admin.hobbyMenu.visible')"
              />
            }
          </li>
        }
      </ul>
    </ng-container>
  `,
  styles: `
    .muted,
    small {
      color: var(--mat-sys-on-surface-variant);
    }
    .entries {
      list-style: none;
      padding: 0;
      margin: 0;
    }
    /* Sin anidar en la lista: la fila que se arrastra se dibuja fuera de ella */
    .entry {
      display: flex;
      align-items: center;
      gap: 8px;
      padding: 8px;
      border-top: 1px solid var(--mat-sys-outline-variant);
      &.hidden .info {
        color: var(--mat-sys-on-surface-variant);
      }
      &.hidden .icon {
        opacity: 0.5;
      }
    }
    .tools {
      display: flex;
    }
    // En el móvil, el nombre antes que el icono
    @media (max-width: 599.98px) {
      .icon {
        display: none;
      }
      .tools {
        margin-inline: -4px;
      }
    }
    .info {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
    }
    .row {
      display: flex;
      gap: 8px;
    }
    .warn {
      color: var(--mat-sys-error);
    }
    .primary {
      color: var(--mat-sys-primary);
    }
  `,
})
export class HobbyMenuEditor {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly navigation = inject(NavigationService);
  protected readonly lang = inject(LanguageService);

  readonly hobbyId = input.required<string>();
  readonly canWrite = input(false);
  readonly modules = input<ModuleCatalogView[]>([]);
  /** Los módulos del hobby: al encender o apagar uno, el menú se vuelve a leer. */
  readonly enabled = input<unknown>();
  protected readonly entries = signal<HobbyMenuEntryView[]>([]);
  /** Los módulos con secciones, en el orden en que salen (también para la pestaña Módulos). */
  readonly order = computed(() => moduleOrder(this.entries()));
  protected readonly editing = signal<string | null>(null);
  protected draft: I18nText = {};
  private saving: Promise<unknown> = Promise.resolve();

  constructor() {
    effect(() => {
      const id = this.hobbyId();
      this.enabled();
      untracked(
        () => void this.api.invoke(listHobbyMenu, { id }).then((list) => this.entries.set(list)),
      );
    });
  }

  protected name(e: HobbyMenuEntryView): string {
    return e.label[this.lang.current()] || e.label['es'];
  }

  /** Los módulos con los que saldría: «Colección» o «Colección o Seguimiento». */
  protected moduleNames(e: HobbyMenuEntryView): string {
    return [e.requiredModule, e.alternativeModule]
      .filter((code) => !!code)
      .map((code) => {
        const name = this.modules().find((m) => m.code === code)?.name as I18nText | undefined;
        return name?.[this.lang.current()] || name?.['es'] || code;
      })
      .join(` ${this.i18n.translate('admin.hobbyMenu.or')} `);
  }

  protected edit(e: HobbyMenuEntryView): void {
    this.draft = { ...(e.customLabel ?? e.label) };
    this.editing.set(e.id);
  }

  protected saveLabel(e: HobbyMenuEntryView): void {
    void this.save(e, { label: this.draft }).then(() => this.editing.set(null));
  }

  protected resetLabel(e: HobbyMenuEntryView): void {
    void this.save(e, { label: null }).then(() => this.editing.set(null));
  }

  protected drop(event: CdkDragDrop<unknown>): void {
    this.place(event.previousIndex, event.currentIndex);
  }

  protected place(from: number, to: number): void {
    if (from === to || to < 0 || to >= this.entries().length) return;
    const list = [...this.entries()];
    moveItemInArray(list, from, to);
    this.arrange(list);
  }

  /** Un módulo entero, con todas sus secciones, al sitio de otro. */
  placeModule(from: number, to: number): void {
    const modules = this.order();
    if (from === to || to < 0 || to >= modules.length) return;
    const next = modules[to > from ? to + 1 : to] ?? null;
    this.arrange(moveModule(this.entries(), modules[from], next));
  }

  /** Se ve al momento y se guarda detrás, de uno en uno: moviendo deprisa, vale el último orden. */
  private arrange(list: HobbyMenuEntryView[]): void {
    this.entries.set(list.map((e, i) => ({ ...e, sortOrder: (i + 1) * 10 })));
    this.saving = this.saving.then(async () => {
      try {
        await this.api.invoke(orderHobbyMenu, {
          id: this.hobbyId(),
          body: { ids: list.map((e) => e.id) },
        });
        void this.navigation.refresh();
      } catch (err) {
        this.failed(err);
        this.entries.set(await this.api.invoke(listHobbyMenu, { id: this.hobbyId() }));
      }
    });
  }

  protected async save(
    e: HobbyMenuEntryView,
    changes: { visible?: boolean; label?: I18nText | null; primary?: boolean },
  ): Promise<void> {
    try {
      const list = await this.api.invoke(updateHobbyMenuEntry, {
        id: this.hobbyId(),
        itemId: e.id,
        body: {
          visible: changes.visible ?? e.visible,
          label: changes.label === undefined ? e.customLabel : (changes.label ?? undefined),
          sortOrder: e.sortOrder,
          primary: changes.primary ?? e.primary,
        },
      });
      this.entries.set(list);
      void this.navigation.refresh();
    } catch (err) {
      this.failed(err);
    }
  }

  private failed(err: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(err)), undefined, { duration: 5000 });
  }
}
