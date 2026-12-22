import { describe, expect, it } from 'vitest';
import { DeckView } from '../../api/models/deck-view';
import { deckText } from './deck-text';

const card = (title: string, zone: string, quantity: number, detail?: string) => ({
  item: { id: title, title, hobby: 'tcg', contentType: 'CARD', detail },
  zone,
  quantity,
  owned: 0,
});

describe('deckText', () => {
  it('writes each zone under its heading, with the full number when there is one', () => {
    const deck = {
      cards: [
        card('Nami', 'MAIN', 4, 'Romance Dawn · OP01-016'),
        card('Zoro', 'EXTRA', 1, 'Romance Dawn · OP01-001'),
        card('Pikachu', 'MAIN', 2, 'Base Set · 58'),
      ],
    } as unknown as DeckView;
    expect(deckText(deck)).toBe('Extra Deck\n1 Zoro OP01-001\n\nDeck\n4 Nami OP01-016\n2 Pikachu');
  });
});
