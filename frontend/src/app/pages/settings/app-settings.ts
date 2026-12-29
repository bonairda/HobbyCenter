import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { TranslocoDirective } from '@jsverse/transloco';
import { ScanLink } from '../../shared/scan/scan-link';
import type { AppPermission, AppPermissions } from '../../core/native/app-tools';

const ITEMS: { key: AppPermission; icon: string }[] = [
  { key: 'notifications', icon: 'notifications' },
  { key: 'camera', icon: 'photo_camera' },
  { key: 'network', icon: 'wifi' },
  { key: 'location', icon: 'location_on' },
];

/**
 * Permisos de la app Android (/settings/app, ADR-126): para qué es cada uno, cómo está y un botón
 * para darlo. Uno denegado solo se cambia en los ajustes de Android, así que el botón los abre.
 */
@Component({
  selector: 'hc-app-settings',
  imports: [RouterLink, MatButtonModule, MatIconModule, MatSlideToggleModule, TranslocoDirective],
  host: { '(document:visibilitychange)': 'load()' },
  template: `
    <ng-container *transloco="let t">
      <h2>{{ t('settings.app.title') }}</h2>
      @if (touch) {
        <mat-slide-toggle [checked]="!!link.on()" (change)="link.set($event.checked)">{{
          t('scan.link.toggle')
        }}</mat-slide-toggle>
      }
      @if (unavailable()) {
        <p role="status">{{ t('settings.app.unavailable') }}</p>
      }
      @if (states(); as all) {
        <ul>
          @for (item of items; track item.key) {
            <li>
              <mat-icon aria-hidden="true">{{ item.icon }}</mat-icon>
              <div class="info">
                <strong>{{ t('settings.app.' + item.key) }}</strong>
                <span class="muted">{{ t('settings.app.' + item.key + 'Use') }}</span>
              </div>
              @if (!all[item.key]) {
                <span class="muted">{{ t('settings.app.old') }}</span>
              } @else if (all[item.key] === 'granted') {
                <span class="ok"
                  ><mat-icon aria-hidden="true">check</mat-icon
                  >{{ t('settings.app.granted') }}</span
                >
              } @else {
                <button mat-stroked-button (click)="allow(item.key)">
                  {{ t(all[item.key] === 'denied' ? 'settings.app.open' : 'settings.app.allow') }}
                </button>
              }
            </li>
          }
        </ul>
        <a mat-button routerLink="/settings/notifications">{{ t('settings.app.choose') }}</a>
      }
    </ng-container>
  `,
  styles: `
    h2 {
      font: var(--mat-sys-title-large);
      margin: 0 0 4px;
    }
    .lead,
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    ul {
      list-style: none;
      margin: 16px 0;
      padding: 0;
      max-width: 640px;
    }
    li {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 16px;
      padding: 16px 0;
      border-top: 1px solid var(--mat-sys-outline-variant);
    }
    .info {
      flex: 1 1 200px;
      display: flex;
      flex-direction: column;
    }
    .ok {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      color: var(--mat-sys-primary);
    }
  `,
})
export class AppSettings {
  protected readonly touch = matchMedia('(pointer: coarse)').matches;
  protected readonly link = inject(ScanLink);
  protected readonly items = ITEMS;
  protected readonly states = signal<AppPermissions | null>(null);
  /** En un navegador, o con un APK anterior a este apartado. */
  protected readonly unavailable = signal(false);

  constructor() {
    void this.load();
  }

  /** También al volver de los ajustes de Android. */
  protected async load(): Promise<void> {
    try {
      const { AppTools } = await import('../../core/native/app-tools');
      this.states.set(await AppTools.permissions());
      this.unavailable.set(false);
    } catch {
      this.unavailable.set(true);
    }
  }

  protected async allow(key: AppPermission): Promise<void> {
    const { AppTools } = await import('../../core/native/app-tools');
    if (this.states()?.[key] === 'denied') {
      await AppTools.openSettings({ notifications: key === 'notifications' });
      return;
    }
    await AppTools.requestPermissions({ permissions: [key] }).catch(() => undefined);
    await this.load();
  }
}
