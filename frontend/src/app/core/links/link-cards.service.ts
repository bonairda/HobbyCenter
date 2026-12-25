import { inject, Injectable, signal } from '@angular/core';
import { Api } from '../../api/api';
import { resolveLinkCards } from '../../api/fn/links-controller/resolve-link-cards';
import { LinkCardView } from '../../api/models/link-card-view';

const BATCH = 30;

/** Icono de cada cosa que se puede enlazar, para cuando no tiene imagen. */
export const LINK_ICONS: Record<string, string> = {
  ITEM: 'image',
  LISTING: 'sell',
  COMMUNITY: 'groups',
  TOPIC: 'forum',
  LIST: 'list',
  SET: 'style',
  DASHBOARD: 'dashboard',
  SHOP: 'storefront',
  PERSON: 'person',
};

/** Qué es un enlace a la app, por su dirección (sin preguntar al servidor); null si no es de aquí. */
export function linkKind(url: string): string | null {
  const own = url.startsWith(location.origin + '/') ? url.slice(location.origin.length) : url;
  if (!own.startsWith('/')) return null;
  const [a, b, c, d] = own.split(/[?#]/)[0].split('/').slice(1);
  if (a === 'h' && d) return c === 'items' ? 'ITEM' : c === 'lists' || c === 'sets' ? 'LIST' : null;
  if (!b) return null;
  if (a === 'c') return c === 't' ? 'TOPIC' : 'COMMUNITY';
  return (
    { marketplace: 'LISTING', lists: 'LIST', d: 'DASHBOARD', s: 'SHOP', u: 'PERSON' }[a] ?? null
  );
}

/** Direcciones completas que hay en un texto. */
const URLS = /https?:\/\/[^\s<>"«»|]+/gi;

/** Los enlaces de la app de un texto, dichos con palabras («Anuncio»), para un resumen de una línea. */
export function sayLinks(text: string, name: (kind: string) => string): string {
  return text.replace(URLS, (url) => {
    const kind = linkKind(url);
    return kind ? name(kind) : url;
  });
}

/**
 * Título e imagen de los enlaces a la app (ADR-315). El servidor solo contesta por lo que quien mira
 * puede ver; se pregunta una vez por cada enlace.
 */
@Injectable({ providedIn: 'root' })
export class LinkCardsService {
  private readonly api = inject(Api);
  private readonly asked = new Set<string>();
  /** Por la dirección tal como se escribió. */
  readonly cards = signal<ReadonlyMap<string, LinkCardView>>(new Map());

  load(urls: string[]): void {
    const pending = [...new Set(urls)].filter((u) => !this.asked.has(u));
    pending.forEach((u) => this.asked.add(u));
    for (let i = 0; i < pending.length; i += BATCH) {
      const batch = pending.slice(i, i + BATCH);
      // A la propia web se la nombra sin dominio: puede abrirse desde varias direcciones
      const asked = new Map(
        batch.map((u) => [
          u.startsWith(location.origin + '/') ? u.slice(location.origin.length) : u,
          u,
        ]),
      );
      this.api
        .invoke(resolveLinkCards, { body: { urls: [...asked.keys()] } })
        .then((found) =>
          this.cards.update((m) => {
            const next = new Map(m);
            for (const f of found) next.set(asked.get(f.url) ?? f.url, f);
            return next;
          }),
        )
        // Sin conexión: se vuelve a intentar la próxima vez que haga falta
        .catch(() => batch.forEach((u) => this.asked.delete(u)));
    }
  }
}
