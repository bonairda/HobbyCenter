import { Injectable, computed, inject } from '@angular/core';
import { CanActivateFn, NavigationEnd, Router, UrlTree } from '@angular/router';
import { map } from 'rxjs';
import { StartView } from '../../api/models/start-view';
import { AuthService } from '../auth/auth.service';
import { HobbySections } from './hobby-sections.service';
import { NavigationService } from './navigation.service';

const OPENED = 'hc.opened';
const LAST = 'hc.last-hobby';
const NOTHING: StartView = { open: 'HOME', shortcuts: [] };

/**
 * Por dónde se empieza (ADR-347): qué se ve al abrir la app. Abrir es
 * la primera pantalla de la visita; después, «Inicio» lleva siempre a Inicio.
 */
@Injectable({ providedIn: 'root' })
export class StartService {
  private readonly auth = inject(AuthService);
  private readonly navigation = inject(NavigationService);
  private readonly sections = inject(HobbySections);
  private opened = read(sessionStorage, OPENED) !== null;

  readonly start = computed(() => this.auth.me()?.settings.start ?? NOTHING);

  constructor() {
    inject(Router).events.subscribe((e) => {
      if (!(e instanceof NavigationEnd) || !this.auth.isAuthenticated()) return;
      if (!this.opened) {
        this.opened = true;
        write(sessionStorage, OPENED, '1');
      }
      const slug = /^\/h\/([^/?#]+)/.exec(e.urlAfterRedirects)?.[1];
      // Eligiendo el juego aún no se está en ninguno
      if (slug && !e.urlAfterRedirects.startsWith(`/h/${slug}/choose`)) {
        const section = this.sections.current(slug)?.code;
        write(localStorage, LAST, JSON.stringify({ slug, section }));
      }
    });
  }

  /** El hobby con el que se abre la app; null, en Inicio. */
  opening(): { slug: string; section?: string } | null {
    const s = this.start();
    if (this.opened || s.open === 'HOME') return null;
    if (s.open === 'HOBBY') return s.hobby ? { slug: s.hobby, section: s.section } : null;
    try {
      return JSON.parse(read(localStorage, LAST) ?? 'null') as { slug: string } | null;
    } catch {
      return null;
    }
  }

  /** ¿Sigue estando ese hobby? Puede haberlo quitado la administración. */
  exists(slug: string): boolean {
    return this.navigation.nav().hobbies.some((h) => h.slug === slug);
  }
}

/** Al abrir la app en «/», va a lo elegido en «Al abrir la app». */
export const openingGuard: CanActivateFn = () => {
  const start = inject(StartService);
  const router = inject(Router);
  const to = start.opening();
  if (!to) return true;
  return inject(HobbySections).ready.pipe(
    map((): boolean | UrlTree =>
      start.exists(to.slug)
        ? router.createUrlTree(['/h', to.slug], {
            queryParams: to.section ? { section: to.section } : {},
          })
        : true,
    ),
  );
};

function read(store: Storage, key: string): string | null {
  try {
    return store.getItem(key);
  } catch {
    return null;
  }
}

function write(store: Storage, key: string, value: string): void {
  try {
    store.setItem(key, value);
  } catch {
    // Sin almacenamiento: vale mientras no se recargue
  }
}
