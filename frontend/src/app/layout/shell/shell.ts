import { Avatar } from '../../shared/avatar';
import { SmallImage } from '../../shared/small-image';
import { NetworkQuality } from '../../core/network/network-quality';
import { Activity } from '../../core/network/activity';
import { BottomBar } from './bottom-bar';
import { GlobalSearch } from './global-search';
import { HobbyTabs } from './hobby-tabs';
import { SectionSwitch } from './section-switch';
import { MenuTile, MenuTiles } from './menu-tiles';
import { ToTop } from './to-top';
import { NewVersion } from '../../core/updates/new-version.service';
import { UpdateButton } from './update-button';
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
  Injector,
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
import { Announcements } from '../../core/announcements';
import { ThemeMode, ThemeService } from '../../core/theme/theme.service';
import { LanguageService } from '../../core/i18n/language.service';
import { Lang } from '../../core/i18n/transloco-loader';
import { nextRafflePopup } from '../../api/fn/raffle-controller/next-raffle-popup';
import { AuthService } from '../../core/auth/auth.service';
import type { ShortcutsService } from '../../core/navigation/shortcuts.service';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { NotificationService } from '../../core/notifications/notification.service';
import { MessagesService } from '../../core/messages/messages.service';
import { AppearanceService } from '../../core/theme/appearance.service';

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
    Avatar,
    SmallImage,
    BottomBar,
    GlobalSearch,
    HobbyTabs,
    MenuTiles,
    NgTemplateOutlet,
    ToTop,
    UpdateButton,
    RouterOutlet,
    RouterLink,
    RouterLinkActive,
    SectionSwitch,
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
  /** Con una versión nueva lista sale su icono en la barra (ADR-265). */
  protected readonly version = inject(NewVersion);
  private readonly api = inject(Api);
  private readonly injector = inject(Injector);
  private readonly quality = inject(NetworkQuality);
  protected readonly theme = inject(ThemeService);
  protected readonly language = inject(LanguageService);
  protected readonly auth = inject(AuthService);
  /** Lo que se ve en el globo y lo que se lee en voz alta: lo mismo. */
  protected readonly upTo99 = (n: number) => (n > 99 ? '99+' : String(n));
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

  /** Los anuncios principales, de uno en uno (ADR-324). */
  protected readonly announcements = inject(Announcements);
  private readonly turn = signal(0);
  protected readonly announcement = computed(() => {
    const list = this.announcements.main();
    const index = list.length ? this.turn() % list.length : 0;
    return list.length ? { ...list[index], position: index + 1, total: list.length } : null;
  });
  protected nextAnnouncement(): void {
    this.turn.update((n) => n + 1);
  }
  protected readonly shops = inject(ShopContext);
  private readonly followed = inject(FollowedHobbies);
  /** Ver también los hobbies que no sigues (se recuerda en este navegador). */
  protected readonly showAllHobbies = signal(readFlag(ALL_HOBBIES_KEY));
  /**
   * Con sesión y algún hobby seguido, el menú enseña solo esos (en tu orden) y el que estés
   * visitando; el resto, con «Ver todos».
   */
  protected readonly visibleHobbies = computed(() => {
    const current = this.currentHobby();
    const all = this.navigation.nav().hobbies.filter((h) => !h.hidden || h.slug === current);
    const mine = this.followed.slugs();
    if (!this.auth.isAuthenticated() || mine.length === 0 || this.showAllHobbies()) return all;
    return all
      .filter((h) => mine.includes(h.slug) || h.slug === current)
      .sort((a, b) => rank(mine, a.slug) - rank(mine, b.slug));
  });
  protected readonly hiddenHobbies = computed(
    () => this.navigation.hobbies().length - this.visibleHobbies().length,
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
  /** La pantalla de ahora, para fijarla en Inicio; Inicio no se fija en sí mismo. */
  protected readonly here = signal<{ route: string; section?: string; pinned: boolean } | null>(
    null,
  );
  private shortcuts?: ShortcutsService;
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
  protected async lookHere(): Promise<void> {
    const { ShortcutsService } = await import('../../core/navigation/shortcuts.service');
    this.shortcuts ??= this.injector.get(ShortcutsService);
    const here = this.shortcuts.shortcutOf(location.pathname);
    this.here.set(here.route === '/' ? null : { ...here, pinned: this.shortcuts.pinned(here) });
  }

  /** Con el título de la pantalla, por si no está en el menú (una lista, una comunidad…). */
  protected pinHere(): void {
    const here = this.here();
    if (!here || !this.shortcuts) return;
    const label = document.querySelector('.shell__main h1')?.textContent?.trim().slice(0, 80);
    const { route, section, pinned } = here;
    if (this.shortcuts.toggle({ route, section, label: label || undefined })) {
      this.shortcuts.say(pinned ? 'shortcuts.unpinned' : 'shortcuts.pinned');
    }
  }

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
    // Escaneando con otro dispositivo: el aviso se carga con el primero (ADR-358)
    effect(() => {
      const scan = this.notifications.scans();
      if (!scan?.added) return;
      void import('../../shared/scan/scan-watch').then((m) =>
        this.injector.get(m.ScanWatch).tell(scan),
      );
    });
    // El ordenador espera la cámara de este móvil (ADR-364)
    if (matchMedia('(pointer: coarse)').matches) {
      effect(() => {
        this.notifications.cameraWatched();
        this.notifications.reconnected();
        if (!this.auth.isAuthenticated()) return;
        void import('../../shared/scan/scan-link').then((m) =>
          this.injector.get(m.ScanLink).check(),
        );
      });
    }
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
    // Un sorteo para esta persona, la primera vez que entra (ADR-323)
    effect(() => {
      const member = this.auth.isAuthenticated();
      untracked(() => {
        if (member) this.quality.later(() => void this.offerRaffle());
      });
    });
  }

  private async offerRaffle(): Promise<void> {
    // Quien está registrándose termina antes; le saldrá la próxima vez
    if (this.router.url.startsWith('/onboarding')) return;
    const [raffle] = await this.api.invoke(nextRafflePopup).catch(() => []);
    if (!raffle) return;
    const { openRaffle } = await import('../../pages/raffles/raffle-popup');
    openRaffle(this.injector, raffle);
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
