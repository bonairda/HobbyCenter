import { distinction } from '../../../shared/distinction';
import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import {
  MatAutocompleteModule,
  MatAutocompleteSelectedEvent,
} from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { HobbyChips, hobbyFilter } from '../../../shared/hobby-filter';
import { Api } from '../../../api/api';
import { autocompleteItems } from '../../../api/fn/items-controller/autocomplete-items';
import { countPendingItems } from '../../../api/fn/admin-items-controller/count-pending-items';
import { PendingCountView } from '../../../api/models/pending-count-view';
import { listPendingItems } from '../../../api/fn/admin-items-controller/list-pending-items';
import { listSimilarItems } from '../../../api/fn/item-scan-controller/list-similar-items';
import { getItem } from '../../../api/fn/items-controller/get-item';
import { listItemProposers } from '../../../api/fn/reports-controller/list-item-proposers';
import { mergeItem } from '../../../api/fn/admin-items-controller/merge-item';
import { publishItem } from '../../../api/fn/admin-items-controller/publish-item';
import { rejectItem } from '../../../api/fn/admin-items-controller/reject-item';
import { ItemCardView } from '../../../api/models/item-card-view';
import { ItemSuggestionView } from '../../../api/models/item-suggestion-view';
import { LanguageService } from '../../../core/i18n/language.service';
import { problemKey } from '../../../core/errors/problem';
import { Dialogs } from '../../../shared/dialogs';
import { EmptyState } from '../../../shared/states';

const SIZE = 20;

/**
 * Cola de revisión de propuestas (/admin/items/pending?hobby=&section=), de un hobby cada vez y las
 * más antiguas primero.
 */
@Component({
  selector: 'hc-admin-pending',
  imports: [
    EmptyState,
    HobbyChips,
    DatePipe,
    RouterLink,
    MatAutocompleteModule,
    MatButtonModule,
    MatCardModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.pending.title') }}</h1>
      <p class="lead">{{ t('admin.pending.lead', { count: everything() }) }}</p>
      <hc-hobby-chips [filter]="filter" />
      @if (loaded() && items().length === 0) {
        <hc-empty-state icon="task_alt" [title]="t('admin.pending.empty')" />
      }
      @for (item of items(); track item.id) {
        <mat-card appearance="outlined" class="row">
          <mat-card-content>
            <div class="main">
              @if (item.coverUrl) {
                <img [src]="item.coverUrl" alt="" />
              }
              <div>
                <a class="title" [routerLink]="['/h', item.hobby, 'items', item.id]">{{
                  item.title
                }}</a>
                <div class="meta">
                  {{ item.contentTypeName }} ·
                  {{ item.createdAt | date: 'short' : undefined : language.current() }}
                  @if (authors()[item.id]; as who) {
                    · {{ t('admin.pending.by') }} <a [routerLink]="['/u', who]">&#64;{{ who }}</a>
                  }
                </div>
                @if (about()[item.id]; as text) {
                  <p class="about">{{ text }}</p>
                }
                @if (similar()[item.id]?.length) {
                  <div class="similar">
                    <mat-icon inline>content_copy</mat-icon> {{ t('admin.pending.similar') }}
                    @for (s of similar()[item.id]; track s.id) {
                      <span class="dup">
                        <a [routerLink]="['/h', s.hobby, 'items', s.id]" target="_blank">{{
                          s.title
                        }}</a>
                        @if (distinction(s); as d) {
                          <small>({{ d }})</small>
                        }
                        <button mat-button (click)="mergeInto(item, s)">
                          {{ t('admin.pending.mergeHere') }}
                        </button>
                      </span>
                    }
                  </div>
                }
              </div>
            </div>
            <div class="actions">
              <button mat-flat-button (click)="publish(item)">
                <mat-icon>check</mat-icon>{{ t('moderation.publish') }}
              </button>
              <mat-form-field subscriptSizing="dynamic" class="reason">
                <mat-label>{{ t('moderation.reason') }}</mat-label>
                <input #reason matInput maxlength="500" />
              </mat-form-field>
              <button mat-button (click)="reject(item, reason.value)">
                <mat-icon>block</mat-icon>{{ t('moderation.reject') }}
              </button>
              <mat-form-field subscriptSizing="dynamic" class="merge">
                <mat-label>{{ t('moderation.mergeInto') }}</mat-label>
                <input
                  matInput
                  [matAutocomplete]="auto"
                  (input)="suggest(item, $any($event.target).value)"
                />
                <mat-autocomplete #auto="matAutocomplete" (optionSelected)="merge(item, $event)">
                  @for (s of suggestions(); track s.id) {
                    @if (s.id !== item.id) {
                      <mat-option [value]="s">{{ s.title }}</mat-option>
                    }
                  }
                </mat-autocomplete>
              </mat-form-field>
            </div>
          </mat-card-content>
        </mat-card>
      }
      @if (items().length < total()) {
        <div class="more">
          <button mat-stroked-button (click)="more()" [disabled]="loading()">
            {{ t('catalog.more') }} ({{ items().length }}/{{ total() }})
          </button>
        </div>
      }
    </ng-container>
  `,
  styles: `
    .more {
      display: flex;
      justify-content: center;
      margin: 16px 0;
    }
    .similar {
      margin-top: 4px;
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-tertiary);
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 4px 8px;
    }
    .lead {
      color: var(--mat-sys-on-surface-variant);
      margin: -8px 0 16px;
    }
    .row {
      margin-bottom: 12px;
    }
    .main {
      display: flex;
      gap: 12px;
      align-items: center;
      img {
        width: 48px;
        height: 64px;
        object-fit: contain;
        border-radius: var(--hc-radius-sm);
      }
    }
    .title {
      font: var(--mat-sys-title-medium);
      color: inherit;
    }
    .meta {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .about {
      margin: 4px 0 0;
      max-width: 70ch;
      display: -webkit-box;
      -webkit-line-clamp: 4;
      -webkit-box-orient: vertical;
      overflow: hidden;
      white-space: pre-line;
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      align-items: center;
      margin-top: 12px;
    }
    .reason,
    .merge {
      width: 220px;
    }
  `,
})
export class AdminPending {
  protected readonly distinction = distinction;
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  protected readonly language = inject(LanguageService);
  private readonly dialogs = inject(Dialogs);

  private readonly counts = signal<PendingCountView[] | null>(null);
  protected readonly everything = computed(() =>
    (this.counts() ?? []).reduce((n, c) => n + c.count, 0),
  );
  /** Hobby (y juego, en las cartas), con sus propuestas por revisar (ADR-192). */
  protected readonly filter = hobbyFilter({
    remember: 'admin',
    counts: this.counts,
    all: true,
    sections: true,
  });
  protected readonly items = signal<ItemCardView[]>([]);
  protected readonly total = signal(0);
  protected readonly loaded = signal(false);
  protected readonly loading = signal(false);
  private page = 0;
  protected readonly suggestions = signal<ItemSuggestionView[]>([]);
  protected readonly similar = signal<Record<string, ItemCardView[]>>({});
  /** Quién propuso cada una y lo que escribió. */
  protected readonly authors = signal<Record<string, string>>({});
  protected readonly about = signal<Record<string, string>>({});
  private debounce: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    this.recount();
    effect(() => {
      this.filter.section();
      if (this.filter.hobby()) untracked(() => this.load(0));
    });
  }

  private recount(): void {
    this.api
      .invoke(countPendingItems)
      .then((c) => this.counts.set(c))
      .catch(() => this.counts.set(this.counts() ?? []));
  }

  protected more(): void {
    this.load(this.page + 1);
  }

  private load(page: number): void {
    const scope = { hobby: this.filter.hobby() ?? '', section: this.filter.section() };
    this.loading.set(true);
    const request = this.api.invoke(listPendingItems, { ...scope, page, size: SIZE }).then((p) => {
      // Se ha elegido otro mientras llegaba
      if (scope.hobby !== this.filter.hobby() || scope.section !== this.filter.section()) return;
      const before = page ? this.items() : [];
      this.page = page;
      this.items.set([...before, ...p.content.filter((i) => !before.some((b) => b.id === i.id))]);
      this.total.set(p.totalElements);
      this.loaded.set(true);
      this.authorsOf(p.content);
      // Posibles duplicados de cada propuesta (mismo tipo, título parecido; ADR-064)
      for (const item of p.content) {
        this.api
          .invoke(listSimilarItems, { id: item.id })
          .then((list) => this.similar.update((m) => ({ ...m, [item.id]: list })))
          .catch(() => undefined);
        this.api
          .invoke(getItem, { id: item.id })
          .then((d) => this.about.update((m) => ({ ...m, [item.id]: d.description ?? '' })))
          .catch(() => undefined);
      }
    });
    request
      .catch((e) =>
        this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 }),
      )
      .finally(() => this.loading.set(false));
  }

  private authorsOf(items: ItemCardView[]): void {
    if (!items.length) return;
    this.api
      .invoke(listItemProposers, { ids: items.map((i) => i.id) })
      .then((list) =>
        this.authors.update((m) => ({
          ...m,
          ...Object.fromEntries(list.map((a) => [a.itemId, a.username])),
        })),
      )
      .catch(() => undefined);
  }

  protected publish(item: ItemCardView): void {
    this.done(this.api.invoke(publishItem, { id: item.id }), 'moderation.published');
  }

  protected reject(item: ItemCardView, reason: string): void {
    this.done(
      this.api.invoke(rejectItem, { id: item.id, body: { reason: reason.trim() || undefined } }),
      'moderation.rejected',
    );
  }

  protected suggest(item: ItemCardView, value: string): void {
    clearTimeout(this.debounce);
    this.debounce = setTimeout(() => {
      if (value.trim().length < 2) {
        this.suggestions.set([]);
        return;
      }
      this.api
        .invoke(autocompleteItems, { q: value.trim(), hobby: item.hobby, limit: 10 })
        .then((s) => this.suggestions.set(s.filter((x) => x.contentType === item.contentType)));
    }, 200);
  }

  protected async merge(item: ItemCardView, event: MatAutocompleteSelectedEvent): Promise<void> {
    await this.mergeInto(item, event.option.value as ItemSuggestionView);
  }

  protected async mergeInto(
    item: ItemCardView,
    target: { id: string; title: string },
  ): Promise<void> {
    if (
      !(await this.dialogs.confirm(
        this.transloco.translate('moderation.mergeConfirm', {
          title: item.title,
          target: target.title,
        }),
      ))
    )
      return;
    this.done(
      this.api.invoke(mergeItem, { id: item.id, body: { targetId: target.id } }),
      'moderation.merged',
    );
  }

  private done(request: Promise<unknown>, key: string): void {
    request
      .then(() => {
        this.snack.open(this.transloco.translate(key), undefined, { duration: 3000 });
        this.recount();
        this.load(0);
      })
      .catch((e) =>
        this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 }),
      );
  }
}
