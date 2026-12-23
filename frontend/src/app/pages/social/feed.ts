import { Component, effect, inject, signal } from '@angular/core';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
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
    MatButtonToggleModule,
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
      <mat-button-toggle-group
        class="scope"
        [value]="scope()"
        (change)="scope.set($event.value)"
        [attr.aria-label]="t('activity.scope.label')"
        hideSingleSelectionIndicator
      >
        <mat-button-toggle value="FRIENDS">{{ t('activity.scope.FRIENDS') }}</mat-button-toggle>
        <mat-button-toggle value="MINE">{{ t('activity.scope.MINE') }}</mat-button-toggle>
      </mat-button-toggle-group>
      <hc-hobby-chips [filter]="filter" />
      @if (filter.ready()) {
        <hc-activity-list [hobby]="filter.hobby() ?? undefined" [scope]="scope()" />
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
    .scope {
      margin-bottom: 12px;
    }
    .lead {
      color: var(--mat-sys-on-surface-variant);
      margin: 0 0 16px;
    }
  `,
})
export class Feed {
  /** Lo de los demás o lo mío: mezclado, lo propio tapaba a las amistades (ADR-193). */
  protected readonly scope = signal<'FRIENDS' | 'MINE'>('FRIENDS');
  private readonly counts = signal<HobbyCount[] | null>(null);
  /** Lo de un hobby cada vez; amistades y listas de varios, en «General» (ADR-192). */
  protected readonly filter = hobbyFilter({
    remember: 'mine',
    counts: this.counts,
    general: 'if-any',
  });

  constructor() {
    const api = inject(Api);
    // Se cuenta lo mismo que se enseña: lo de los demás o lo mío
    effect(() => {
      const scope = this.scope();
      const show = (c: HobbyCount[]) => scope === this.scope() && this.counts.set(c);
      api
        .invoke(countMyFeedByHobby, { scope })
        .then(show)
        .catch(() => show([]));
    });
  }
}
