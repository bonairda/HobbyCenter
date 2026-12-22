import { Activity } from '../../core/network/activity';
import { AddMenu } from './add-menu';
import { ConnectionService } from '../../core/network/connection.service';
import { GlobalSearch } from './global-search';
import { HobbyTabs } from './hobby-tabs';
import { MenuTile, MenuTiles } from './menu-tiles';
import { ToTop } from './to-top';
import { BackService } from '../../core/navigation/back.service';
import { isSearchShortcut } from './search-shortcut';
import {
  Component,
  computed,
  DOCUMENT,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { PageChrome } from './page-chrome';
import { ShopContext } from '../../core/shops/shop-context.service';
import { FollowedHobbies } from '../../core/collection/followed-hobbies.service';

import { NgTemplateOutlet } from '@angular/common';
import { toSignal } from '@angular/core/rxjs-interop';
import { BreakpointObserver } from '@angular/cdk/layout';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { MatSidenav } from '@angular/material/sidenav';
import { filter, map } from 'rxjs';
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
import { getAdminOverview } from '../../api/fn/admin-overview-controller/get-admin-overview';
import { Api } from '../../api/api';
import { listActiveAnnouncements } from '../../api/fn/announcements-controller/list-active-announcements';
import { ActiveAnnouncementView } from '../../api/models/active-announcement-view';
import { ThemeMode, ThemeService } from '../../core/theme/theme.service';
import { LanguageService } from '../../core/i18n/language.service';
import { Lang } from '../../core/i18n/transloco-loader';
import { AuthService } from '../../core/auth/auth.service';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { NotificationService } from '../../core/notifications/notification.service';
import { MessagesService } from '../../core/messages/messages.service';
import { AppearanceService } from '../../core/theme/appearance.service';

interface BottomEntry {
  labelKey: string;
  icon: string;
  route: string;
  /** El botón grande. */
  main?: boolean;
}

const COLLAPSED_KEY = 'hc.nav.collapsed';
/** Hobbies con sus juegos desplegados en el menú; de serie, ninguno. */
const OPEN_HOBBIES_KEY = 'hc.nav.openHobbies';

function readSet(key: string): Set<string> {
  try {
    return new Set<string>(JSON.parse(localStorage.getItem(key) ?? '[]'));
  } catch {
    return new Set<string>();
  }
}

function writeSet(key: string, value: Set<string>): void {
  try {
    localStorage.setItem(key, JSON.stringify([...value]));
  } catch {
    // Sin almacenamiento (modo privado): solo dura la sesión
  }
}

const NEXT_THEME: Record<ThemeMode, ThemeMode> = { SYSTEM: 'LIGHT', LIGHT: 'DARK', DARK: 'SYSTEM' };

/**
 * Layout principal (Documentacion/06). El menú lateral y el de usuario vienen de
 * GET /me/navigation: no están en el código. Sin sesión no hay menú ni buscador (ADR-130).
 */
const ALL_HOBBIES_KEY = 'hc.nav.allHobbies';

function readFlag(key: string): boolean {
  try {
    return localStorage.getItem(key) === '1';
  } catch {
    return false;
  }
}

/** Posición en la lista del usuario (los que no sigue, al final). */
function rank(list: readonly string[], slug: string): number {
  const i = list.indexOf(slug);
  return i < 0 ? Number.MAX_SAFE_INTEGER : i;
}

@Component({
  providers: [PageChrome],
  selector: 'hc-shell',
  host: { '(document:keydown)': 'searchShortcut($event)' },
  imports: [
    AddMenu,
    GlobalSearch,
    HobbyTabs,
    MenuTiles,
    NgTemplateOutlet,
    ToTop,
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
  private readonly scroller = viewChild('scroller', { read: ElementRef });
  private readonly main = viewChild<ElementRef<HTMLElement>>('main');

  /** «Saltar al contenido»: lleva el foco al contenido de la página (accesibilidad, Fase 22). */
  protected skipToContent(event: Event): void {
    event.preventDefault();
    this.main()?.nativeElement.focus();
  }
  /** Sin conexión: se avisa y se sigue mostrando lo ya cargado. */
  protected readonly offline = inject(ConnectionService).offline;
  private readonly api = inject(Api);
  protected readonly theme = inject(ThemeService);
  protected readonly language = inject(LanguageService);
  protected readonly auth = inject(AuthService);
  /** Minutos que le quedan a «ver como» (se actualiza cada 30 s). */
  private readonly clock = signal(Date.now());
  protected readonly minutesLeft = computed(() => {
    const imp = this.auth.impersonating();
    // El reloj se lee también aquí para que la cuenta empiece bien sin esperar al primer tic
    const now = Math.max(this.clock(), imp ? Date.now() : 0);
    return imp ? Math.max(0, Math.floor((imp.until - now) / 60_000)) : 0;
  });
  private readonly ticker = setInterval(() => this.clock.set(Date.now()), 30_000);
  private readonly stopTicker = inject(DestroyRef).onDestroy(() => clearInterval(this.ticker));
  private readonly router = inject(Router);

  /** Cerrar un anuncio: no vuelve a salir en este navegador. */
  protected dismiss(id: string): void {
    const next = new Set(this.dismissed());
    next.add(id);
    this.dismissed.set(next);
    try {
      localStorage.setItem(DISMISSED_KEY, JSON.stringify([...next].slice(-100)));
    } catch {
      // sin almacenamiento: solo hasta recargar
    }
  }

  /** Lo que espera al equipo, junto a «Administración»; se mira al abrir el menú, como mucho cada 5 min. */
  protected readonly adminWork = signal(0);
  private adminWorkAt = 0;

  protected countAdminWork(): void {
    if (!this.navigation.nav().user.some((i) => i.route === '/admin')) return;
    if (Date.now() - this.adminWorkAt < 300_000) return;
    this.adminWorkAt = Date.now();
    this.api
      .invoke(getAdminOverview)
      .then((list) =>
        // Los items incompletos son miles y no corren prisa: no cuentan como trabajo pendiente
        this.adminWork.set(
          list
            .filter((m) => m.group === 'ATTENTION' && m.key !== 'incompleteItems')
            .reduce((n, m) => n + m.value, 0),
        ),
      )
      .catch(() => this.adminWork.set(0));
  }

  protected async stopImpersonation(): Promise<void> {
    const who = this.auth.impersonating()?.username;
    await this.auth.endImpersonation();
    await this.router.navigateByUrl(who ? '/admin/users?q=' + encodeURIComponent(who) : '/admin');
  }
  private readonly back = inject(BackService);
  /** En el inicio no hay a dónde volver. */
  protected readonly canGoBack = signal(false);

  /** La pantalla anterior; si se entró directo, la de encima (el hobby, la administración…). */
  protected goBack(): void {
    this.back.leave(parentOf(this.router.url));
  }
  protected readonly navigation = inject(NavigationService);
  protected readonly activity = inject(Activity);
  protected readonly sections = inject(HobbySections);
  protected readonly notifications = inject(NotificationService);
  protected readonly messages = inject(MessagesService);
  protected readonly appearance = inject(AppearanceService);

  /** Anuncios vigentes para quien mira (ADR-091), sin los que ha cerrado en este navegador. */
  protected readonly announcements = signal<ActiveAnnouncementView[]>([]);
  private readonly dismissed = signal<Set<string>>(readDismissed());
  protected readonly visibleAnnouncements = computed(() =>
    this.announcements().filter((a) => !this.dismissed().has(a.id)),
  );
  protected readonly shops = inject(ShopContext);
  private readonly followed = inject(FollowedHobbies);
  /** Ver también los hobbies que no sigues (se recuerda en este navegador). */
  protected readonly showAllHobbies = signal(readFlag(ALL_HOBBIES_KEY));
  /**
   * Con sesión y algún hobby seguido, el menú enseña solo esos (en tu orden) y el que estés
   * visitando; el resto, con «Ver todos».
   */
  protected readonly visibleHobbies = computed(() => {
    const all = this.navigation.nav().hobbies;
    const mine = this.followed.slugs();
    if (!this.auth.isAuthenticated() || mine.length === 0 || this.showAllHobbies()) return all;
    const current = this.currentHobby();
    return all
      .filter((h) => mine.includes(h.slug) || h.slug === current)
      .sort((a, b) => rank(mine, a.slug) - rank(mine, b.slug));
  });
  protected readonly hiddenHobbies = computed(
    () => this.navigation.nav().hobbies.length - this.visibleHobbies().length,
  );

  protected toggleAllHobbies(): void {
    const next = !this.showAllHobbies();
    this.showAllHobbies.set(next);
    try {
      localStorage.setItem(ALL_HOBBIES_KEY, next ? '1' : '0');
    } catch {
      // sin almacenamiento: solo para esta visita
    }
  }
  /** Secciones plegadas ('main', 'hobbies', 'drawer' = barra entera en escritorio); se recuerdan en este navegador. */
  protected readonly collapsed = signal(readSet(COLLAPSED_KEY));
  protected readonly openHobbies = signal(readSet(OPEN_HOBBIES_KEY));
  /** Hobby de la página actual (/h/:hobby…), para teñir sus pantallas con su color. */
  protected readonly currentHobby = signal<string | null>(null);
  /** Dentro de una comunidad (/c/…) se está en «Comunidades», aunque su ruta no cuelgue de ahí. */
  protected readonly inCommunity = signal(location.pathname.startsWith('/c/'));
  /** El hobby en el que estás, con sus secciones para las pestañas. */
  protected readonly currentHobbyNav = computed(() => {
    const slug = this.currentHobby();
    return slug ? (this.navigation.nav().hobbies.find((h) => h.slug === slug) ?? null) : null;
  });
  private readonly choosing = signal(false);
  /** Eligiendo el juego aún no se está en ningún apartado: sin pestañas (ADR-124). */
  protected readonly tabsHobby = computed(() => (this.choosing() ? null : this.currentHobbyNav()));
  protected readonly currentHobbyColor = computed(() => {
    const slug = this.currentHobby();
    return slug
      ? this.appearance.hobbyColor(
          slug,
          this.navigation.nav().hobbies.find((h) => h.slug === slug)?.color,
        )
      : null;
  });

  /**
   * Se pidió el buscador (con «/» o Ctrl+K) antes de que se cargara: se carga ya y se enfoca al
   * aparecer. Sin esto, la pulsación se perdía mientras el buscador diferido no existía (ADR-112).
   */
  protected readonly searchWanted = signal(false);
  private readonly document = inject(DOCUMENT);

  protected searchShortcut(e: KeyboardEvent): void {
    if (!this.auth.isAuthenticated() || this.searchWanted() || !isSearchShortcut(e)) return;
    if (this.document.querySelector('hc-global-search')) return; // ya cargado: lo atiende él
    e.preventDefault();
    this.searchWanted.set(true);
  }

  protected readonly isMobile = toSignal(
    inject(BreakpointObserver)
      .observe('(max-width: 767.98px)')
      .pipe(map((state) => state.matches)),
    { initialValue: false },
  );

  protected readonly themeIcon = computed(
    () =>
      ({ SYSTEM: 'brightness_auto', LIGHT: 'light_mode', DARK: 'dark_mode' })[this.theme.mode()],
  );

  protected readonly initial = computed(() => {
    const me = this.auth.me();
    return (me?.profile.displayName || me?.username || '?').charAt(0).toUpperCase();
  });

  /** En un hobby que se escanea (las cartas), el botón grande de la barra inferior (ADR-151). */
  private readonly scanHobby = computed(() => {
    const hobby = this.currentHobby();
    return hobby && this.navigation.hobbyHas(hobby, '/scan') ? hobby : null;
  });

  /**
   * Barra inferior móvil: siempre las mismas cinco, en el mismo sitio (ADR-217). Solo cambia la del
   * centro: donde se escanea, «Escanear» en vez de «Explorar».
   */
  protected readonly bottomNav = computed<BottomEntry[]>(() => [
    { labelKey: 'nav.home', icon: 'home', route: '/' },
    // Dentro de un hobby, se busca en él (ADR-169)
    {
      labelKey: 'nav.search',
      icon: 'search',
      route: this.currentHobby() ? `/h/${this.currentHobby()}/catalog` : '/search',
    },
    this.scanHobby()
      ? {
          labelKey: 'addMenu.scan',
          icon: 'document_scanner',
          route: `/h/${this.scanHobby()}/scan`,
          main: true,
        }
      : { labelKey: 'nav.explore', icon: 'explore', route: '/explore' },
    { labelKey: 'nav.add', icon: 'add_circle', route: '' },
    {
      labelKey: 'nav.profile',
      icon: 'person',
      route: this.auth.me() ? `/u/${this.auth.me()!.username}` : '/login',
    },
  ]);

  /** El menú del móvil (ADR-220). «Inicio» no sale: está siempre en la barra de abajo. */
  protected readonly mainTiles = computed<MenuTile[]>(() =>
    this.navigation
      .nav()
      .main.filter((i) => i.route !== '/')
      .map((i) => ({
        id: i.id,
        label: i.label,
        icon: i.icon || 'chevron_right',
        route: i.route,
        active: i.route === '/communities' && this.inCommunity(),
      })),
  );
  /** Un hobby con juegos lleva a elegir el juego: aquí no se despliegan. */
  protected readonly hobbyTiles = computed<MenuTile[]>(() =>
    this.visibleHobbies()
      .filter((h) => h.items.length)
      .map((h) => ({
        id: h.slug,
        label: h.name,
        icon: h.icon || 'interests',
        route: h.sections.length ? h.items[0].route + '/choose' : h.items[0].route,
        color: this.appearance.hobbyColor(h.slug, h.color),
        active: this.currentHobby() === h.slug,
      })),
  );
  protected readonly shopTiles = computed<MenuTile[]>(() =>
    this.shops.menu().map((i) => ({
      id: i.id,
      label: i.label,
      icon: i.icon || 'chevron_right',
      route: i.route,
      exact: true,
    })),
  );

  constructor() {
    const chrome = inject(PageChrome);
    // La plantilla aparece tras cargar las traducciones: se arranca cuando existen los dos.
    let started = false;
    effect(() => {
      const scroller = this.scroller()?.nativeElement as HTMLElement | undefined;
      const main = this.main()?.nativeElement;
      if (scroller && main && !started) {
        started = true;
        untracked(() => chrome.start(scroller, main));
      }
    });
    // Hobby de la página actual: su color y sus pestañas
    inject(Router)
      .events.pipe(filter((e) => e instanceof NavigationEnd))
      .subscribe((e) => {
        const slug = /^\/h\/([^/?#]+)/.exec((e as NavigationEnd).urlAfterRedirects)?.[1];
        this.currentHobby.set(slug ?? null);
        this.canGoBack.set(!/^\/(?:[?#]|$)/.test((e as NavigationEnd).urlAfterRedirects));
        this.inCommunity.set((e as NavigationEnd).urlAfterRedirects.startsWith('/c/'));
        this.choosing.set(
          /^\/h\/[^/?#]+\/choose(?:[?#]|$)/.test((e as NavigationEnd).urlAfterRedirects),
        );
      });
    effect(() => {
      this.language.current();
      const member = !!this.auth.me()?.id;
      untracked(() => {
        if (!member) return this.announcements.set([]);
        void this.api
          .invoke(listActiveAnnouncements)
          .then((a) => this.announcements.set(a))
          .catch(() => this.announcements.set([]));
      });
    });
  }

  protected toggle(section: string): void {
    const next = new Set(this.collapsed());
    if (next.has(section)) next.delete(section);
    else next.add(section);
    this.collapsed.set(next);
    writeSet(COLLAPSED_KEY, next);
  }

  protected toggleHobby(slug: string): void {
    const next = new Set(this.openHobbies());
    if (!next.delete(slug)) next.add(slug);
    this.openHobbies.set(next);
    writeSet(OPEN_HOBBIES_KEY, next);
  }

  /** En móvil abre o cierra el panel; en escritorio pliega la barra lateral y lo recuerda. */
  protected toggleDrawer(drawer: MatSidenav): void {
    void drawer.toggle();
    if (!this.isMobile()) {
      this.toggle('drawer');
    }
  }

  protected cycleTheme(): void {
    void this.auth.savePreferences({ theme: NEXT_THEME[this.theme.mode()] });
  }

  protected setLanguage(lang: Lang): void {
    void this.auth.savePreferences({ language: lang });
  }
}

/** La pantalla de la que cuelga una dirección: `/h/cartas/lists/3` → `/h/cartas/lists`. */
export function parentOf(url: string): string {
  const path = url.split(/[?#]/)[0].split('/').filter(Boolean);
  const [root, first, second] = path;
  if (root === 'h')
    return path.length < 3
      ? '/'
      : path.length > 3 && LISTS.has(second)
        ? `/h/${first}/${second}`
        : `/h/${first}`;
  if (root === 'c') return path.length > 2 ? `/c/${first}` : '/communities';
  // Las pantallas de una persona o de una tienda, a su página
  if ((root === 'u' || root === 'shop') && path.length > 2) return `/${root}/${first}`;
  return PARENTS.has(root) && path.length > 1 ? '/' + root : '/';
}

/** Apartados de un hobby con fichas debajo. */
const LISTS = new Set(['lists', 'sets', 'catalog']);
/** Pantallas con otras debajo. */
const PARENTS = new Set([
  'admin',
  'dashboards',
  'lists',
  'marketplace',
  'messages',
  'reservations',
  'settings',
  'support',
]);

const DISMISSED_KEY = 'hc-dismissed-announcements';

function readDismissed(): Set<string> {
  try {
    return new Set(JSON.parse(localStorage.getItem(DISMISSED_KEY) ?? '[]') as string[]);
  } catch {
    return new Set();
  }
}
