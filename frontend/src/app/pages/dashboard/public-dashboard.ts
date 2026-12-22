import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { createDashboard } from '../../api/fn/dashboards-controller/create-dashboard';
import { getDashboard } from '../../api/fn/dashboards-controller/get-dashboard';
import { DashboardView as DashboardModel } from '../../api/models/dashboard-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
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
          @if (!d.mine && auth.isAuthenticated()) {
            <button mat-flat-button [disabled]="copying()" (click)="copy(d)">
              <mat-icon>content_copy</mat-icon>{{ t('dashboard.use') }}
            </button>
          }
          @if (d.mine) {
            <a mat-stroked-button [routerLink]="['/dashboards', d.id]"
              ><mat-icon>edit</mat-icon>{{ t('dashboard.edit') }}</a
            >
          }
        </header>
        <hc-dashboard-view [dashboard]="d" />
      } @else {
        <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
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
  protected readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly copying = signal(false);
  readonly id = input.required<string>();
  protected readonly dashboard = signal<DashboardModel | null>(null);
  protected readonly notFound = signal(false);

  /** Copia este panel a los míos, con mis datos (ADR-200), y lo abre para retocarlo. */
  protected async copy(d: DashboardModel): Promise<void> {
    this.copying.set(true);
    try {
      const mine = await this.api.invoke(createDashboard, { body: { name: d.name, copyOf: d.id } });
      this.snack.open(this.i18n.translate('dashboard.copied'), undefined, { duration: 4000 });
      await this.router.navigate(['/dashboards', mine.id]);
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    } finally {
      this.copying.set(false);
    }
  }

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
