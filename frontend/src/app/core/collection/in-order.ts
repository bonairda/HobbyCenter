import { keepUnsent, UnsentChange } from '../network/unsent';

const last = new Map<string, Promise<unknown>>();

/**
 * Los cambios de un mismo item salen de uno en uno y en el orden en que se pulsaron: con mala red
 * los botones no esperan al servidor, y dos envíos a la vez podrían llegar al revés (ADR-281).
 * @param change lo mismo, para enviarlo al volver a abrir si la web se cierra antes (ADR-284)
 */
export function inOrder<T>(
  itemId: string,
  send: () => Promise<T>,
  change?: UnsentChange,
): Promise<T> {
  const settled = change ? keepUnsent(change) : () => undefined;
  const before = last.get(itemId);
  const sent = before ? before.catch(() => undefined).then(send) : send();
  last.set(itemId, sent);
  const forget = () => {
    settled();
    if (last.get(itemId) === sent) last.delete(itemId);
  };
  sent.then(forget, forget);
  return sent;
}
