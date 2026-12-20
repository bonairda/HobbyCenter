import { Component, computed, HostListener, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import {
  IsActiveMatchOptions,
  NavigationEnd,
  Router,
  RouterLink,
  RouterLinkActive,
  RouterOutlet,
} from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { filter, map, startWith } from 'rxjs';
import { NavigationService } from '../../core/navigation/navigation.service';
import { AdminCommand } from './admin-command';
import { adminPages, currentAdminPage } from './admin-nav';

/**
 * Panel de administración (ADR-086): menú lateral por áreas (grupos del menú ADMIN, definidos en
 * /admin/navigation), migas de pan, buscador del panel (Ctrl+K) y, en el móvil, el menú plegado
 * detrás del botón «Secciones».
 */
@Component({
  selector: 'hc-admin-layout',
  imports: [
    RouterOutlet,
    RouterLink,
    RouterLinkActive,
    MatButtonModule,
    MatIconModule,
    TranslocoDirective,
  ],
  template: `
    <div class="admin" *transloco="let t">
      <div class="bar">
        <button
          mat-stroked-button
          type="button"
          class="sections"
          [attr.aria-expanded]="menuOpen()"
          (click)="menuOpen.set(!menuOpen())"
        >
          <mat-icon>{{ menuOpen() ? 'close' : 'menu' }}</mat-icon>{{ t('admin.nav.sections') }}
        </button>
        <nav class="crumbs" [attr.aria-label]="t('admin.nav.breadcrumbs')">
          <ol>
            <li>
              <a routerLink="/admin">{{ t('admin.nav.root') }}</a>
            </li>
            @if (page(); as p) {
              @if (p.group) {
                <li>{{ p.group }}</li>
              }
              @if (p.route !== '/admin') {
                <li>
                  <a [routerLink]="p.route" aria-current="page">{{ p.label }}</a>
                </li>
              }
            }
          </ol>
        </nav>
        <button
          mat-icon-button
          type="button"
          class="find-small"
          (click)="openCommand()"
          [attr.aria-label]="t('admin.command.open')"
        >
          <mat-icon>search</mat-icon>
        </button>
      </div>
      <aside class="rail" [class.open]="menuOpen()">
        <button type="button" class="find" (click)="openCommand()">
          <mat-icon aria-hidden="true">search</mat-icon>
          <span>{{ t('admin.command.open') }}</span>
          <kbd aria-hidden="true">Ctrl K</kbd>
        </button>
        <nav [attr.aria-label]="t('admin.nav.title')">
          @for (entry of navigation.nav().admin; track entry.id) {
            @if (entry.route.startsWith('#')) {
              <h2 class="group">
                <mat-icon aria-hidden="true">{{ entry.icon || 'folder' }}</mat-icon>{{
                  entry.label
                }}
              </h2>
              <ul>
                @for (c of entry.children; track c.id) {
                  <li>
                    <a
                      [routerLink]="c.route"
                      routerLinkActive="active"
                      [routerLinkActiveOptions]="activeOn(c.route)"
                      ariaCurrentWhenActive="page"
                      (click)="menuOpen.set(false)"
                      >{{ c.label }}</a
                    >
                  </li>
                }
              </ul>
            } @else {
              <a
                class="top"
                [routerLink]="entry.route"
                routerLinkActive="active"
                [routerLinkActiveOptions]="{ exact: entry.route === '/admin' }"
                ariaCurrentWhenActive="page"
                (click)="menuOpen.set(false)"
              >
                <mat-icon aria-hidden="true">{{ entry.icon || 'tune' }}</mat-icon>{{ entry.label }}
              </a>
            }
          }
        </nav>
      </aside>
      <div class="body">
        <router-outlet />
      </div>
    </div>
  `,
  styles: `
    .admin {
      display: grid;
      grid-template-columns: 232px minmax(0, 1fr);
      grid-template-areas:
        'rail bar'
        'rail body';
      grid-template-rows: auto 1fr;
      column-gap: 24px;
      align-items: start;
    }
    .rail {
      grid-area: rail;
    }
    .bar {
      grid-area: bar;
    }
    .body {
      grid-area: body;
      min-width: 0;
    }
    .rail {
      position: sticky;
      top: 8px;
      max-height: calc(100vh - 96px);
      overflow: auto;
      padding: 4px 4px 16px 0;
    }
    .find {
      all: unset;
      box-sizing: border-box;
      display: flex;
      align-items: center;
      gap: 8px;
      width: 100%;
      padding: 8px 10px;
      margin-bottom: 12px;
      border-radius: var(--hc-radius-sm);
      cursor: pointer;
      border: 1px solid var(--mat-sys-outline-variant);
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-medium);
      span {
        flex: 1;
      }
      &:hover,
      &:focus-visible {
        background: var(--mat-sys-surface-container-high);
      }
      &:focus-visible {
        outline: 2px solid var(--mat-sys-primary);
      }
    }
    kbd {
      font: var(--mat-sys-label-small);
      padding: 1px 5px;
      border-radius: var(--hc-radius-sm);
      border: 1px solid var(--mat-sys-outline-variant);
    }
    .group {
      display: flex;
      align-items: center;
      gap: 8px;
      margin: 16px 0 4px;
      padding: 0 10px;
      font: var(--mat-sys-label-medium);
      text-transform: uppercase;
      letter-spacing: 0.04em;
      color: var(--mat-sys-on-surface-variant);
      mat-icon {
        font-size: 18px;
        width: 18px;
        height: 18px;
      }
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    .rail nav a {
      display: flex;
      align-items: center;
      gap: 8px;
      padding: 7px 10px 7px 36px;
      border-radius: var(--hc-control-radius);
      color: var(--mat-sys-on-surface);
      text-decoration: none;
      font: var(--mat-sys-body-medium);
      &.top {
        padding-left: 10px;
        font: var(--mat-sys-label-large);
      }
      &:hover {
        background: var(--mat-sys-surface-container-high);
      }
      &.active {
        background: var(--mat-sys-secondary-container);
        color: var(--mat-sys-on-secondary-container);
        font-weight: 600;
      }
      &:focus-visible {
        outline: 2px solid var(--mat-sys-primary);
        outline-offset: -2px;
      }
    }
    .bar {
      display: flex;
      align-items: center;
      gap: 12px;
      margin-bottom: 12px;
      min-height: 40px;
    }
    .sections,
    .find-small {
      display: none;
    }
    .crumbs {
      flex: 1;
      min-width: 0;
      ol {
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        list-style: none;
        margin: 0;
        padding: 0;
        font: var(--mat-sys-body-small);
        color: var(--mat-sys-on-surface-variant);
      }
      li + li::before {
        content: '›';
        margin: 0 8px;
      }
      a {
        color: inherit;
      }
      a[aria-current] {
        color: var(--mat-sys-on-surface);
        text-decoration: none;
      }
    }
    @media (max-width: 959.98px) {
      .admin {
        grid-template-columns: minmax(0, 1fr);
        grid-template-areas:
          'bar'
          'rail'
          'body';
      }
      .rail {
        display: none;
        position: static;
        max-height: none;
        padding: 0 0 12px;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
        margin-bottom: 4px;
        &.open {
          display: block;
        }
      }
      .sections,
      .find-small {
        display: inline-flex;
      }
      .crumbs {
        display: none;
      }
      .find {
        display: none;
      }
    }
  `,
})
export class AdminLayout {
  protected readonly navigation = inject(NavigationService);
  private readonly router = inject(Router);
  private readonly dialog = inject(MatDialog);
  private readonly routes = computed(() =>
    this.navigation.nav().admin.flatMap((e) => e.children.map((c) => c.route)),
  );

  /** Se marca también en sus fichas, salvo si otra entrada cuelga de ella (catálogo y revisión). */
  protected activeOn(route: string): IsActiveMatchOptions {
    const parent = this.routes().some((r) => r.startsWith(route + '/'));
    return {
      paths: parent ? 'exact' : 'subset',
      queryParams: 'ignored',
      matrixParams: 'ignored',
      fragment: 'ignored',
    };
  }
  protected readonly menuOpen = signal(false);

  private readonly url = toSignal(
    this.router.events.pipe(
      filter((e) => e instanceof NavigationEnd),
      map(() => this.router.url),
      startWith(this.router.url),
    ),
    { initialValue: this.router.url },
  );
  protected readonly page = computed(() =>
    currentAdminPage(adminPages(this.navigation.nav().admin), this.url()),
  );

  @HostListener('document:keydown', ['$event'])
  protected onKey(e: KeyboardEvent): void {
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
      e.preventDefault();
      this.openCommand();
    }
  }

  protected openCommand(): void {
    if (this.dialog.getDialogById('admin-command')) return;
    this.dialog.open(AdminCommand, {
      id: 'admin-command',
      position: { top: '12vh' },
      maxWidth: '92vw',
      autoFocus: 'first-tabbable',
      ariaLabel: 'Buscar en el panel',
    });
  }
}
