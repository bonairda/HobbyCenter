import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { HobbyChips, hobbyFilter, tallyBy } from '../../shared/hobby-filter';
import { Api } from '../../api/api';
import { createList } from '../../api/fn/lists-controller/create-list';
import { listMyLists } from '../../api/fn/lists-controller/list-my-lists';
import { listFollowingLists } from '../../api/fn/lists-controller/list-following-lists';
import { listSavedLists } from '../../api/fn/lists-controller/list-saved-lists';
import { listSharedLists } from '../../api/fn/lists-controller/list-shared-lists';
import { ListSummaryView } from '../../api/models/list-summary-view';
import { problemKey } from '../../core/errors/problem';

/**
 * Mis listas (/lists): crear y abrir; debajo, las que comparten conmigo (ADR-141), las que me he
 * guardado y las públicas de la gente que sigo (ADR-160).
 */
import { SkeletonGrid, EmptyState } from '../../shared/states';
@Component({
  selector: 'hc-my-lists',
  imports: [
    HobbyChips,
    SkeletonGrid,
    EmptyState,
    NgTemplateOutlet,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('lists.title') }}</h1>
      <form class="create" (submit)="$event.preventDefault(); create(name.value, priv.checked)">
        <mat-form-field subscriptSizing="dynamic">
          <mat-label>{{ t('lists.newName') }}</mat-label>
          <input #name matInput maxlength="100" required />
        </mat-form-field>
        @if (sources().length) {
          <mat-form-field subscriptSizing="dynamic">
            <mat-label>{{ t('listFill.startFrom') }}</mat-label>
            <mat-select multiple [value]="from()" (selectionChange)="from.set($event.value)">
              @for (l of sources(); track l.id) {
                <mat-option [value]="l.id">
                  {{ l.name }} · {{ t('lists.count', { count: l.itemCount }) }}
                </mat-option>
              }
            </mat-select>
          </mat-form-field>
        }
        <mat-checkbox #priv>{{ t('lists.private') }}</mat-checkbox>
        <button mat-flat-button type="submit">
          <mat-icon>add</mat-icon>{{ t('lists.create') }}
        </button>
      </form>
      <hc-hobby-chips [filter]="filter" general="hobbyFilter.several" />
      @if (!loaded()) {
        <hc-skeleton-grid [count]="4" layout="list" />
      } @else if (mineHere().length === 0) {
        <hc-empty-state
          icon="format_list_bulleted"
          [title]="t('lists.empty')"
          [text]="t('lists.emptyText')"
        />
      }
      <ng-container *ngTemplateOutlet="grid; context: { $implicit: mineHere() }" />
      @if (filter.only(shared(), hobbyOf); as list) {
        @if (list.length) {
          <h2>{{ t('listShare.sharedWithMe') }}</h2>
          <ng-container *ngTemplateOutlet="grid; context: { $implicit: list }" />
        }
      }
      @if (filter.only(saved(), hobbyOf); as list) {
        @if (list.length) {
          <h2>{{ t('lists.savedTitle') }}</h2>
          <ng-container *ngTemplateOutlet="grid; context: { $implicit: list }" />
        }
      }
      @if (filter.only(following(), hobbyOf); as list) {
        @if (list.length) {
          <h2>{{ t('lists.followingTitle') }}</h2>
          <ng-container *ngTemplateOutlet="grid; context: { $implicit: list }" />
        }
      }
      <ng-template #grid let-all>
        <div class="hc-rows">
          @for (l of asLists(all); track l.id) {
            <a
              class="hc-row"
              [routerLink]="
                l.set && l.hobby ? ['/h', l.hobby, 'lists', 'list:' + l.id] : ['/lists', l.id]
              "
            >
              <mat-icon class="hc-row-icon">{{
                l.set ? 'style' : l.visibility === 'PRIVATE' ? 'lock' : 'list'
              }}</mat-icon>
              <span class="hc-row-text">
                <strong>{{ l.name }}</strong>
                @if (l.description) {
                  <small>{{ l.description }}</small>
                }
                <small>{{ about(l) }}</small>
              </span>
              <mat-icon class="hc-row-go">chevron_right</mat-icon>
            </a>
          }
        </div>
      </ng-template>
    </ng-container>
  `,
  styles: `
    .create {
      display: flex;
      gap: 12px;
      align-items: center;
      flex-wrap: wrap;
      margin-bottom: 16px;
      mat-form-field {
        flex: 1;
        min-width: 220px;
        max-width: 400px;
      }
      @media (max-width: 599px) {
        mat-form-field {
          flex-basis: 100%;
          max-width: none;
        }
        button {
          margin-left: auto;
        }
      }
    }
    h2 {
      font: var(--mat-sys-title-large);
      margin: 24px 0 10px;
    }
    .lead {
      color: var(--mat-sys-on-surface-variant);
      margin: -4px 0 12px;
    }
  `,
})
export class MyLists implements OnInit {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  protected readonly lists = signal<ListSummaryView[]>([]);
  protected readonly shared = signal<ListSummaryView[]>([]);
  /** De otras personas, guardadas desde su enlace o su ficha (ADR-160). */
  protected readonly saved = signal<ListSummaryView[]>([]);
  /** Las públicas de la gente que sigo. */
  protected readonly following = signal<ListSummaryView[]>([]);
  protected readonly loaded = signal(false);
  protected readonly hobbyOf = (l: ListSummaryView) => l.hobby;
  /** Las de un hobby, o las que mezclan varios (ADR-192). */
  protected readonly filter = hobbyFilter({
    remember: 'mine',
    counts: computed(() =>
      this.loaded()
        ? tallyBy(
            [...this.lists(), ...this.shared(), ...this.saved(), ...this.following()],
            this.hobbyOf,
          )
        : null,
    ),
    general: 'if-any',
  });
  protected readonly mineHere = computed(() => this.filter.only(this.lists(), this.hobbyOf));
  /** Listas con algo dentro, mías o compartidas, de las que puede partir la nueva (ADR-146). */
  protected readonly sources = computed(() =>
    [...this.lists(), ...this.shared(), ...this.saved()].filter((l) => l.itemCount > 0),
  );
  protected readonly from = signal<string[]>([]);

  /** Lo que se dice de una lista, en una línea: de quién es, cuánto lleva y con quién se comparte. */
  protected about(l: ListSummaryView): string {
    const t = (key: string, params = {}) => this.transloco.translate<string>(key, params);
    return [
      l.ownerUsername && `${t('lists.by')} ${l.ownerDisplayName || '@' + l.ownerUsername}`,
      l.ownerUsername &&
        this.shared().includes(l) &&
        t(l.canEdit ? 'listShare.youCanEdit' : 'listShare.canSee'),
      t('lists.count', { count: l.itemCount }),
      l.ranked && t('lists.ranked'),
      l.set && t('lists.isSet'),
      l.sharedWith && t('listShare.sharedWith', { count: l.sharedWith }),
    ]
      .filter(Boolean)
      .join(' · ');
  }
  /** Tipo de lo que recibe la plantilla de la rejilla. */
  protected readonly asLists = (all: unknown) => all as ListSummaryView[];

  ngOnInit(): void {
    this.api.invoke(listMyLists, {}).then((l) => {
      this.lists.set(l);
      this.loaded.set(true);
    });
    this.api
      .invoke(listSharedLists, {})
      .then((l) => this.shared.set(l))
      .catch(() => undefined);
    this.api
      .invoke(listSavedLists, {})
      .then((l) => this.saved.set(l))
      .catch(() => undefined);
    this.api
      .invoke(listFollowingLists, {})
      .then((l) => this.following.set(l))
      .catch(() => undefined);
  }

  protected create(name: string, isPrivate: boolean): void {
    if (!name.trim()) return;
    this.api
      .invoke(createList, {
        from: this.from(),
        body: { name: name.trim(), ranked: false, visibility: isPrivate ? 'PRIVATE' : 'PUBLIC' },
      })
      .then((l) => this.router.navigate(['/lists', l.id]))
      .catch((e) =>
        this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 }),
      );
  }
}
