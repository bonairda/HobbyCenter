import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { autocompleteItems } from '../../api/fn/items-controller/autocomplete-items';
import { ItemSuggestionView } from '../../api/models/item-suggestion-view';
import { NavigationService } from '../../core/navigation/navigation.service';
import { AppearanceService } from '../../core/theme/appearance.service';
import { Choice, PickOne } from '../../shared/pick-one';
import { SmallImage } from '../../shared/small-image';

const LAST = 'hc.chat.hobby';

/** Elegir el item que se envía en un chat: siempre dentro de un hobby (y de su juego). */
@Component({
  selector: 'hc-send-item-dialog',
  imports: [
    FormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    PickOne,
    SmallImage,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('messages.sendItem') }}</h2>
      <mat-dialog-content class="content">
        <hc-pick-one
          [label]="t('common.hobby')"
          [choices]="hobbies()"
          [value]="hobby()"
          (picked)="pick($event)"
        />
        @if (sections().length) {
          <hc-pick-one
            [label]="t('messages.section')"
            [choices]="sections()"
            [value]="section()"
            (picked)="section.set($event)"
          />
        }
        <mat-form-field class="hc-search" subscriptSizing="dynamic">
          <mat-label>{{ t('messages.searchItem') }}</mat-label>
          <mat-icon matPrefix aria-hidden="true">search</mat-icon>
          <input
            matInput
            name="q"
            autocomplete="off"
            maxlength="100"
            [ngModel]="query()"
            (ngModelChange)="query.set($event)"
            cdkFocusInitial
          />
        </mat-form-field>
        @if (found(); as list) {
          <ul>
            @for (i of list; track i.id) {
              <li>
                <button type="button" (click)="ref.close(i)">
                  @if (i.coverUrl) {
                    <img [src]="i.coverUrl | smallImage" alt="" />
                  } @else {
                    <span class="cover" aria-hidden="true"><mat-icon>image</mat-icon></span>
                  }
                  <span class="what">
                    <strong>{{ i.title }}</strong>
                    <small>{{ i.detail || i.contentTypeName }}</small>
                  </span>
                </button>
              </li>
            } @empty {
              <li class="none">{{ t('messages.noItems') }}</li>
            }
          </ul>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button mat-dialog-close>{{ t('common.cancel') }}</button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      gap: 10px;
      width: min(460px, 78vw);
      height: min(520px, 60dvh);
    }
    .content > * {
      flex: none;
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    li button {
      display: flex;
      align-items: center;
      gap: 12px;
      width: 100%;
      padding: 6px 8px;
      border: 0;
      border-radius: var(--hc-radius-sm);
      background: none;
      color: inherit;
      font: inherit;
      text-align: start;
      cursor: pointer;
    }
    li button:hover,
    li button:focus-visible {
      background: color-mix(in srgb, var(--mat-sys-primary) 12%, transparent);
    }
    img,
    .cover {
      flex: none;
      width: 40px;
      height: 56px;
      object-fit: contain;
    }
    .cover {
      display: grid;
      place-items: center;
      color: var(--mat-sys-on-surface-variant);
    }
    .what {
      min-width: 0;
      display: flex;
      flex-direction: column;
      overflow-wrap: anywhere;
    }
    small,
    .none {
      color: var(--mat-sys-on-surface-variant);
    }
    .none {
      padding: 16px 8px;
    }
  `,
})
export class SendItemDialog {
  private readonly api = inject(Api);
  private readonly navigation = inject(NavigationService);
  private readonly appearance = inject(AppearanceService);
  protected readonly ref = inject(MatDialogRef<SendItemDialog, ItemSuggestionView>);
  protected readonly query = signal('');
  protected readonly found = signal<ItemSuggestionView[] | null>(null);
  private readonly offered = computed(() => this.navigation.nav().hobbies.filter((h) => !h.hidden));
  protected readonly hobbies = computed<Choice[]>(() =>
    this.offered().map((h) => ({
      code: h.slug,
      label: h.name,
      icon: h.icon ?? 'interests',
      color: this.appearance.hobbyColor(h.slug, h.color) ?? undefined,
    })),
  );
  private readonly chosen = signal(localStorage.getItem(LAST));
  protected readonly hobby = computed(() => {
    const list = this.offered();
    return (list.find((h) => h.slug === this.chosen()) ?? list[0])?.slug ?? null;
  });
  protected readonly sections = computed<Choice[]>(
    () => this.offered().find((h) => h.slug === this.hobby())?.sections ?? [],
  );
  private readonly chosenSection = signal<string | null>(null);
  protected readonly section = Object.assign(
    computed(() => {
      const list = this.sections();
      return (list.find((s) => s.code === this.chosenSection()) ?? list[0])?.code;
    }),
    { set: (code: string) => this.chosenSection.set(code) },
  );

  constructor() {
    effect((onCleanup) => {
      const q = this.query().trim();
      const hobby = this.hobby();
      const section = this.section();
      if (q.length < 2 || !hobby) return untracked(() => this.found.set(null));
      let stale = false;
      const wait = setTimeout(() => {
        this.api
          .invoke(autocompleteItems, { q, hobby, section, limit: 12 })
          .then((r) => !stale && this.found.set(r))
          .catch(() => !stale && this.found.set([]));
      }, 250);
      onCleanup(() => {
        stale = true;
        clearTimeout(wait);
      });
    });
  }

  protected pick(hobby: string): void {
    this.chosen.set(hobby);
    localStorage.setItem(LAST, hobby);
  }
}
