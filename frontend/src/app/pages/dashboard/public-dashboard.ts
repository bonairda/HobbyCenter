import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { createDashboard } from '../../api/fn/dashboards-controller/create-dashboard';
import { clearDashboardRating } from '../../api/fn/dashboards-controller/clear-dashboard-rating';
import { getDashboard } from '../../api/fn/dashboards-controller/get-dashboard';
import { rateDashboard } from '../../api/fn/dashboards-controller/rate-dashboard';
import { DashboardView as DashboardModel } from '../../api/models/dashboard-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { ShareButton } from '../../shared/share-button';
import { Stars } from '../shop/shop-bits';
import { DashboardView } from './dashboard-view';

/** Dashboard público (/d/:id): visible si su dueño lo publica y su perfil es público (ADR-038). */
@Component({
  selector: 'hc-public-dashboard',
  imports: [
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatIconModule,
    MatProgressBarModule,
    ShareButton,
    TranslocoDirective,
    DashboardView,
    Stars,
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
            <div class="rating">
              <hc-stars [value]="d.rating.average" />
              <span class="lead">{{
                d.rating.count
                  ? d.rating.average + ' · ' + t('dashboard.votes', { count: d.rating.count })
                  : t('dashboard.noVotes')
              }}</span>
            </div>
            @if (!d.mine && auth.isAuthenticated()) {
              <div class="rating" role="group" [attr.aria-label]="t('dashboard.rate')">
                <span>{{ t('dashboard.rate') }}</span>
                <hc-stars [value]="d.rating.mine" [pickable]="true" (picked)="rate(d, $event)" />
                @if (d.rating.mine) {
                  <button mat-button type="button" (click)="rate(d, null)">
                    {{ t('dashboard.unrate') }}
                  </button>
                }
              </div>
            }
          </div>
          <hc-share-button [title]="d.name" [path]="'/d/' + d.id" />
          @if (d.myCopy) {
            <a mat-flat-button [routerLink]="['/dashboards', d.myCopy]">
              <mat-icon>dashboard</mat-icon>{{ t('dashboard.openCopy') }}
            </a>
          } @else if (!d.mine && auth.isAuthenticated()) {
            <button mat-flat-button [disabled]="copying()" (click)="copy(d)">
              <mat-icon>bookmark_add</mat-icon>{{ t('dashboard.saveMine') }}
            </button>
          }
          @if (d.mine) {
            <a mat-stroked-button [routerLink]="['/dashboards', d.id]"
              ><mat-icon>edit</mat-icon>{{ t('dashboard.edit') }}</a
            >
          }
        </header>
        @if (!d.mine && auth.isAuthenticated()) {
          <mat-button-toggle-group
            class="whose"
            [value]="withMyData()"
            (change)="withMyData.set($event.value)"
            [attr.aria-label]="t('dashboard.whose')"
            hideSingleSelectionIndicator
          >
            <mat-button-toggle [value]="true">{{ t('dashboard.withMine') }}</mat-button-toggle>
            <mat-button-toggle [value]="false">{{
              t('dashboard.withTheirs', { name: d.ownerDisplayName || d.ownerUsername })
            }}</mat-button-toggle>
          </mat-button-toggle-group>
        }
        <hc-dashboard-view
          [dashboard]="d"
          [withMyData]="!d.mine && auth.isAuthenticated() && withMyData()"
        />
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
    .whose {
      margin-bottom: 16px;
    }
    .rating {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 4px 8px;
      .lead {
        margin: 0;
      }
    }
  `,
})
export class PublicDashboard {
  private readonly api = inject(Api);
  protected readonly auth = inject(AuthService);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly copying = signal(false);
  /** Se empieza viendo el panel con lo mío: lo del dueño puede ser privado (ADR-264). */
  protected readonly withMyData = signal(true);
  readonly id = input.required<string>();
  protected readonly dashboard = signal<DashboardModel | null>(null);
  protected readonly notFound = signal(false);

  /** Copia este panel a los míos, con mis datos (ADR-200). */
  protected async copy(d: DashboardModel): Promise<void> {
    this.copying.set(true);
    try {
      const mine = await this.api.invoke(createDashboard, { body: { name: d.name, copyOf: d.id } });
      this.snack.open(this.i18n.translate('dashboard.copied'), undefined, { duration: 4000 });
      this.dashboard.update((x) => (x?.id === d.id ? { ...x, myCopy: mine.id } : x));
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    } finally {
      this.copying.set(false);
    }
  }

  /** Pone, cambia o quita (null) mi valoración (ADR-262). */
  protected async rate(d: DashboardModel, stars: number | null): Promise<void> {
    try {
      const rating = stars
        ? await this.api.invoke(rateDashboard, { id: d.id, body: { stars } })
        : await this.api.invoke(clearDashboardRating, { id: d.id });
      this.dashboard.update((x) => (x?.id === d.id ? { ...x, rating } : x));
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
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
