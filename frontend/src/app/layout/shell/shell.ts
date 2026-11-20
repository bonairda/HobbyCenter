import { GlobalSearch } from './global-search';
import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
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
import { MatBadgeModule } from '@angular/material/badge';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getPublicSettings } from '../../api/functions';
import { ThemeMode, ThemeService } from '../../core/theme/theme.service';
import { LanguageService } from '../../core/i18n/language.service';
import { Lang } from '../../core/i18n/transloco-loader';
import { AuthService } from '../../core/auth/auth.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { NotificationService } from '../../core/notifications/notification.service';

interface BottomEntry {
  labelKey: string;
  icon: string;
  route: string;
}

const NEXT_THEME: Record<ThemeMode, ThemeMode> = { SYSTEM: 'LIGHT', LIGHT: 'DARK', DARK: 'SYSTEM' };

/**
 * Layout principal (Documentacion/06). El menú lateral y el de usuario vienen de
 * GET /me/navigation (o /navigation/public): no están en el código.
 */
@Component({
  selector: 'hc-shell',
  imports: [GlobalSearch, 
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
    MatBadgeModule,
    TranslocoDirective,
  ],
  templateUrl: './shell.html',
  styleUrl: './shell.scss',
})
export class Shell {
  private readonly api = inject(Api);
  protected readonly theme = inject(ThemeService);
  protected readonly language = inject(LanguageService);
  protected readonly auth = inject(AuthService);
  protected readonly navigation = inject(NavigationService);
  protected readonly notifications = inject(NotificationService);

  protected readonly announcement = signal<string | null>(null);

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

  /** Barra inferior móvil: 5 accesos fijos (Documentacion/06). */
  protected readonly bottomNav = computed<BottomEntry[]>(() => [
    { labelKey: 'nav.home', icon: 'home', route: '/' },
    { labelKey: 'nav.search', icon: 'search', route: '/search' },
    { labelKey: 'nav.add', icon: 'add_circle', route: '/add' },
    { labelKey: 'nav.explore', icon: 'explore', route: '/explore' },
    {
      labelKey: 'nav.profile',
      icon: 'person',
      route: this.auth.isAuthenticated() ? '/settings' : '/login',
    },
  ]);

  constructor() {
    effect(() => {
      this.language.current();
      untracked(() =>
        this.api
          .invoke(getPublicSettings)
          .then((s) => this.announcement.set(s.announcement ?? null))
          .catch(() => this.announcement.set(null)),
      );
    });
  }

  protected cycleTheme(): void {
    void this.auth.savePreferences({ theme: NEXT_THEME[this.theme.mode()] });
  }

  protected setLanguage(lang: Lang): void {
    void this.auth.savePreferences({ language: lang });
  }
}
