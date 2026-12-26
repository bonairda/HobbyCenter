/** «2026-11-29T10:30» en la hora local, para un campo de fecha y hora. */
export function localInput(iso?: string | null): string {
  if (!iso) return '';
  const d = new Date(iso);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

/** Al revés: lo escrito en el campo, para la API; sin nada, `undefined`. */
export function toIso(value: string): string | undefined {
  return value ? new Date(value).toISOString() : undefined;
}
