import { Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { MatTabsModule } from '@angular/material/tabs';
import { TranslocoDirective } from '@jsverse/transloco';
import { filter, map } from 'rxjs';
import { onDesktop } from '../../shared/screen';
import { isNativeApp } from '../../core/native/platform';

/** Cuatro grupos en vez de ocho pestañas; cada página conserva su dirección (ADR-114). */
const GROUPS: { key: string; pages: string[] }[] = [
  { key: 'profile', pages: ['profile'] },
  { key: 'accountGroup', pages: ['account', 'security', 'subscription'] },
  {
    key: 'preferences',
    // Los permisos de Android, solo dentro de la app (ADR-126)
    pages: ['appearance', 'record', 'notifications', 'privacy', ...(isNativeApp() ? ['app'] : [])],
  },
  { key: 'data', pages: ['data'] },
];

const ICONS: Record<string, string> = {
  profile: 'person',
  account: 'badge',
  security: 'shield',
  subscription: 'workspace_premium',
  appearance: 'palette',
  record: 'edit_note',
  notifications: 'notifications',
  privacy: 'visibility',
  app: 'smartphone',
  data: 'download',
};

@Component({
  selector: 'hc-settings-layout',
  imports: [
    RouterOutlet,
    RouterLink,
    RouterLinkActive,
    MatIconModule,
    MatTabsModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('settings.title') }}</h1>
      <div [class.split]="desktop()">
        @if (desktop()) {
          <!-- Con sitio, todas las páginas a la vista en vez de dos filas de pestañas (ADR-257) -->
          <nav class="menu" [attr.aria-label]="t('settings.title')">
            @for (g of groups; track g.key) {
              @if (g.pages.length > 1) {
                <span class="group">{{ t('settings.tabs.' + g.key) }}</span>
              }
              @for (page of g.pages; track page) {
                <a [routerLink]="page" routerLinkActive="active" ariaCurrentWhenActive="page"
                  ><mat-icon aria-hidden="true">{{ icons[page] }}</mat-icon
                  >{{ t('settings.tabs.' + page) }}</a
                >
              }
            }
          </nav>
        } @else {
          <nav mat-tab-nav-bar [tabPanel]="panel" mat-stretch-tabs="false">
            @for (g of groups; track g.key) {
              <a mat-tab-link [routerLink]="g.pages[0]" [active]="group()?.key === g.key">
                {{ t('settings.tabs.' + g.key) }}
              </a>
            }
          </nav>
        }
        <mat-tab-nav-panel #panel class="panel">
          @if (group(); as g) {
            @if (g.pages.length > 1 && !desktop()) {
              <nav class="pages" [attr.aria-label]="t('settings.tabs.' + g.key)">
                @for (page of g.pages; track page) {
                  <a [routerLink]="page" routerLinkActive="active" ariaCurrentWhenActive="page">{{
                    t('settings.tabs.' + page)
                  }}</a>
                }
              </nav>
            }
          }
          <router-outlet />
        </mat-tab-nav-panel>
      </div>
    </ng-container>
  `,
  styles: `
    .panel {
      display: block;
      padding-top: 20px;
    }
    .split {
      display: grid;
      grid-template-columns: 240px minmax(0, 760px);
      gap: 32px;
      align-items: start;
      .panel {
        padding-top: 0;
      }
    }
    .menu {
      position: sticky;
      top: 80px;
      display: flex;
      flex-direction: column;
      gap: 2px;
      padding: 8px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      .group {
        padding: 12px 12px 4px;
        font: var(--mat-sys-label-medium);
        color: var(--mat-sys-on-surface-variant);
      }
      a {
        display: flex;
        align-items: center;
        gap: 12px;
        min-height: 40px;
        padding: 0 12px;
        border-radius: var(--hc-control-radius);
        color: var(--mat-sys-on-surface);
        font: var(--mat-sys-label-large);
        text-decoration: none;
        &:hover {
          background: var(--mat-sys-surface-container-high);
        }
        &.active {
          background: var(--mat-sys-secondary-container);
          color: var(--mat-sys-on-secondary-container);
        }
      }
    }
    /* Páginas del grupo: un conmutador sencillo, con las esquinas de los controles */
    .pages {
      display: inline-flex;
      flex-wrap: wrap;
      gap: 4px;
      padding: 4px;
      margin-bottom: 20px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-surface-container);
      a {
        padding: 6px 14px;
        border-radius: var(--hc-control-radius);
        color: var(--mat-sys-on-surface-variant);
        font: var(--mat-sys-label-large);
        text-decoration: none;
        &:hover {
          color: var(--mat-sys-on-surface);
        }
        &.active {
          background: var(--mat-sys-surface);
          color: var(--mat-sys-primary);
          box-shadow: var(--mat-sys-level1);
        }
      }
    }
  `,
})
export class SettingsLayout {
  protected readonly groups = GROUPS;
  protected readonly icons = ICONS;
  protected readonly desktop = onDesktop();
  private readonly router = inject(Router);
  private readonly url = toSignal(
    this.router.events.pipe(
      filter((e) => e instanceof NavigationEnd),
      map(() => this.router.url),
    ),
    { initialValue: this.router.url },
  );
  protected readonly group = computed(() => {
    const page = /\/settings\/([a-z]+)/.exec(this.url())?.[1] ?? 'profile';
    return GROUPS.find((g) => g.pages.includes(page)) ?? null;
  });
}
