import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { countMyFeedByHobby } from '../../api/fn/activity-controller/count-my-feed-by-hobby';
import { HobbyCount } from '../../api/models/hobby-count';
import { HobbyChips, hobbyFilter } from '../../shared/hobby-filter';
import { ActivityList } from '../../shared/activity-list';

/** Feed de actividad (/feed): lo propio, seguidos y amigos. */
@Component({
  selector: 'hc-feed',
  imports: [
    RouterLink,
    MatButtonModule,
    MatIconModule,
    TranslocoDirective,
    ActivityList,
    HobbyChips,
  ],
  template: `
    <ng-container *transloco="let t">
      <header class="head">
        <h1 class="page-title">{{ t('activity.title') }}</h1>
        <a mat-stroked-button routerLink="/friends"
          ><mat-icon>group</mat-icon>{{ t('friends.title') }}</a
        >
      </header>
      <p class="lead">{{ t('activity.lead') }}</p>
      <hc-hobby-chips [filter]="filter" />
      @if (filter.ready()) {
        <hc-activity-list [hobby]="filter.hobby() ?? undefined" />
      }
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 12px;
      flex-wrap: wrap;
    }
    .lead {
      color: var(--mat-sys-on-surface-variant);
      margin: 0 0 16px;
    }
  `,
})
export class Feed {
  private readonly counts = signal<HobbyCount[] | null>(null);
  /** Lo de un hobby cada vez; amistades y listas de varios, en «General» (ADR-192). */
  protected readonly filter = hobbyFilter({
    remember: 'mine',
    counts: this.counts,
    general: 'if-any',
  });

  constructor() {
    inject(Api)
      .invoke(countMyFeedByHobby)
      .then((c) => this.counts.set(c))
      .catch(() => this.counts.set([]));
  }
}
