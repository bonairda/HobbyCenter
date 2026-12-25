import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../../api/api';
import { listHobbyMenu } from '../../../api/fn/hobby-menu-controller/list-hobby-menu';
import { updateHobbyMenuEntry } from '../../../api/fn/hobby-menu-controller/update-hobby-menu-entry';
import { HobbyMenuEntryView } from '../../../api/models/hobby-menu-entry-view';
import { ModuleCatalogView } from '../../../api/models/module-catalog-view';
import { problemKey } from '../../../core/errors/problem';
import { LanguageService } from '../../../core/i18n/language.service';
import { NavigationService } from '../../../core/navigation/navigation.service';
import { I18nInput, I18nText } from '../../../shared/i18n-input';

/**
 * Menú de un hobby, independiente de los demás: mostrar u ocultar cada entrada, cambiarle el
 * texto y ordenarla solo en este hobby. Las entradas comunes siguen siendo la plantilla de los
 * hobbies nuevos; las de un módulo desactivado no se ven aunque estén activas aquí.
 */
@Component({
  selector: 'hc-hobby-menu-editor',
  imports: [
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
      <ul class="entries">
        @for (e of entries(); track e.id; let i = $index, last = $last) {
          <li [class.hidden]="!e.visible || !e.moduleEnabled">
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
                <strong>{{ e.label[lang.current()] || e.label['es'] }}</strong>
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
                  (click)="move(i, -1)"
                  [disabled]="i === 0"
                  [attr.aria-label]="t('admin.hobbyMenu.up')"
                >
                  <mat-icon>arrow_upward</mat-icon>
                </button>
                <button
                  mat-icon-button
                  (click)="move(i, 1)"
                  [disabled]="last"
                  [attr.aria-label]="t('admin.hobbyMenu.down')"
                >
                  <mat-icon>arrow_downward</mat-icon>
                </button>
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
      li {
        display: flex;
        align-items: center;
        gap: 8px;
        padding: 8px 0;
        border-top: 1px solid var(--mat-sys-outline-variant);
        &.hidden .info {
          color: var(--mat-sys-on-surface-variant);
        }
        &.hidden .icon {
          opacity: 0.5;
        }
      }
    }
    .tools {
      display: flex;
    }
    // En el móvil, el nombre y el interruptor arriba y lo demás debajo
    @media (max-width: 599.98px) {
      .entries li {
        display: grid;
        grid-template-columns: auto minmax(0, 1fr) auto;
        row-gap: 0;
      }
      .tools {
        grid-column: 2 / -1;
        grid-row: 2;
        margin-left: -12px;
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
  protected readonly editing = signal<string | null>(null);
  protected draft: I18nText = {};

  constructor() {
    effect(() => {
      const id = this.hobbyId();
      this.enabled();
      untracked(
        () => void this.api.invoke(listHobbyMenu, { id }).then((list) => this.entries.set(list)),
      );
    });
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

  /** Sube o baja una entrada: se guardan los órdenes de este hobby (de 10 en 10). */
  protected async move(index: number, delta: number): Promise<void> {
    const list = [...this.entries()];
    const target = index + delta;
    [list[index], list[target]] = [list[target], list[index]];
    for (let i = 0; i < list.length; i++) {
      const e = list[i];
      const order = (i + 1) * 10;
      if (e.sortOrder !== order) {
        await this.save(e, { sortOrder: order }, false);
      }
    }
    await this.reload();
  }

  protected async save(
    e: HobbyMenuEntryView,
    changes: { visible?: boolean; label?: I18nText | null; sortOrder?: number; primary?: boolean },
    refresh = true,
  ): Promise<void> {
    try {
      const list = await this.api.invoke(updateHobbyMenuEntry, {
        id: this.hobbyId(),
        itemId: e.id,
        body: {
          visible: changes.visible ?? e.visible,
          label: changes.label === undefined ? e.customLabel : (changes.label ?? undefined),
          sortOrder: changes.sortOrder ?? e.sortOrder,
          primary: changes.primary ?? e.primary,
        },
      });
      if (refresh) {
        this.entries.set(list);
        void this.navigation.reload();
      }
    } catch (err) {
      this.snack.open(this.i18n.translate(problemKey(err)), undefined, { duration: 5000 });
    }
  }

  private async reload(): Promise<void> {
    this.entries.set(await this.api.invoke(listHobbyMenu, { id: this.hobbyId() }));
    void this.navigation.reload();
  }
}
