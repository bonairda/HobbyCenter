import { UserItemView } from '../api/models/user-item-view';

/** Por dónde va en la unidad principal (episodio, capítulo…). */
export function reached(u: UserItemView): number {
  return Number(u.progress[u.units[0]?.key ?? ''] ?? 0);
}

/** Logros de un juego (ADR-303): los pone Steam. Null si no se sabe de ninguno. */
export function achievementsOf(u: UserItemView): { unlocked: number; total: number } | null {
  const total = Number(u.progress['achievementsTotal'] ?? 0);
  return total ? { unlocked: Number(u.progress['achievements'] ?? 0), total } : null;
}

/** De 0 a 100, solo si hay algo que contar. Lo apuntado en % antes de haber episodios sigue valiendo. */
export function percentOf(u: UserItemView): number {
  const won = achievementsOf(u);
  if (won) return Math.min(100, (100 * won.unlocked) / won.total);
  if (!u.units.length) return 0;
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
