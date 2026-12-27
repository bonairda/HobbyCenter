import { Injectable, computed, inject } from '@angular/core';
import { NavEntry } from '../../api/models/nav-entry';
import { ShortcutView } from '../../api/models/shortcut-view';
import { FollowedHobbies } from '../collection/followed-hobbies.service';
import { AppearanceService } from '../theme/appearance.service';
import { NavigationService } from './navigation.service';

/** Un hobby o, si se divide, una de sus secciones. */
export interface HobbyPlace {
  key: string;
  slug: string;
  section?: string;
  label: string;
}

/** Un acceso rápido listo para enseñar. */
export interface Place extends ShortcutView {
  title: string;
  /** De qué hobby es; vacío si no es de ninguno. */
  of?: string;
  color?: string | null;
}

/** Los sitios de la app que se pueden elegir (ADR-347): salen del menú, con su nombre y su icono. */
@Injectable({ providedIn: 'root' })
export class Places {
  private readonly navigation = inject(NavigationService);
  private readonly followed = inject(FollowedHobbies);
  private readonly appearance = inject(AppearanceService);

  /** Los hobbies que se siguen (o todos, si no se sigue ninguno), cada sección aparte. */
  readonly hobbies = computed<HobbyPlace[]>(() => {
    const mine = this.followed.slugs();
    const all = this.navigation.hobbies();
    const shown = mine.length ? all.filter((h) => mine.includes(h.slug)) : all;
    return shown.flatMap((h) =>
      h.sections.length
        ? h.sections.map((s) => ({
            key: `${h.slug}:${s.code}`,
            slug: h.slug,
            section: s.code,
            label: s.label,
          }))
        : [{ key: h.slug, slug: h.slug, label: h.name }],
    );
  });

  /** Lo que no es de ningún hobby. */
  readonly general = computed<Place[]>(() => {
    const nav = this.navigation.nav();
    return unique([...flat(nav.main), ...flat(nav.user)])
      .filter((e) => e.route !== '/')
      .map((e) => ({ route: e.route, title: e.label, icon: e.icon || 'chevron_right' }));
  });

  of(place: HobbyPlace): Place[] {
    const hobby = this.navigation.nav().hobbies.find((h) => h.slug === place.slug);
    return unique(flat(hobby?.items ?? [])).map((e) =>
      this.resolve({ route: e.route, section: place.section }),
    );
  }

  /** El nombre y el icono, del menú; lo que no está en él lleva los que se guardaron. */
  resolve(s: ShortcutView): Place {
    const slug = /^\/h\/([^/]+)/.exec(s.route)?.[1];
    const hobby = slug ? this.navigation.nav().hobbies.find((h) => h.slug === slug) : undefined;
    const section = hobby?.sections.find((x) => x.code === s.section)?.label;
    const color = hobby ? this.appearance.hobbyColor(hobby.slug, hobby.color) : null;
    if (hobby && s.route === `/h/${hobby.slug}`) {
      return { ...s, title: section ?? hobby.name, icon: hobby.icon || 'interests', color };
    }
    const entries = hobby
      ? flat(hobby.items)
      : [...flat(this.navigation.nav().main), ...flat(this.navigation.nav().user)];
    const entry = entries.find((e) => e.route === s.route);
    return {
      ...s,
      title: entry?.label ?? s.label ?? s.route,
      icon: entry?.icon || s.icon || 'push_pin',
      of: hobby && (section ?? hobby.name),
      color,
    };
  }
}

function flat(entries: NavEntry[]): NavEntry[] {
  return entries.flatMap((e) => (e.children?.length ? flat(e.children) : e.route ? [e] : []));
}

function unique(entries: NavEntry[]): NavEntry[] {
  return entries.filter((e, i) => entries.findIndex((x) => x.route === e.route) === i);
}
