import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { AuthService } from '../../core/auth/auth.service';

/** Panel de administración. Cada fase añade sus secciones (Documentacion/06). */
@Component({
  selector: 'hc-admin-home',
  imports: [RouterLink, MatCardModule, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.title') }}</h1>
      <div class="grid">
        @if (auth.hasPermission('admin.user.read')) {
          <a class="tile" routerLink="users">
            <mat-card appearance="outlined">
              <mat-card-content>
                <mat-icon>group</mat-icon>
                <h2>{{ t('admin.users.title') }}</h2>
                <p>{{ t('admin.users.lead') }}</p>
              </mat-card-content>
            </mat-card>
          </a>
        }
      </div>
    </ng-container>
  `,
  styles: `
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
      gap: 16px;
    }
    .tile {
      text-decoration: none;
      color: inherit;
    }
    h2 {
      font: var(--mat-sys-title-medium);
      margin: 8px 0 4px;
    }
    p {
      color: var(--mat-sys-on-surface-variant);
      margin: 0;
    }
  `,
})
export class AdminHome {
  protected readonly auth = inject(AuthService);
}
