import { DestroyRef, inject, Injectable } from '@angular/core';
import {
  NavigationCancel,
  NavigationCancellationCode,
  NavigationEnd,
  NavigationError,
  NavigationSkipped,
  NavigationStart,
  Router,
} from '@angular/router';

const APP_NAME = 'HobbyCenter';

/**
 * Lo que el navegador haría solo si la página fuese la ventana y no el panel del menú lateral:
 * - **Scroll**: cada página nueva empieza arriba; al volver atrás se recupera donde estabas
 *   (esperando a que el contenido vuelva a tener altura). Cambiar solo filtros (query) no mueve.
 * - **Título de la pestaña**: el {@code <h1>} de la página («Portal 2 · HobbyCenter»), también
 *   en el historial y al compartir; se actualiza cuando la página carga o cambia de idioma.
 */
@Injectable()
export class PageChrome {
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  private readonly positions = new Map<number, number>();
  private currentId = 0;
  private restoreTo: number | null = null;
  private lastPath = '';

  start(scroller: HTMLElement, main: HTMLElement): void {
    // Una página puede redirigir al cargar (p. ej. el catálogo escribe sus filtros en la URL), lo
    // que cancela la navegación de «atrás»: la posición pendiente se guarda hasta que una termina.
    let navigating = false;
    // Arranca tras la primera navegación: se toma la página actual del historial
    this.currentId = (history.state as { navigationId?: number } | null)?.navigationId ?? 0;
    this.lastPath = this.router.url.split(/[?#]/)[0];
    const sub = this.router.events.subscribe((e) => {
      if (e instanceof NavigationStart) {
        if (!navigating) {
          this.positions.set(this.currentId, scroller.scrollTop);
          this.restoreTo = null;
        }
        navigating = true;
        const back = e.navigationTrigger === 'popstate' ? e.restoredState?.navigationId : undefined;
        if (back !== undefined) this.restoreTo = this.positions.get(back) ?? 0;
      } else if (
        e instanceof NavigationCancel &&
        e.code === NavigationCancellationCode.SupersededByNewNavigation
      ) {
        // sigue pendiente: la navegación que la sustituyó terminará después
      } else if (
        e instanceof NavigationCancel ||
        e instanceof NavigationError ||
        e instanceof NavigationSkipped
      ) {
        navigating = false;
        this.restoreTo = null;
      } else if (e instanceof NavigationEnd) {
        navigating = false;
        this.currentId = e.id;
        const path = e.urlAfterRedirects.split(/[?#]/)[0];
        const samePage = path === this.lastPath;
        this.lastPath = path;
        if (this.restoreTo !== null) {
          this.restore(scroller, this.restoreTo);
          this.restoreTo = null;
        } else if (!samePage) {
          scroller.scrollTop = 0;
        }
      }
    });

    let pending = false;
    const updateTitle = () => {
      pending = false;
      const h1 = main.querySelector('h1')?.textContent?.replace(/\s+/g, ' ').trim();
      const title = h1 && h1 !== APP_NAME ? `${h1} · ${APP_NAME}` : APP_NAME;
      if (document.title !== title) document.title = title;
    };
    const observer = new MutationObserver(() => {
      if (!pending) {
        pending = true;
        requestAnimationFrame(updateTitle);
      }
    });
    observer.observe(main, { childList: true, subtree: true, characterData: true });
    updateTitle();

    this.destroyRef.onDestroy(() => {
      sub.unsubscribe();
      observer.disconnect();
    });
  }

  /**
   * Los datos llegan después de navegar y la transición cambia el contenido: durante un momento
   * se mantiene la posición mientras la página crece, salvo que la persona se mueva antes. Con una
   * conexión lenta se espera más: hasta que la página llega a esa altura.
   */
  private restore(scroller: HTMLElement, top: number): void {
    const start = performance.now();
    let until = start + 1500;
    let userMoved = false;
    const stop = () => (userMoved = true);
    const events = ['wheel', 'touchstart', 'keydown', 'mousedown'] as const;
    events.forEach((name) => scroller.addEventListener(name, stop, { passive: true, once: true }));
    const step = () => {
      const short = scroller.scrollHeight - scroller.clientHeight < top - 2;
      if (short && performance.now() < start + 8000) until = performance.now() + 500;
      if (userMoved || performance.now() > until) {
        events.forEach((name) => scroller.removeEventListener(name, stop));
        return;
      }
      if (Math.abs(scroller.scrollTop - top) > 2) scroller.scrollTop = top;
      requestAnimationFrame(step);
    };
    requestAnimationFrame(step);
  }
}
