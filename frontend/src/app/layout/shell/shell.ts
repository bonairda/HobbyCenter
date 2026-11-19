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
import { MatMenuModule } from '@angular/material/menu';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';
import { ThemeService } from '../../core/theme/theme.service';
import { LanguageService } from '../../core/i18n/language.service';

interface NavEntry {
  labelKey: string;
  icon: string;
  route: string;
}

/**
 * Layout principal (Documentacion/06): barra superior + menú lateral en escritorio;
 * barra superior compacta + drawer + barra inferior en móvil.
 * En la Fase 3 el menú vendrá de GET /me/navigation.
 */
@Component({
  selector: 'app-shell',
  imports: [
    RouterOutlet,
    RouterLink,
    RouterLinkActive,
    MatToolbarModule,
    MatSidenavModule,
    MatListModule,
    MatIconModule,
    MatButtonModule,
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

  protected readonly isMobile = toSignal(
    inject(BreakpointObserver)
      .observe('(max-width: 767.98px)')
      .pipe(map((state) => state.matches)),
    { initialValue: false },
  );

  protected readonly themeIcon = computed(
    () => ({ SYSTEM: 'brightness_auto', LIGHT: 'light_mode', DARK: 'dark_mode' })[this.theme.mode()],
  );

  /** Menú provisional de visitante (seed MAIN de Documentacion/06). */
  protected readonly sideNav: NavEntry[] = [
    { labelKey: 'nav.home', icon: 'home', route: '/' },
    { labelKey: 'nav.explore', icon: 'explore', route: '/explore' },
  ];

  /** Barra inferior móvil: 5 accesos fijos. */
  protected readonly bottomNav: NavEntry[] = [
    { labelKey: 'nav.home', icon: 'home', route: '/' },
    { labelKey: 'nav.search', icon: 'search', route: '/search' },
    { labelKey: 'nav.add', icon: 'add_circle', route: '/add' },
    { labelKey: 'nav.collection', icon: 'collections_bookmark', route: '/collection' },
    { labelKey: 'nav.profile', icon: 'person', route: '/login' },
  ];
}
