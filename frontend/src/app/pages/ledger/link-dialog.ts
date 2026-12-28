import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatRadioModule } from '@angular/material/radio';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';
import { Api } from '../../api/api';
import { autocompleteItems } from '../../api/fn/items-controller/autocomplete-items';
import { LedgerLinkRequest } from '../../api/models/ledger-link-request';
import { LedgerLinkView } from '../../api/models/ledger-link-view';
import { LedgerMatchView } from '../../api/models/ledger-match-view';
import { MyItems } from '../../core/collection/my-items.service';
import { RecordPreferences } from '../../core/collection/record-preferences.service';
import { problemKey } from '../../core/errors/problem';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { CoverPlaceholder } from '../../shared/cover-placeholder';
import { SmallImage } from '../../shared/small-image';
import { LedgerScope, LedgerScopePicker, scopeMissing, startScope } from './ledger-scope';

export interface LinkDialogData {
  /** Con qué nombre y de qué hobby se apuntó. */
  title: string;
  hobby?: string;
  /** Lo que ya hay en el catálogo con ese nombre. */
  match?: LedgerMatchView;
  /** Sigue sin vender y es de una persona: se puede sumar a su colección. */
  collection: boolean;
  save: (body: LedgerLinkRequest) => Promise<LedgerLinkView>;
}

/** Relacionar con el catálogo algo que se apuntó cuando no estaba (ADR-355). */
@Component({
  selector: 'hc-link-dialog',
  imports: [
    CoverPlaceholder,
    FormsModule,
    LedgerScopePicker,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatRadioModule,
    SmallImage,
    TranslocoDirective,
  ],
  template: `
    <form *transloco="let t" (ngSubmit)="save()">
      <h2 mat-dialog-title>{{ t('ledger.link.title', { title: data.title }) }}</h2>
      <mat-dialog-content>
        <hc-ledger-scope [scope]="scope()" (scopeChange)="look($event)" />
        <mat-form-field class="wide" subscriptSizing="dynamic">
          <mat-label>{{ t('ledger.link.search') }}</mat-label>
          <mat-icon matPrefix>search</mat-icon>
          <input
            matInput
            type="search"
            name="q"
            maxlength="300"
            autocomplete="off"
            [ngModel]="q()"
            (ngModelChange)="typed($event)"
          />
        </mat-form-field>
        <mat-radio-group
          class="found"
          name="item"
          [attr.aria-label]="t('ledger.link.search')"
          [ngModel]="chosen()"
          (ngModelChange)="chosen.set($event)"
        >
          @for (s of found(); track s.itemId) {
            <mat-radio-button [value]="s.itemId">
              <span class="item">
                <span class="cover">
                  @if (s.coverUrl) {
                    <img [src]="s.coverUrl | smallImage" alt="" loading="lazy" />
                  } @else {
                    <hc-cover-placeholder icon="sell" />
                  }
                </span>
                <span class="what">
                  {{ s.title }}
                  @if (s.detail) {
                    <small>{{ s.detail }}</small>
                  }
                </span>
              </span>
            </mat-radio-button>
          }
        </mat-radio-group>
        @if (nothing()) {
          <p class="muted" role="status">{{ t('ledger.link.none') }}</p>
        }
        @if (data.collection && chosen()) {
          <mat-checkbox
            name="collection"
            [ngModel]="collection()"
            (ngModelChange)="wanted.set($event)"
            >{{ t('ledger.putIn') }}</mat-checkbox
          >
        }
        @if (error(); as e) {
          <p class="error" role="alert">{{ t(e) }}</p>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button mat-flat-button type="submit" [disabled]="!chosen() || busy()">
          {{ t('ledger.link.do') }}
        </button>
      </mat-dialog-actions>
    </form>
  `,
  styles: `
    mat-dialog-content {
      padding-top: 8px !important;
    }
    .wide {
      width: 100%;
    }
    .found {
      display: grid;
      margin: 8px 0;
    }
    .item {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 4px 0;
    }
    .cover {
      position: relative;
      flex: none;
      overflow: hidden;
      border-radius: var(--hc-radius-sm);
      width: 36px;
      height: 50px;
      img {
        width: 100%;
        height: 100%;
        object-fit: contain;
      }
    }
    .what {
      min-width: 0;
      overflow-wrap: anywhere;
    }
    small {
      display: block;
    }
    small,
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .error {
      color: light-dark(#b3261e, #ffb4ab);
    }
  `,
})
export class LinkDialog {
  protected readonly data = inject<LinkDialogData>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<LinkDialog, LedgerLinkView>);
  private readonly api = inject(Api);
  private readonly mine = inject(MyItems);
  private readonly sections = inject(HobbySections);
  private readonly preferences = inject(RecordPreferences);
  protected readonly scope = signal(startScope(this.data.hobby));
  protected readonly q = signal(this.data.title);
  protected readonly found = signal<LedgerMatchView[]>(this.data.match ? [this.data.match] : []);
  protected readonly nothing = signal(false);
  protected readonly chosen = signal<string | null>(this.data.match?.itemId ?? null);
  /** Lo que se ha dicho a mano sobre sumarlo a la colección. */
  protected readonly wanted = signal<boolean | null>(null);
  /** Si ya se tiene, lo normal es que sea lo mismo: no se cuenta dos veces sin decirlo. */
  protected readonly collection = computed(
    () =>
      this.wanted() ??
      (this.preferences.value().updateCollection && !this.mine.quantity(this.chosen() ?? '')),
  );
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  private asked = 0;
  private typing: ReturnType<typeof setTimeout> | null = null;

  constructor() {
    void this.find();
  }

  protected typed(value: string): void {
    this.q.set(value);
    if (this.typing) clearTimeout(this.typing);
    this.typing = setTimeout(() => void this.find(), 250);
  }

  protected look(scope: LedgerScope): void {
    this.scope.set(scope);
    void this.find();
  }

  private async find(): Promise<void> {
    const n = ++this.asked;
    const q = this.q().trim();
    const { hobby, section } = this.scope();
    const match = q === this.data.title && hobby === this.data.hobby ? this.data.match : undefined;
    let items = match ? [match] : [];
    const asks = q.length >= 2 && !scopeMissing(this.scope(), this.sections);
    if (asks) {
      try {
        const found = await this.api.invoke(autocompleteItems, {
          q,
          hobby,
          section: section || undefined,
          limit: 8,
        });
        items = [
          ...items,
          ...found
            .filter((s) => s.id !== match?.itemId)
            .map((s) => ({
              itemId: s.id,
              title: s.title,
              detail: s.detail,
              coverUrl: s.coverUrl,
            })),
        ];
      } catch (e) {
        if (n === this.asked) this.error.set(problemKey(e));
        return;
      }
    }
    if (n !== this.asked) return;
    this.error.set(null);
    this.found.set(items);
    this.nothing.set(asks && !items.length);
    if (!items.some((s) => s.itemId === this.chosen())) this.chosen.set(null);
  }

  protected async save(): Promise<void> {
    const itemId = this.chosen();
    if (!itemId || this.busy()) return;
    this.busy.set(true);
    this.error.set(null);
    try {
      this.ref.close(
        await this.data.save({
          title: this.data.title,
          hobby: this.data.hobby,
          itemId,
          updateCollection: this.data.collection && this.collection(),
        }),
      );
    } catch (e) {
      this.error.set(problemKey(e));
    } finally {
      this.busy.set(false);
    }
  }
}

/** Lo enlazado, o undefined si se cierra sin guardar. */
export function openLinkDialog(
  dialog: MatDialog,
  data: LinkDialogData,
): Promise<LedgerLinkView | undefined> {
  const ref = dialog.open<LinkDialog, LinkDialogData, LedgerLinkView>(LinkDialog, {
    data,
    width: '520px',
    maxWidth: '95vw',
  });
  return firstValueFrom(ref.afterClosed());
}
