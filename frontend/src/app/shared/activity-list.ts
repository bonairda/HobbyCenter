import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../api/api';
import { getMyFeed } from '../api/fn/activity-controller/get-my-feed';
import { getUserActivity } from '../api/fn/activity-controller/get-user-activity';
import { ActivityPage } from '../api/models/activity-page';
import { ActivityView } from '../api/models/activity-view';
import { ActivityCard } from './activity-card';
import { EmptyState } from './states';

/**
 * Lista paginada por cursor: el feed propio (sin {@code username}) o la actividad de
 * un usuario.
 */
@Component({
  selector: 'hc-activity-list',
  imports: [
    MatButtonModule,
    MatProgressBarModule,
    RouterLink,
    TranslocoDirective,
    ActivityCard,
    EmptyState,
  ],
  template: `
    <ng-container *transloco="let t">
      <div class="list">
        @for (a of activities(); track a.id) {
          <hc-activity-card [activity]="a" (changed)="replace($event)" (removed)="remove($event)" />
        }
      </div>
      @if (loading()) {
        <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
      }
      @if (!loading() && activities().length === 0) {
        @if (username()) {
          <p class="empty">{{ t('activity.emptyUser') }}</p>
        } @else {
          <hc-empty-state
            icon="dynamic_feed"
            [title]="t(scope() === 'MINE' ? 'activity.emptyMine' : 'activity.emptyFeed')"
            [text]="scope() === 'MINE' ? '' : t('activity.emptyFeedText')"
          >
            @if (scope() !== 'MINE') {
              <a mat-flat-button routerLink="/friends">{{ t('activity.findPeople') }}</a>
              <a mat-button routerLink="/communities">{{ t('activity.findCommunities') }}</a>
            }
          </hc-empty-state>
        }
      }
      @if (cursor()) {
        <div class="more">
          <button mat-stroked-button (click)="load()" [disabled]="loading()">
            {{ t('activity.more') }}
          </button>
        </div>
      }
    </ng-container>
  `,
  styles: `
    /* En pantallas anchas, en columnas: sin media página vacía a la derecha */
    .list {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(440px, 100%), 1fr));
      gap: 12px;
    }
    .empty {
      color: var(--mat-sys-on-surface-variant);
      padding: 16px 0;
    }
    .more {
      display: flex;
      justify-content: center;
      margin: 16px 0;
    }
  `,
})
export class ActivityList {
  private readonly api = inject(Api);
  readonly username = input<string | undefined>();
  /** En el feed propio, solo lo de un hobby (o `general`; ADR-192). */
  readonly hobby = input<string | undefined>();
  /** En el feed propio: lo de los demás o lo mío. */
  readonly scope = input<'FRIENDS' | 'MINE' | undefined>();
  /** Lo que se está pidiendo: si cambia, lo que llegue de antes no cuenta. */
  private turn = 0;

  protected readonly activities = signal<ActivityView[]>([]);
  protected readonly cursor = signal<string | null>(null);
  protected readonly loading = signal(false);

  constructor() {
    effect(() => {
      this.username();
      this.hobby();
      this.scope();
      untracked(() => {
        this.turn++;
        this.activities.set([]);
        this.cursor.set(null);
        this.load();
      });
    });
  }

  protected load(): void {
    const username = this.username();
    const hobby = this.hobby();
    const turn = this.turn;
    const cursor = this.cursor() ?? undefined;
    this.loading.set(true);
    const call: Promise<ActivityPage> = username
      ? this.api.invoke(getUserActivity, { username, cursor, size: 20 })
      : this.api.invoke(getMyFeed, { hobby, scope: this.scope(), cursor, size: 20 });
    call
      .then((p) => {
        if (turn !== this.turn) return;
        this.activities.update((list) => [...list, ...p.content]);
        this.cursor.set(p.nextCursor ?? null);
      })
      .catch(() => turn === this.turn && this.cursor.set(null))
      .finally(() => turn === this.turn && this.loading.set(false));
  }

  protected replace(a: ActivityView): void {
    this.activities.update((list) => list.map((x) => (x.id === a.id ? a : x)));
  }

  protected remove(id: string): void {
    this.activities.update((list) => list.filter((x) => x.id !== id));
  }
}
