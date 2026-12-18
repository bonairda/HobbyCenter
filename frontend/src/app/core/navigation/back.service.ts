import { DestroyRef, inject, Injectable, WritableSignal } from '@angular/core';
import { Location } from '@angular/common';
import {
  NavigationCancel,
  NavigationCancellationCode,
  NavigationEnd,
  NavigationError,
  NavigationSkipped,
  NavigationStart,
  Router,
} from '@angular/router';

interface Entry {
  id: number;
  path: string;
  /** Lo que guardó cada parte de la página (filtros, página, pestaña…). */
  kept: Map<string, unknown>;
}

/**
 * Historial de la app (ADR-149): qué páginas hay detrás y cómo estaba cada una. Al volver atrás,
 * una pantalla recupera lo que guardó con {@link keepOnBack}; si se entra de nuevo por un enlace,
 * empieza de cero. Vive en memoria: al recargar la web se vacía.
 */
@Injectable({ providedIn: 'root' })
export class BackService {
  private readonly router = inject(Router);
  private readonly location = inject(Location);
  private entries: Entry[] = [];
  private index = -1;
  /** Se ha llegado a la página actual con atrás o adelante. */
  private returning = false;
  private readonly keepers = new Map<string, () => unknown>();

  constructor() {
    let navigating = false;
    let before = this.index;
    this.router.events.subscribe((e) => {
      if (e instanceof NavigationStart) {
        // Una navegación puede sustituir a otra a medias: lo de la página ya se guardó
        if (!navigating) {
          this.save();
          before = this.index;
        }
        navigating = true;
        if (e.navigationTrigger === 'popstate') {
          const id = e.restoredState?.navigationId;
          const i = this.entries.findIndex((x) => x.id === id);
          if (i < 0) this.entries = [{ id: id ?? e.id, path: '', kept: new Map() }];
          this.index = Math.max(i, 0);
          this.returning = i >= 0;
        } else if (!this.router.currentNavigation()?.extras.replaceUrl) {
          this.returning = false;
        }
      } else if (e instanceof NavigationEnd) {
        navigating = false;
        const nav = this.router.currentNavigation();
        const path = pathOf(e.urlAfterRedirects);
        const current = this.entries[this.index];
        if (current && (nav?.trigger === 'popstate' || nav?.extras.replaceUrl)) {
          current.id = e.id;
          current.path = path;
        } else {
          this.entries = [
            ...this.entries.slice(0, this.index + 1),
            { id: e.id, path, kept: new Map() },
          ];
          this.index = this.entries.length - 1;
        }
      } else if (
        e instanceof NavigationError ||
        e instanceof NavigationSkipped ||
        (e instanceof NavigationCancel &&
          e.code !== NavigationCancellationCode.SupersededByNewNavigation &&
          e.code !== NavigationCancellationCode.Redirect)
      ) {
        // Ir a la misma dirección se omite sin haber empezado: no se ha movido nada
        if (navigating) this.index = Math.min(before, this.entries.length - 1);
        navigating = false;
      }
    });
  }

  /** Vuelve a la página anterior; si no hay (enlace directo), abre {@code fallback} en su lugar. */
  leave(fallback: string | unknown[]): void {
    const previous = this.entries[this.index - 1];
    if (previous && !previous.path.startsWith('/login')) {
      this.location.back();
    } else {
      void this.router.navigate(Array.isArray(fallback) ? fallback : [fallback], {
        replaceUrl: true,
      });
    }
  }

  /**
   * Vuelve a la última vez que se estuvo en {@code path}, con sus filtros.
   * @param within vale también una página que cuelgue de esa ruta
   * @returns false si no está en el historial
   */
  returnTo(path: string, within = false): boolean {
    for (let i = this.index - 1; i >= 0; i--) {
      const p = this.entries[i].path;
      if (p === path || (within && p.startsWith(path + '/'))) {
        this.location.historyGo(i - this.index);
        return true;
      }
    }
    return false;
  }

  /**
   * La última página del historial que no encaja en {@code skip}: de dónde se venía antes de ir de
   * ficha en ficha. Null si se entró directo.
   */
  origin(skip: RegExp): string | null {
    for (let i = this.index - 1; i >= 0; i--) {
      const p = this.entries[i].path;
      if (p && !skip.test(p)) return p.startsWith('/login') ? null : p;
    }
    return null;
  }

  /** Lo guardado con ese nombre, si se ha vuelto a la página. */
  restored(name: string): unknown {
    return this.returning ? this.entries[this.index]?.kept.get(name) : undefined;
  }

  register(name: string, read: () => unknown): () => void {
    this.keepers.set(name, read);
    return () => {
      if (this.keepers.get(name) === read) this.keepers.delete(name);
    };
  }

  private save(): void {
    const entry = this.entries[this.index];
    if (entry) this.keepers.forEach((read, name) => entry.kept.set(name, read()));
  }
}

function pathOf(url: string): string {
  return url.split(/[?#]/)[0];
}

/**
 * Guarda el estado de una pantalla (filtros, página…) y lo recupera si se vuelve a ella con atrás.
 * Se llama en el constructor, antes de pedir los datos.
 * @returns true si se ha recuperado
 */
export function keepOnBack<T>(name: string, read: () => T, restore: (value: T) => void): boolean {
  const back = inject(BackService);
  inject(DestroyRef).onDestroy(back.register(name, read));
  const value = back.restored(name) as T | undefined;
  if (value === undefined) return false;
  restore(value);
  return true;
}

/** {@link keepOnBack} para signals sueltos. */
// eslint-disable-next-line @typescript-eslint/no-explicit-any
export function keepSignals(name: string, signals: Record<string, WritableSignal<any>>): boolean {
  return keepOnBack(
    name,
    () => Object.fromEntries(Object.entries(signals).map(([k, s]) => [k, s()])),
    (values) => Object.entries(signals).forEach(([k, s]) => s.set(values[k])),
  );
}

/**
 * Guarda una lista ya cargada (con sus páginas de «Cargar más») y la enseña al momento al volver,
 * sin esperar a la red. La pantalla la vuelve a pedir por detrás, por si algo ha cambiado.
 */
export function keepList(
  name: string,
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  signals: Record<string, WritableSignal<any>>,
  page: { read: () => number; restore: (page: number) => void },
): boolean {
  keepOnBack(name + '.page', page.read, page.restore);
  return keepSignals(name + '.list', signals);
}

interface PageOf<T> {
  content: T[];
}

/** Las páginas 0..{@code last} juntas (con el total de la última): para volver a «Cargar más». */
export async function pagesUpTo<T, P extends PageOf<T>>(
  last: number,
  fetch: (page: number) => Promise<P & PageOf<T>>,
): Promise<P> {
  const pages = await Promise.all(Array.from({ length: last + 1 }, (_, i) => fetch(i)));
  return { ...pages[last], content: pages.flatMap((p) => p.content) };
}
