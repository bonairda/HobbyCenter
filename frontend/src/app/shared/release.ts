/**
 * ¿Todavía no ha salido? Se mira con el día de la persona ({@code yyyy-MM-dd}); sin fecha, cuenta como
 * salido. Lo que no ha salido solo se puede dejar pendiente o pedir que avise (ADR-178).
 */
export function isUpcoming(releaseDate: string | null | undefined, now = new Date()): boolean {
  if (!releaseDate) return false;
  const two = (n: number) => String(n).padStart(2, '0');
  const today = `${now.getFullYear()}-${two(now.getMonth() + 1)}-${two(now.getDate())}`;
  return releaseDate.slice(0, 10) > today;
}
