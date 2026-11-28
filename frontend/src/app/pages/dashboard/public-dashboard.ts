import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getDashboard } from '../../api/fn/dashboards-controller/get-dashboard';
import { DashboardView as DashboardModel } from '../../api/models/dashboard-view';
import { AuthService } from '../../core/auth/auth.service';
import { DashboardView } from './dashboard-view';

/** Dashboard público (/d/:id): visible si su dueño lo publica y su perfil es público (ADR-038). */
@Component({
  selector: 'hc-public-dashboard',
  imports: [
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    TranslocoDirective,
    DashboardView,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (notFound()) {
        <h1 class="page-title">{{ t('dashboard.notFound') }}</h1>
        <p class="lead">{{ t('dashboard.notFoundLead') }}</p>
      } @else if (dashboard(); as d) {
        <header class="head">
          <div>
            <h1 class="page-title">{{ d.name }}</h1>
            <p class="lead">
              {{ t('dashboard.by') }}
              <a [routerLink]="['/u', d.ownerUsername]">{{
                d.ownerDisplayName || '@' + d.ownerUsername
              }}</a>
              @if (d.hobbyName) {
                · <a [routerLink]="['/h', d.hobby]">{{ d.hobbyName }}</a>
              }
            </p>
          </div>
          @if (d.mine) {
            <a mat-stroked-button [routerLink]="['/dashboards', d.id]"
              ><mat-icon>edit</mat-icon>{{ t('dashboard.edit') }}</a
            >
          }
        </header>
        <hc-dashboard-view [dashboard]="d" />
      } @else {
        <mat-progress-bar mode="indeterminate" />
      }
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      gap: 16px;
      flex-wrap: wrap;
      margin-bottom: 8px;
    }
    .lead {
      color: var(--mat-sys-on-surface-variant);
      margin: -8px 0 8px;
    }
  `,
})
export class PublicDashboard {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  readonly id = input.required<string>();
  protected readonly dashboard = signal<DashboardModel | null>(null);
  protected readonly notFound = signal(false);

  constructor() {
    effect(() => {
      const id = this.id();
      this.auth.isAuthenticated();
      untracked(() => {
        this.notFound.set(false);
        this.api
          .invoke(getDashboard, { id })
          .then((d) => this.dashboard.set(d))
          .catch(() => this.notFound.set(true));
      });
    });
  }
}
