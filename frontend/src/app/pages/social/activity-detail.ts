import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { Router } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getActivity } from '../../api/fn/activity-controller/get-activity';
import { ActivityView } from '../../api/models/activity-view';
import { ActivityCard } from '../../shared/activity-card';
import { ActivityDay } from './activity-day';

/** Una actividad con sus comentarios y lo demás de ese día (/activity/:id), destino de las notificaciones. */
@Component({
  selector: 'hc-activity-detail',
  imports: [TranslocoDirective, ActivityCard, ActivityDay],
  template: `
    <ng-container *transloco="let t">
      @if (notFound()) {
        <h1>{{ t('notFound.title') }}</h1>
        <p>{{ t('activity.notFound') }}</p>
      } @else if (activity(); as a) {
        <div class="column">
          <hc-activity-card
            [activity]="a"
            [expanded]="true"
            (changed)="activity.set($event)"
            (removed)="back()"
          />
        </div>
        <hc-activity-day [activity]="a" />
      }
    </ng-container>
  `,
  styles: `
    .column {
      max-width: 720px;
    }
  `,
})
export class ActivityDetail {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  readonly id = input.required<string>();
  protected readonly activity = signal<ActivityView | null>(null);
  protected readonly notFound = signal(false);

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => {
        this.notFound.set(false);
        this.activity.set(null);
        this.api
          .invoke(getActivity, { id })
          .then((a) => this.activity.set(a))
          .catch(() => this.notFound.set(true));
      });
    });
  }

  protected back(): void {
    this.router.navigate(['/feed']);
  }
}
