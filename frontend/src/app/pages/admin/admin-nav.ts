import { NavEntry } from '../../api/models/nav-entry';

/** Una pantalla del panel con el área a la que pertenece (ADR-086). */
export interface AdminPage {
  label: string;
  route: string;
  icon?: string | null;
  group?: string;
  groupIcon?: string | null;
}

/** Las pantallas del menú ADMIN, aplanadas: los grupos ('#…') no navegan. */
export function adminPages(entries: NavEntry[]): AdminPage[] {
  const out: AdminPage[] = [];
  for (const e of entries) {
    if (e.route.startsWith('#')) {
      for (const c of e.children) {
        out.push({
          label: c.label,
          route: c.route,
          icon: c.icon,
          group: e.label,
          groupIcon: e.icon,
        });
      }
    } else {
      out.push({ label: e.label, route: e.route, icon: e.icon });
    }
  }
  return out;
}

/** La pantalla actual: la de ruta más larga que encaja con la URL. */
export function currentAdminPage(pages: AdminPage[], url: string): AdminPage | null {
  const path = url.split(/[?#]/)[0];
  let best: AdminPage | null = null;
  for (const p of pages) {
    const match =
      p.route === '/admin' ? path === '/admin' : path === p.route || path.startsWith(p.route + '/');
    if (match && (!best || p.route.length > best.route.length)) best = p;
  }
  return best;
}

/** Comparación sin mayúsculas ni acentos. */
export function normalize(text: string): string {
  return text.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();
}
