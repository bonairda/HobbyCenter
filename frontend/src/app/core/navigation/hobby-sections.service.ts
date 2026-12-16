import { Injectable, inject, signal } from '@angular/core';
import { toObservable } from '@angular/core/rxjs-interop';
import { CanActivateFn, Router, RoutesRecognized, UrlTree } from '@angular/router';
import { filter, map, take } from 'rxjs';
import { HobbySectionNav } from '../../api/models/hobby-section-nav';
import { NavigationService } from './navigation.service';

const KEY = 'hc.hobby.sections';

/**
 * Sección elegida en cada hobby que se divide (ADR-124): p. ej. el juego dentro de las cartas. Se
 * elige en `/h/:hobby/choose` antes de entrar (o en el menú lateral) y llega como `?section=`. Vale
 * para todo el hobby mientras dure la visita; la siguiente vez se vuelve a preguntar.
 */
@Injectable({ providedIn: 'root' })
export class HobbySections {
  private readonly navigation = inject(NavigationService);
  private readonly chosen = signal<Record<string, string>>(read());
  /** El menú ya ha cargado (o ha fallado): se sabe si un hobby se divide. */
  readonly ready = toObservable(this.navigation.loaded).pipe(filter(Boolean), take(1));

  constructor() {
    const router = inject(Router);
    // Antes de crear la página: así carga ya con la sección, sin pedir los datos dos veces
    router.events.subscribe((e) => {
      if (e instanceof RoutesRecognized) this.readUrl(router.parseUrl(e.urlAfterRedirects));
    });
    this.readUrl(router.currentNavigation()?.finalUrl ?? router.parseUrl(router.url));
  }

  /** Secciones de un hobby (vacío si no se divide). */
  of(slug: string): HobbySectionNav[] {
    return this.navigation.nav().hobbies.find((h) => h.slug === slug)?.sections ?? [];
  }

  /** La sección elegida en ese hobby; null si no se divide o aún no se ha elegido. */
  current(slug: string): HobbySectionNav | null {
    const code = this.chosen()[slug];
    return code ? (this.of(slug).find((s) => s.code === code) ?? null) : null;
  }

  /** Al abrir algo de otra sección desde fuera (un enlace, el buscador), el hobby pasa a ella. */
  follow(slug: string, code: string | null | undefined): void {
    this.ready.subscribe(() => {
      if (code && this.of(slug).some((s) => s.code === code)) this.choose(slug, code);
    });
  }

  /** Lo mismo con un item: su sección está en uno de sus atributos. */
  followItem(slug: string, attributes: Record<string, unknown>): void {
    this.ready.subscribe(() => {
      const attribute = this.of(slug)[0]?.attribute;
      if (attribute) this.follow(slug, attributes[attribute] as string | undefined);
    });
  }

  private readUrl(url: UrlTree): void {
    const slug = url.root.children['primary']?.segments[1]?.path;
    const section = url.queryParamMap.get('section');
    if (url.root.children['primary']?.segments[0]?.path !== 'h' || !slug || !section) return;
    this.choose(slug, section);
  }

  private choose(slug: string, section: string): void {
    if (this.chosen()[slug] === section) return;
    const next = { ...this.chosen(), [slug]: section };
    this.chosen.set(next);
    try {
      sessionStorage.setItem(KEY, JSON.stringify(next));
    } catch {
      // Sin almacenamiento (modo privado): solo hasta recargar
    }
  }
}

/**
 * Páginas de un hobby que van por secciones: sin una elegida, primero se pregunta cuál. Al inicio
 * del hobby se pregunta también cada vez que se llega desde fuera.
 */
export const sectionGuard: CanActivateFn = (route, state) => {
  const router = inject(Router);
  const sections = inject(HobbySections);
  const slug = route.paramMap.get('hobby') ?? '';
  const home = '/h/' + slug;
  const from = router.url.split(/[?#]/)[0];
  const entering =
    router.navigated && state.url === home && from !== home && !from.startsWith(home + '/');
  return sections.ready.pipe(
    map(() => {
      if (!sections.of(slug).length || (sections.current(slug) && !entering)) return true;
      return router.createUrlTree([home, 'choose'], {
        queryParams: state.url === home ? {} : { next: state.url },
      });
    }),
  );
};

function read(): Record<string, string> {
  try {
    return JSON.parse(sessionStorage.getItem(KEY) ?? '{}') as Record<string, string>;
  } catch {
    return {};
  }
}
