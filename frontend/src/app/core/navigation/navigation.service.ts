import { NavEntry } from '../../api/models/nav-entry';
import { DestroyRef, Injectable, computed, effect, inject, signal, untracked } from '@angular/core';
import { Api } from '../../api/api';
import { myNavigation } from '../../api/fn/navigation-controller/my-navigation';
import { NavigationView } from '../../api/models/navigation-view';
import { AuthService } from '../auth/auth.service';
import { SavedCopies } from '../network/saved-copies';
import { LanguageService } from '../i18n/language.service';

/** Tiempo a partir del cual, al volver a la app, se vuelve a pedir el menú. */
const STALE_MS = 60_000;

const EMPTY: NavigationView = { main: [], hobbies: [], user: [], admin: [], shop: [] };

/**
 * Menú dinámico (Documentacion/06): lo compone la API según permisos,
 * entitlements y hobbies activos. Se recarga al cambiar de usuario o de idioma, y se pone al día al
 * volver a la app: en el móvil puede llevar días abierta (ADR-134).
 */
@Injectable({ providedIn: 'root' })
export class NavigationService {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly language = inject(LanguageService);
  private readonly saved = inject(SavedCopies);

  readonly nav = signal<NavigationView>(EMPTY);
  /** Los hobbies que se ofrecen; los ocultos o vacíos solo se abren con un enlace (ADR-237). */
  readonly hobbies = computed(() => this.nav().hobbies.filter((h) => !h.hidden));
  /** Ya hay respuesta del menú (o ha fallado). */
  readonly loaded = signal(false);

  private loadedAt = 0;

  constructor() {
    const onVisible = () => {
      if (document.visibilityState === 'visible' && Date.now() - this.loadedAt > STALE_MS) {
        void this.refresh();
      }
    };
    document.addEventListener('visibilitychange', onVisible);
    inject(DestroyRef).onDestroy(() => document.removeEventListener('visibilitychange', onVisible));
    effect(() => {
      // dependencias: usuario y idioma
      this.auth.me()?.id;
      this.language.current();
      untracked(() => void this.reload());
    });
  }

  /**
   * El menú de ese hobby tiene una entrada que acaba en `routeEnd` (p. ej. `/scan`). Los accesos
   * directos de las pantallas siguen al menú: si la administración oculta «Escanear» en un hobby,
   * tampoco sale el botón.
   */
  hobbyHas(slug: string, routeEnd: string): boolean {
    const has = (entries: NavEntry[]): boolean =>
      entries.some((e) => e.route.endsWith(routeEnd) || has(e.children ?? []));
    return has(this.nav().hobbies.find((h) => h.slug === slug)?.items ?? []);
  }

  async reload(): Promise<void> {
    // Sin cuenta no hay menú: solo se ven las pantallas de entrar (ADR-130)
    if (!this.auth.isAuthenticated()) this.nav.set(EMPTY);
    else {
      const user = this.auth.me()?.id;
      const language = this.language.current();
      await this.saved
        .load(myNavigation, {}, (nav) => {
          if (user === this.auth.me()?.id && language === this.language.current())
            this.nav.set(nav);
        })
        .catch(() => this.nav.set(EMPTY));
    }
    this.loadedAt = Date.now();
    this.loaded.set(true);
  }

  /**
   * Pone el menú al día sin molestar: si falla se queda el que hay, y si no ha cambiado no se toca
   * (las pantallas que dependen de él se volverían a cargar).
   */
  async refresh(): Promise<void> {
    if (!this.auth.isAuthenticated()) return;
    const user = this.auth.me()?.id;
    const language = this.language.current();
    try {
      const next = await this.api.invoke(myNavigation);
      if (user !== this.auth.me()?.id || language !== this.language.current()) return;
      this.loadedAt = Date.now();
      if (JSON.stringify(next) !== JSON.stringify(this.nav())) this.nav.set(next);
    } catch {
      // Sin conexión: vale el que había
    }
  }
}
