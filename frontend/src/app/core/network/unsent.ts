import type { Pending } from './outbox.service';
import { savedOwner } from './saved-copies';

const KEY = 'hc.unsent';
const TAB = 'hc.tab:' + Math.random().toString(36).slice(2);
let count = 0;

interface Unsent extends Pending {
  id: string;
  tab: string;
}

/** Un cambio de la colección, como habría que enviarlo si esta pestaña se cierra antes. */
export interface UnsentChange {
  method: 'PUT' | 'PATCH';
  url: string;
  body: unknown;
}

export const itemPatch = (itemId: string, body: unknown): UnsentChange => ({
  method: 'PATCH',
  url: `/api/v1/me/items/${itemId}`,
  body,
});

/**
 * Apunta en el dispositivo un cambio que aún no ha confirmado el servidor (ADR-284). Si la web se
 * cierra antes, lo envía la cola al volver a abrirla.
 * @returns para borrarlo, cuando ya se sabe qué ha pasado con él
 */
export function keepUnsent(change: UnsentChange): () => void {
  const user = savedOwner();
  if (!user) return () => undefined;
  holdTab();
  const id = `${TAB}:${++count}`;
  write([...read(), { ...change, user, id, tab: TAB }]);
  return () => write(read().filter((u) => u.id !== id));
}

/** Entrega lo que dejaron las pestañas que ya no están; solo se olvida si {@code take} lo guarda. */
export async function adoptUnsent(take: (left: Pending[]) => boolean): Promise<void> {
  if (!read().length) return;
  const open = new Set([TAB]);
  try {
    const locks = await navigator.locks?.query();
    for (const l of locks?.held ?? []) if (l.name) open.add(l.name);
  } catch {
    // Sin cerrojos no se sabe qué otras pestañas hay: repetir un cambio da igual
  }
  hand(take, (tab) => !open.has(tab));
  // Una pestaña recién cerrada aún puede tener su cerrojo (ADR-284): se recoge al soltarlo
  for (const tab of new Set(read().map((u) => u.tab)))
    if (tab !== TAB && open.has(tab))
      void navigator.locks.request(tab, () => hand(take, (t) => t === tab)).catch(() => undefined);
}

function hand(take: (left: Pending[]) => boolean, gone: (tab: string) => boolean): void {
  const left = read().filter((u) => gone(u.tab));
  if (!left.length) return;
  const pending = left.map(({ user, method, url, body }) => ({ user, method, url, body }));
  if (take(pending)) write(read().filter((u) => !gone(u.tab)));
}

let held = false;

/** Mientras la pestaña vive tiene su cerrojo; el navegador lo suelta al cerrarse, también de golpe. */
function holdTab(): void {
  if (held) return;
  held = true;
  void navigator.locks?.request(TAB, () => new Promise(() => undefined)).catch(() => undefined);
}

function read(): Unsent[] {
  try {
    const value = JSON.parse(localStorage.getItem(KEY) ?? '[]') as unknown;
    return Array.isArray(value) ? (value as Unsent[]) : [];
  } catch {
    return [];
  }
}

function write(all: Unsent[]): void {
  try {
    if (all.length) localStorage.setItem(KEY, JSON.stringify(all));
    else localStorage.removeItem(KEY);
  } catch {
    // Sin sitio: el cambio se envía igual, solo no sobrevive a cerrar
  }
}
