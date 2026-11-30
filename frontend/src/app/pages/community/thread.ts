/** Niveles de sangría como mucho; más hondo, la respuesta va al último nivel con «en respuesta a». */
export const MAX_DEPTH = 3;

export interface ThreadRow<T> {
  post: T;
  /** 0 = mensaje suelto; 1..MAX_DEPTH = respuesta sangrada. */
  depth: number;
  /** Mostrar «en respuesta a @persona» (el mensaje respondido no está aquí o ya no se sangra más). */
  quote: boolean;
}

/**
 * Ordena los mensajes de una página de un tema en cascada (Fase 25): cada respuesta va justo
 * debajo del mensaje al que contesta, y los mensajes sueltos siguen su orden. Las respuestas al
 * mensaje inicial del tema ({@code questionId}) no se sangran: son la conversación normal.
 */
export function threadPosts<T extends { id: string; replyToId?: string | null }>(
  posts: T[],
  questionId?: string | null,
): ThreadRow<T>[] {
  const index = new Map(posts.map((p, i) => [p.id, i]));
  const children = new Map<string, T[]>();
  const roots: T[] = [];
  posts.forEach((p, i) => {
    const parent = p.replyToId;
    const parentIndex = parent ? index.get(parent) : undefined;
    // Solo cuelga de un mensaje anterior de esta misma página (así no hay ciclos)
    if (parent && parent !== questionId && parentIndex !== undefined && parentIndex < i) {
      const list = children.get(parent) ?? [];
      list.push(p);
      children.set(parent, list);
    } else {
      roots.push(p);
    }
  });
  const rows: ThreadRow<T>[] = [];
  const visit = (post: T, depth: number, parentDepth: number | null) => {
    const missingParent =
      !!post.replyToId && post.replyToId !== questionId && !index.has(post.replyToId);
    rows.push({
      post,
      depth,
      quote: missingParent || (parentDepth !== null && parentDepth >= MAX_DEPTH),
    });
    for (const child of children.get(post.id) ?? []) {
      visit(child, Math.min(depth + 1, MAX_DEPTH), depth);
    }
  };
  roots.forEach((r) => visit(r, 0, null));
  return rows;
}
