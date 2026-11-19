import { Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { NavigationService } from '../../core/navigation/navigation.service';

/** Resumen del panel: una tarjeta por sección del menú ADMIN a la que el usuario tiene acceso. */
@Component({
  selector: 'hc-admin-home',
  imports: [RouterLink, MatCardModule, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.title') }}</h1>
      <div class="grid">
        @for (item of sections(); track item.id) {
          <a class="tile" [routerLink]="item.route">
            <mat-card appearance="outlined">
              <mat-card-content>
                <mat-icon>{{ item.icon || 'tune' }}</mat-icon>
                <h2>{{ item.label }}</h2>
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
      grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
      gap: 16px;
    }
    .tile {
      text-decoration: none;
      color: inherit;
    }
    h2 {
      font: var(--mat-sys-title-medium);
      margin: 8px 0 0;
    }
  `,
})
export class AdminHome {
  private readonly navigation = inject(NavigationService);
  protected readonly sections = computed(() =>
    this.navigation.nav().admin.filter((i) => i.route !== '/admin'),
  );
}
