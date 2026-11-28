/**
 * Agrupar mensajes seguidos en los chats entre usuarios (mercado y reservas): los de la misma
 * persona con menos de {@link GAP_MS} entre uno y otro forman un bloque; quién y la hora se
 * muestran una sola vez, en el último mensaje del bloque.
 */
const GAP_MS = 5 * 60 * 1000;

export interface ChatMessageLike {
  createdAt: string;
}

/** ¿El mensaje {@code i} sigue al anterior (misma persona y poco tiempo)? */
export function continuesGroup<T extends ChatMessageLike>(
  list: readonly T[],
  i: number,
  author: (m: T) => string,
): boolean {
  if (i <= 0) return false;
  const prev = list[i - 1];
  const cur = list[i];
  return (
    author(prev) === author(cur) &&
    new Date(cur.createdAt).getTime() - new Date(prev.createdAt).getTime() < GAP_MS
  );
}

/** ¿El mensaje {@code i} cierra su bloque (y lleva quién y la hora)? */
export function endsGroup<T extends ChatMessageLike>(
  list: readonly T[],
  i: number,
  author: (m: T) => string,
): boolean {
  return i === list.length - 1 || !continuesGroup(list, i + 1, author);
}
