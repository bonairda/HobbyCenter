/** Hoy en la hora de quien mira, como lo quiere un campo de fecha. */
export function today(now = new Date()): string {
  const two = (n: number) => String(n).padStart(2, '0');
  return `${now.getFullYear()}-${two(now.getMonth() + 1)}-${two(now.getDate())}`;
}
/** Euros escritos → céntimos; vacío, null. */
export function cents(value: number | string | null | undefined): number | null {
  if (value === null || value === undefined || value === '') return null;
  const n = Math.round(Number(value) * 100);
  return Number.isFinite(n) && n >= 0 ? n : null;
}
