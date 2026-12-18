import { distinction } from '../../../shared/distinction';
import { Component, inject, OnInit, signal } from '@angular/core';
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
import { Api } from '../../../api/api';
import { autocompleteItems } from '../../../api/fn/items-controller/autocomplete-items';
import { listPendingItems } from '../../../api/fn/admin-items-controller/list-pending-items';
import { listSimilarItems } from '../../../api/fn/item-scan-controller/list-similar-items';
import { mergeItem } from '../../../api/fn/admin-items-controller/merge-item';
import { publishItem } from '../../../api/fn/admin-items-controller/publish-item';
import { rejectItem } from '../../../api/fn/admin-items-controller/reject-item';
import { ItemCardView } from '../../../api/models/item-card-view';
import { ItemSuggestionView } from '../../../api/models/item-suggestion-view';
import { LanguageService } from '../../../core/i18n/language.service';
import { problemKey } from '../../../core/errors/problem';
import { Dialogs } from '../../../shared/dialogs';

/** Cola de revisión de propuestas (/admin/items/pending), las más antiguas primero. */
import { EmptyState } from '../../../shared/states';
@Component({
  selector: 'hc-admin-pending',
  imports: [
    EmptyState,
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
      <p class="lead">{{ t('admin.pending.lead', { count: total() }) }}</p>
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
                  {{ item.hobby }} · {{ item.contentTypeName }} ·
                  {{ item.createdAt | date: 'short' : undefined : language.current() }}
                </div>
                @if (similar()[item.id]?.length) {
                  <div class="similar">
                    <mat-icon inline>content_copy</mat-icon> {{ t('admin.pending.similar') }}
                    @for (s of similar()[item.id]; track s.id) {
                      <span class="dup">
                        <a [routerLink]="['/h', s.hobby, 'items', s.id]" target="_blank">{{
                          s.title
                        }}</a>
                        @if (distinction(s); as d) {
                          <small>{{ d }}</small>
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
    </ng-container>
  `,
  styles: `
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
export class AdminPending implements OnInit {
  protected readonly distinction = distinction;
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  protected readonly language = inject(LanguageService);
  private readonly dialogs = inject(Dialogs);

  protected readonly items = signal<ItemCardView[]>([]);
  protected readonly total = signal(0);
  protected readonly loaded = signal(false);
  protected readonly suggestions = signal<ItemSuggestionView[]>([]);
  protected readonly similar = signal<Record<string, ItemCardView[]>>({});
  private debounce: ReturnType<typeof setTimeout> | undefined;

  ngOnInit(): void {
    this.load();
  }

  private load(): void {
    this.api.invoke(listPendingItems, { size: 50 }).then((p) => {
      this.items.set(p.content);
      this.total.set(p.totalElements);
      this.loaded.set(true);
      // Posibles duplicados de cada propuesta (mismo tipo, título parecido; ADR-064)
      for (const item of p.content) {
        this.api
          .invoke(listSimilarItems, { id: item.id })
          .then((list) => this.similar.update((m) => ({ ...m, [item.id]: list })))
          .catch(() => undefined);
      }
    });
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
        this.load();
      })
      .catch((e) =>
        this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 }),
      );
  }
}
