const KEY = 'hc.updated';
/** Si se tarda más en volver, ya no viene a cuento. */
const FRESH_MS = 30_000;
/** Tapa la app hasta que llega la animación, para que no se vea un instante y desaparezca. */
const COVER = 'hc-arriving';

/** Antes de recargar: a la vuelta se cuenta que ya está (ADR-311). */
export function leaveForNewVersion(now = Date.now()): void {
  try {
    sessionStorage.setItem(KEY, String(now));
  } catch {
    // Sin almacenamiento se recarga igual, sin animación
  }
}

/** Al arrancar: si se viene de actualizar, tapa la app y enseña la llegada. */
export async function arriveFromUpdate(show: () => Promise<void>, now = Date.now()): Promise<void> {
  let left = 0;
  try {
    left = Number(sessionStorage.getItem(KEY) ?? 0);
    sessionStorage.removeItem(KEY);
  } catch {
    return;
  }
  if (!left || now - left > FRESH_MS) return;
  const html = document.documentElement.classList;
  html.add(COVER);
  try {
    await show();
  } catch {
    // Es un adorno: si no carga, se entra sin él
  } finally {
    html.remove(COVER);
  }
}
