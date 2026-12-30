import { HobbyMenuEntryView } from '../../../api/models/hobby-menu-entry-view';

type Entry = Pick<HobbyMenuEntryView, 'id' | 'requiredModule'>;

/** Los módulos que tienen secciones en el menú, en el orden de la primera de cada uno. */
export function moduleOrder(entries: readonly Entry[]): string[] {
  return [...new Set(entries.map((e) => e.requiredModule).filter((m): m is string => !!m))];
}

/**
 * El menú con las secciones de un módulo justo delante de las de otro (`before`), o al final. Las suyas
 * siguen entre ellas en el mismo orden, y lo que no es de ningún módulo no se mueve.
 */
export function moveModule<T extends Entry>(
  entries: readonly T[],
  module: string,
  before: string | null,
): T[] {
  const own = entries.filter((e) => e.requiredModule === module);
  const rest = entries.filter((e) => e.requiredModule !== module);
  const at = before === null ? -1 : rest.findIndex((e) => e.requiredModule === before);
  return at < 0 ? [...rest, ...own] : [...rest.slice(0, at), ...own, ...rest.slice(at)];
}
