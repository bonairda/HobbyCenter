import { DeckView } from '../../api/models/deck-view';

export const ZONES = ['EXTRA', 'MAIN', 'SIDE'] as const;
export type Zone = (typeof ZONES)[number];

const HEADERS: Record<Zone, string> = { EXTRA: 'Extra Deck', MAIN: 'Deck', SIDE: 'Sideboard' };

/** La lista del mazo como la entienden las webs de cartas y «Pegar una lista». */
export function deckText(deck: DeckView): string {
  return ZONES.map((zone) => {
    const cards = deck.cards.filter((c) => c.zone === zone);
    if (!cards.length) return '';
    return [
      HEADERS[zone],
      ...cards.map((c) => `${c.quantity} ${c.item.title}${print(c.item.detail)}`),
    ].join('\n');
  })
    .filter(Boolean)
    .join('\n\n');
}

/** El número, solo si es completo («OP01-016»): así se vuelve a encontrar la misma carta. */
function print(detail: string | undefined): string {
  const code = detail?.match(/\b[A-Z]{1,5}\d{0,3}[A-Z]{0,3}-[A-Z]{0,3}\d{2,4}\b/)?.[0];
  return code ? ` ${code}` : '';
}
