import { Component, computed, inject, signal, WritableSignal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listMyItems } from '../../api/fn/collection-controller/list-my-items';
import { UserItemView } from '../../api/models/user-item-view';
import { RecordPreferences } from '../../core/collection/record-preferences.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { CoverPlaceholder } from '../../shared/cover-placeholder';
import { money } from '../../shared/money';
import { SmallImage } from '../../shared/small-image';
import { draft, DraftLine } from './ledger-lines';

const SIZE = 48;

interface FairMineData {
  hobby: string;
  section?: string;
  lines: WritableSignal<DraftLine[]>;
}

/** Una copia mía, como línea: con el idioma que tiene, y si hay varios, el de siempre. */
export function lineOfMine(u: UserItemView, usual: string | null): DraftLine {
  const languages = Object.keys(u.languages ?? {});
  return draft({
    itemId: u.itemId,
    title: u.item?.title ?? '',
    detail: u.item?.detail,
    coverUrl: u.item?.coverUrl,
    card: u.item?.contentType === 'CARD',
    language: languages.length && !languages.includes(usual ?? '') ? languages[0] : usual,
  });
}

/**
 * Lo que tengo, para ponerlo en la mesa del modo feria de un toque (ADR-300): lo que llevo para vender,
 * lo primero. Cada toque suma una copia, hasta las que hay.
 */
@Component({
  selector: 'hc-fair-mine',
  imports: [
    CoverPlaceholder,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    SmallImage,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('fair.mine.title') }}</h2>
      <mat-dialog-content>
        <mat-form-field subscriptSizing="dynamic">
          <mat-label>{{ t('fair.mine.search') }}</mat-label>
          <mat-icon matPrefix aria-hidden="true">search</mat-icon>
          <input matInput #box [value]="q()" (input)="search(box.value)" autocomplete="off" />
        </mat-form-field>
        @if (loading()) {
          <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
        }
        @if (failed(); as key) {
          <p role="alert">
            {{ t(key) }} <button mat-button (click)="load()">{{ t('common.retry') }}</button>
          </p>
        } @else if (!items().length && !loading()) {
          <p>{{ t(q().trim() ? 'fair.mine.nothing' : 'fair.mine.empty') }}</p>
        }
        <ul>
          @for (u of items(); track u.itemId) {
            @let n = units().get(u.itemId) ?? 0;
            <li [class.on]="n">
              <button
                type="button"
                class="card"
                [disabled]="n >= u.quantity"
                (click)="add(u)"
                [attr.aria-label]="t('fair.mine.add', { title: u.item?.title })"
              >
                <span class="cover">
                  @if (u.item?.coverUrl; as src) {
                    <img [src]="src | smallImage" alt="" loading="lazy" />
                  } @else {
                    <hc-cover-placeholder icon="sell" />
                  }
                </span>
                <span class="title">{{ u.item?.title }}</span>
                @if (u.item?.detail) {
                  <small>{{ u.item?.detail }}</small>
                }
                <span class="foot">
                  <strong>{{ market(u) }}</strong>
                  @if (u.quantity > 1) {
                    <small>×{{ u.quantity }}</small>
                  }
                </span>
              </button>
              @if (n) {
                <button
                  type="button"
                  class="less"
                  (click)="less(u)"
                  [attr.aria-label]="t('fair.mine.less', { title: u.item?.title })"
                >
                  <mat-icon>remove</mat-icon>{{ n }}
                </button>
              }
            </li>
          }
        </ul>
        @if (items().length < total()) {
          <button mat-stroked-button class="next" [disabled]="loading()" (click)="load(true)">
            {{ t('catalog.more') }}
          </button>
        }
      </mat-dialog-content>
      <mat-dialog-actions>
        <button mat-flat-button mat-dialog-close>
          {{ t('fair.mine.done', { count: count() }) }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    mat-form-field {
      width: 100%;
      margin-top: 4px;
    }
    ul {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(100px, 1fr));
      gap: 8px;
      margin: 12px 0;
      padding: 0;
      list-style: none;
    }
    li {
      position: relative;
      min-width: 0;
    }
    .card {
      display: flex;
      flex-direction: column;
      gap: 2px;
      box-sizing: border-box;
      width: 100%;
      height: 100%;
      padding: 6px;
      border: 2px solid transparent;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container);
      color: inherit;
      font: var(--mat-sys-body-small);
      text-align: start;
      cursor: pointer;
      &:disabled {
        cursor: default;
      }
      &:focus-visible {
        outline: 2px solid var(--mat-sys-primary);
      }
    }
    .on .card {
      border-color: var(--mat-sys-primary);
    }
    .cover {
      position: relative;
      aspect-ratio: 5 / 7;
      overflow: hidden;
      border-radius: var(--hc-radius-sm);
      img {
        width: 100%;
        height: 100%;
        object-fit: contain;
      }
    }
    .less {
      position: absolute;
      top: 0;
      right: 0;
      display: flex;
      align-items: center;
      gap: 2px;
      min-height: 40px;
      padding: 0 10px 0 6px;
      border: 0;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-primary);
      color: var(--mat-sys-on-primary);
      font: var(--mat-sys-title-small);
      cursor: pointer;
    }
    .title {
      display: -webkit-box;
      -webkit-line-clamp: 2;
      -webkit-box-orient: vertical;
      overflow: hidden;
      font-weight: 600;
    }
    small {
      overflow: hidden;
      color: var(--mat-sys-on-surface-variant);
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .foot {
      display: flex;
      justify-content: space-between;
      margin-top: auto;
    }
    .next {
      display: block;
      margin: 0 auto;
    }
    mat-dialog-actions button {
      flex: 1;
      height: 48px;
    }
  `,
})
export class FairMine {
  private readonly api = inject(Api);
  private readonly language = inject(LanguageService);
  private readonly preferences = inject(RecordPreferences);
  private readonly data = inject<FairMineData>(MAT_DIALOG_DATA);

  protected readonly q = signal('');
  protected readonly items = signal<UserItemView[]>([]);
  protected readonly total = signal(0);
  protected readonly loading = signal(false);
  protected readonly failed = signal<string | null>(null);
  private asked = 0;
  private typing: ReturnType<typeof setTimeout> | null = null;

  /** Cuántas de cada una hay ya en la mesa. */
  protected readonly units = computed(() => {
    const all = new Map<string, number>();
    for (const l of this.data.lines()) {
      if (l.itemId) all.set(l.itemId, (all.get(l.itemId) ?? 0) + l.quantity);
    }
    return all;
  });
  protected readonly count = computed(() => [...this.units().values()].reduce((n, x) => n + x, 0));

  constructor() {
    void this.load();
  }

  protected market(u: UserItemView): string {
    const m = u.item?.market;
    return m?.amountCents == null
      ? '—'
      : money(m.amountCents, m.currency ?? 'EUR', this.language.current());
  }

  protected add(u: UserItemView): void {
    const line = this.data.lines().find((l) => l.itemId === u.itemId);
    if (line) this.change(line, line.quantity + 1);
    else {
      const usual = this.preferences.value().cardLanguage ?? null;
      this.data.lines.update((all) => [...all, lineOfMine(u, usual)]);
    }
  }

  protected less(u: UserItemView): void {
    const line = this.data.lines().find((l) => l.itemId === u.itemId);
    if (line) this.change(line, line.quantity - 1);
  }

  private change(line: DraftLine, quantity: number): void {
    this.data.lines.update((all) =>
      quantity > 0
        ? all.map((l) => (l === line ? { ...l, quantity } : l))
        : all.filter((l) => l !== line),
    );
  }

  protected search(value: string): void {
    this.q.set(value);
    if (this.typing) clearTimeout(this.typing);
    this.typing = setTimeout(() => void this.load(), 250);
  }

  protected async load(more = false): Promise<void> {
    const n = ++this.asked;
    this.loading.set(true);
    this.failed.set(null);
    try {
      const r = await this.api.invoke(listMyItems, {
        inCollection: true,
        hobby: this.data.hobby,
        section: this.data.section,
        q: this.q().trim() || undefined,
        sort: 'sale',
        page: more ? Math.floor(this.items().length / SIZE) : 0,
        size: SIZE,
      });
      if (n !== this.asked) return;
      this.items.update((all) => {
        const seen = new Set(more ? all.map((u) => u.itemId) : []);
        return more ? [...all, ...r.content.filter((u) => !seen.has(u.itemId))] : r.content;
      });
      this.total.set(r.totalElements);
    } catch (e) {
      if (n === this.asked) this.failed.set(problemKey(e));
    } finally {
      if (n === this.asked) this.loading.set(false);
    }
  }
}

export function openFairMine(dialog: MatDialog, data: FairMineData): void {
  dialog.open<FairMine, FairMineData>(FairMine, {
    data,
    width: '720px',
    maxWidth: '96vw',
    maxHeight: '88dvh',
    autoFocus: 'dialog',
  });
}
