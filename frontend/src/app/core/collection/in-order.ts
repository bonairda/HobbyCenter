const last = new Map<string, Promise<unknown>>();

/**
 * Los cambios de un mismo item salen de uno en uno y en el orden en que se pulsaron: con mala red
 * los botones no esperan al servidor, y dos envíos a la vez podrían llegar al revés (ADR-281).
 */
export function inOrder<T>(itemId: string, send: () => Promise<T>): Promise<T> {
  const before = last.get(itemId);
  const sent = before ? before.catch(() => undefined).then(send) : send();
  last.set(itemId, sent);
  const forget = () => {
    if (last.get(itemId) === sent) last.delete(itemId);
  };
  sent.then(forget, forget);
  return sent;
}
