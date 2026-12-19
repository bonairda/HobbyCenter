import { NavigationError } from '@angular/router';

const KEY = 'hc.reloaded';
/** Si vuelve a fallar tan pronto, no era una versión anterior: no se entra en un bucle de recargas. */
const AGAIN_MS = 20_000;

/** Los navegadores no dan un código: cada uno lo cuenta con sus palabras. */
export function isMissingChunk(error: unknown): boolean {
  const message = error instanceof Error ? error.message : String(error);
  return /dynamically imported module|importing a module script|loading chunk|valid JavaScript MIME type/i.test(
    message,
  );
}

/**
 * Una pantalla que no se puede cargar porque la web se ha actualizado desde que se abrió (ADR-184):
 * se entra en ella cargando la página entera, que ya trae la versión nueva.
 */
export function openWithNewVersion(
  failed: Pick<NavigationError, 'url' | 'error'>,
  open: (url: string) => void = (url) => location.assign(url),
  storage: Pick<Storage, 'getItem' | 'setItem'> = sessionStorage,
  now = Date.now(),
): void {
  if (!isMissingChunk(failed.error)) return;
  if (now - Number(storage.getItem(KEY) ?? 0) < AGAIN_MS) return;
  storage.setItem(KEY, String(now));
  open(failed.url);
}
