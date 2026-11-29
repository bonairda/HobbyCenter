import { Component } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { MatTabsModule } from '@angular/material/tabs';
import { TranslocoDirective } from '@jsverse/transloco';

@Component({
  selector: 'hc-settings-layout',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, MatTabsModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('settings.title') }}</h1>
      <nav mat-tab-nav-bar [tabPanel]="panel" mat-stretch-tabs="false">
        @for (tab of tabs; track tab) {
          <a
            mat-tab-link
            [routerLink]="tab"
            routerLinkActive
            #rla="routerLinkActive"
            [active]="rla.isActive"
          >
            {{ t('settings.tabs.' + tab) }}
          </a>
        }
      </nav>
      <mat-tab-nav-panel #panel class="panel">
        <router-outlet />
      </mat-tab-nav-panel>
    </ng-container>
  `,
  styles: `
    .panel {
      display: block;
      padding-top: 24px;
    }
  `,
})
export class SettingsLayout {
  protected readonly tabs = [
    'profile',
    'account',
    'security',
    'subscription',
    'privacy',
    'notifications',
    'appearance',
    'data',
  ];
}
