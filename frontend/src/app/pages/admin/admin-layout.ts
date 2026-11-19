import { Component, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { MatTabsModule } from '@angular/material/tabs';
import { NavigationService } from '../../core/navigation/navigation.service';

/** Panel de administración: secciones del menú ADMIN (definidas en /admin/navigation). */
@Component({
  selector: 'hc-admin-layout',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, MatIconModule, MatTabsModule],
  template: `
    <nav mat-tab-nav-bar [tabPanel]="panel" mat-stretch-tabs="false" class="tabs">
      @for (item of navigation.nav().admin; track item.id) {
        <a
          mat-tab-link
          [routerLink]="item.route"
          routerLinkActive
          #rla="routerLinkActive"
          [routerLinkActiveOptions]="{ exact: item.route === '/admin' }"
          [active]="rla.isActive"
        >
          @if (item.icon) {
            <mat-icon class="icon">{{ item.icon }}</mat-icon>
          }
          {{ item.label }}
        </a>
      }
    </nav>
    <mat-tab-nav-panel #panel class="panel"><router-outlet /></mat-tab-nav-panel>
  `,
  styles: `
    .tabs {
      margin: -8px 0 16px;
    }
    .icon {
      margin-right: 6px;
    }
    .panel {
      display: block;
    }
  `,
})
export class AdminLayout {
  protected readonly navigation = inject(NavigationService);
}
