import { UserItemView } from '../api/models/user-item-view';

/** Por dónde va en la unidad principal (episodio, capítulo…). */
export function reached(u: UserItemView): number {
  return Number(u.progress[u.units[0]?.key ?? ''] ?? 0);
}

/** De 0 a 100. Lo apuntado en % antes de que hubiera episodios sigue valiendo. */
export function percentOf(u: UserItemView): number {
  const total = u.units[0]?.total;
  const value = reached(u);
  if (total && value) return Math.min(100, (100 * value) / total);
  return Number(u.progress['percent'] ?? 0);
}

/** Cuántos quedan; null si no se sabe cuántos tiene. */
export function remaining(u: UserItemView): number | null {
  const total = u.units[0]?.total;
  return total ? Math.max(0, total - reached(u)) : null;
}
