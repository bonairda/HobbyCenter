/** Un panel separado en secciones (ADR-245). */

export const SECTION = 'SECTION';

export interface Sectioned {
  widget: string;
  config: Record<string, unknown>;
}

export interface SectionGroup<T> {
  /** La cabecera; null para lo que va antes de la primera sección. */
  head: T | null;
  nested: boolean;
  widgets: T[];
}

export function isNested(w: Sectioned): boolean {
  return w.config['level'] === 2;
}

/** Cada sección con los widgets que le siguen, en orden. */
export function groupBySection<T extends Sectioned>(widgets: T[]): SectionGroup<T>[] {
  const out: SectionGroup<T>[] = [{ head: null, nested: false, widgets: [] }];
  for (const w of widgets) {
    if (w.widget === SECTION) out.push({ head: w, nested: isNested(w), widgets: [] });
    else out[out.length - 1].widgets.push(w);
  }
  return out.filter((g) => g.head || g.widgets.length);
}

export interface Scope {
  hobby: string;
  part: string;
}

/**
 * Hobby y categoría que mira cada widget, igual que lo calcula el servidor (WidgetScopes): los de la
 * sección en la que está; dentro de un hobby no se sale a otro.
 */
export function scopesOf(widgets: Sectioned[], base: Scope): Scope[] {
  let top = base;
  let current = base;
  return widgets.map((w) => {
    if (w.widget === SECTION) {
      const parent = isNested(w) ? top : base;
      const hobby = String(w.config['hobby'] ?? '');
      const part = String(w.config['part'] ?? '');
      if (parent.hobby) current = { hobby: parent.hobby, part: part || parent.part };
      else if (hobby) current = { hobby, part };
      else current = parent;
      if (!isNested(w)) top = current;
    }
    return current;
  });
}

/** Icono de cada tipo de bloque; uno sin entrada lleva el genérico. */
const ICONS: Record<string, string> = {
  ACHIEVEMENTS: 'emoji_events',
  COLLECTION_SUMMARY: 'inventory_2',
  COLLECTION_VALUE: 'trending_up',
  GOALS: 'flag',
  MY_ACTIVITY: 'history',
  MY_COMMUNITIES: 'forum',
  MY_HOBBIES: 'interests',
  NEWS: 'newspaper',
  NOTE: 'sticky_note_2',
  NOW_PLAYING: 'play_circle',
  RECENTLY_ADDED: 'new_releases',
  SPENDING: 'payments',
  TRACKING_STATS: 'bar_chart',
  WISHLIST_TOP: 'favorite',
};

export const widgetIcon = (widget: string): string => ICONS[widget] ?? 'widgets';
