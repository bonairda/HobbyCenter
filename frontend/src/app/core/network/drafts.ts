import { savedOwner } from './saved-copies';

/** Lo que se estaba escribiendo y no se ha enviado (ADR-329): en este dispositivo y de cada persona. */
const PREFIX = 'hc-draft:';

const address = (key: string) => {
  const owner = savedOwner();
  return owner ? PREFIX + owner + ':' + key : null;
};

export function readDraft<T>(key: string): T | null {
  const at = address(key);
  try {
    const text = at && localStorage.getItem(at);
    return text ? (JSON.parse(text) as T) : null;
  } catch {
    return null;
  }
}

/** Con null, se borra. */
export function writeDraft(key: string, value: unknown): void {
  const at = address(key);
  if (!at) return;
  try {
    if (value === null) localStorage.removeItem(at);
    else localStorage.setItem(at, JSON.stringify(value));
  } catch {
    // Sin sitio en el dispositivo: se sigue sin borrador
  }
}

/** Al cerrar sesión no queda nada escrito a medias. */
export function forgetDrafts(): void {
  try {
    for (const key of Object.keys(localStorage)) {
      if (key.startsWith(PREFIX)) localStorage.removeItem(key);
    }
  } catch {
    // Sin almacenamiento no hay borradores
  }
}
