import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { ActivityList } from '../../shared/activity-list';

/** Feed de actividad (/feed): lo propio, seguidos y amigos. */
@Component({
  selector: 'hc-feed',
  imports: [RouterLink, MatButtonModule, MatIconModule, TranslocoDirective, ActivityList],
  template: `
    <ng-container *transloco="let t">
      <header class="head">
        <h1 class="page-title">{{ t('activity.title') }}</h1>
        <a mat-stroked-button routerLink="/friends"
          ><mat-icon>group</mat-icon>{{ t('friends.title') }}</a
        >
      </header>
      <p class="lead">{{ t('activity.lead') }}</p>
      <div class="column">
        <hc-activity-list />
      </div>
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
      margin: -8px 0 16px;
    }
    .column {
      max-width: 720px;
    }
  `,
})
export class Feed {}
