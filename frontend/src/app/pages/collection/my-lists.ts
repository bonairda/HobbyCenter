import { Component, inject, OnInit, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { createList } from '../../api/fn/lists-controller/create-list';
import { listMyLists } from '../../api/fn/lists-controller/list-my-lists';
import { ListSummaryView } from '../../api/models/list-summary-view';
import { problemKey } from '../../core/errors/problem';

/** Mis listas (/lists): crear y abrir. */
import { SkeletonGrid, EmptyState } from '../../shared/states';
@Component({
  selector: 'hc-my-lists',
  imports: [
    SkeletonGrid,
    EmptyState,
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('lists.title') }}</h1>
      <form
        class="create"
        (submit)="$event.preventDefault(); create(name.value, priv.checked); name.value = ''"
      >
        <mat-form-field subscriptSizing="dynamic">
          <mat-label>{{ t('lists.newName') }}</mat-label>
          <input #name matInput maxlength="100" required />
        </mat-form-field>
        <mat-checkbox #priv>{{ t('lists.private') }}</mat-checkbox>
        <button mat-flat-button type="submit">
          <mat-icon>add</mat-icon>{{ t('lists.create') }}
        </button>
      </form>
      @if (!loaded()) {
        <hc-skeleton-grid [count]="4" layout="list" />
      } @else if (lists().length === 0) {
        <hc-empty-state
          icon="format_list_bulleted"
          [title]="t('lists.empty')"
          [text]="t('lists.emptyText')"
        />
      }
      <div class="grid">
        @for (l of lists(); track l.id) {
          <a
            class="tile"
            [routerLink]="
              l.set && l.hobby ? ['/h', l.hobby, 'sets', 'list:' + l.id] : ['/lists', l.id]
            "
          >
            <mat-card appearance="outlined">
              <mat-card-content>
                <div class="name">
                  <mat-icon>{{
                    l.set ? 'style' : l.visibility === 'PRIVATE' ? 'lock' : 'list'
                  }}</mat-icon>
                  <strong>{{ l.name }}</strong>
                </div>
                @if (l.description) {
                  <p class="desc">{{ l.description }}</p>
                }
                <p class="meta">
                  {{ t('lists.count', { count: l.itemCount })
                  }}{{ l.ranked ? ' · ' + t('lists.ranked') : ''
                  }}{{ l.set ? ' · ' + t('lists.isSet') : '' }}
                </p>
              </mat-card-content>
            </mat-card>
          </a>
        }
      </div>
    </ng-container>
  `,
  styles: `
    .create {
      display: flex;
      gap: 12px;
      align-items: center;
      flex-wrap: wrap;
      margin-bottom: 24px;
      mat-form-field {
        flex: 1;
        min-width: 220px;
        max-width: 400px;
      }
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
      gap: 12px;
    }
    .tile {
      text-decoration: none;
      color: inherit;
    }
    .name {
      display: flex;
      gap: 8px;
      align-items: center;
    }
    .desc,
    .meta {
      color: var(--mat-sys-on-surface-variant);
      margin: 6px 0 0;
    }
  `,
})
export class MyLists implements OnInit {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  protected readonly lists = signal<ListSummaryView[]>([]);
  protected readonly loaded = signal(false);

  ngOnInit(): void {
    this.api.invoke(listMyLists, {}).then((l) => {
      this.lists.set(l);
      this.loaded.set(true);
    });
  }

  protected create(name: string, isPrivate: boolean): void {
    if (!name.trim()) return;
    this.api
      .invoke(createList, {
        body: { name: name.trim(), ranked: false, visibility: isPrivate ? 'PRIVATE' : 'PUBLIC' },
      })
      .then((l) => this.router.navigate(['/lists', l.id]))
      .catch((e) =>
        this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 }),
      );
  }
}
