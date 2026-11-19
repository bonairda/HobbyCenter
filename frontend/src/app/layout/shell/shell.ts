import { Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { BreakpointObserver } from '@angular/cdk/layout';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { map } from 'rxjs';
import { MatToolbarModule } from '@angular/material/toolbar';
import { MatSidenavModule } from '@angular/material/sidenav';
import { MatListModule } from '@angular/material/list';
import { MatIconModule } from '@angular/material/icon';
import { MatButtonModule } from '@angular/material/button';
import { MatDividerModule } from '@angular/material/divider';
import { MatMenuModule } from '@angular/material/menu';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';
import { ThemeMode, ThemeService } from '../../core/theme/theme.service';
import { LanguageService } from '../../core/i18n/language.service';
import { Lang } from '../../core/i18n/transloco-loader';
import { AuthService } from '../../core/auth/auth.service';

interface NavEntry {
  labelKey: string;
  icon: string;
  route: string;
}

const NEXT_THEME: Record<ThemeMode, ThemeMode> = { SYSTEM: 'LIGHT', LIGHT: 'DARK', DARK: 'SYSTEM' };

/**
 * Layout principal (Documentacion/06): barra superior + menú lateral en escritorio;
 * barra superior compacta + drawer + barra inferior en móvil.
 * En la Fase 3 el menú vendrá de GET /me/navigation.
 */
@Component({
  selector: 'hc-shell',
  imports: [
    RouterOutlet,
    RouterLink,
    RouterLinkActive,
    MatToolbarModule,
    MatSidenavModule,
    MatListModule,
    MatIconModule,
    MatButtonModule,
    MatDividerModule,
    MatMenuModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  templateUrl: './shell.html',
  styleUrl: './shell.scss',
})
export class Shell {
  protected readonly theme = inject(ThemeService);
  protected readonly language = inject(LanguageService);
  protected readonly auth = inject(AuthService);

  protected readonly isMobile = toSignal(
    inject(BreakpointObserver)
      .observe('(max-width: 767.98px)')
      .pipe(map((state) => state.matches)),
    { initialValue: false },
  );

  protected readonly themeIcon = computed(
    () => ({ SYSTEM: 'brightness_auto', LIGHT: 'light_mode', DARK: 'dark_mode' })[this.theme.mode()],
  );

  protected readonly initial = computed(() => {
    const me = this.auth.me();
    return (me?.profile.displayName || me?.username || '?').charAt(0).toUpperCase();
  });

  /** Menú provisional (seed MAIN de Documentacion/06) hasta la Fase 3. */
  protected readonly sideNav = computed<NavEntry[]>(() => {
    const items: NavEntry[] = [
      { labelKey: 'nav.home', icon: 'home', route: '/' },
      { labelKey: 'nav.explore', icon: 'explore', route: '/explore' },
    ];
    if (this.auth.isAuthenticated()) {
      items.push({ labelKey: 'nav.settings', icon: 'settings', route: '/settings' });
    }
    if (this.auth.hasPermission('admin.access')) {
      items.push({ labelKey: 'nav.admin', icon: 'admin_panel_settings', route: '/admin' });
    }
    return items;
  });

  /** Barra inferior móvil: 5 accesos fijos. */
  protected readonly bottomNav = computed<NavEntry[]>(() => [
    { labelKey: 'nav.home', icon: 'home', route: '/' },
    { labelKey: 'nav.search', icon: 'search', route: '/search' },
    { labelKey: 'nav.add', icon: 'add_circle', route: '/add' },
    { labelKey: 'nav.collection', icon: 'collections_bookmark', route: '/collection' },
    {
      labelKey: 'nav.profile',
      icon: 'person',
      route: this.auth.isAuthenticated() ? '/settings' : '/login',
    },
  ]);

  protected cycleTheme(): void {
    void this.auth.savePreferences({ theme: NEXT_THEME[this.theme.mode()] });
  }

  protected setLanguage(lang: Lang): void {
    void this.auth.savePreferences({ language: lang });
  }
}
