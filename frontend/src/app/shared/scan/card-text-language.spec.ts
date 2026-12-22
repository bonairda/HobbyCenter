import { describe, expect, it } from 'vitest';
import { cardTextLanguage } from './card-text-language';

describe('cardTextLanguage (ADR-215)', () => {
  const texts: [string, string][] = [
    [
      'EN',
      'Flip a coin. If heads, your opponent’s Active Pokémon is now Paralyzed. weakness resistance retreat',
    ],
    [
      'ES',
      'Lanza 1 moneda. Si sale cara, el Pokémon Activo de tu rival pasa a estar Paralizado. debilidad resistencia retirada',
    ],
    [
      'FR',
      'Lancez une pièce. Si c’est face, le Pokémon Actif de votre adversaire est maintenant Paralysé. faiblesse resistance retraite',
    ],
    [
      'DE',
      'Wirf 1 Münze. Bei Kopf ist das Aktive Pokémon deines Gegners jetzt paralysiert. Schwäche Resistenz Rückzug',
    ],
    [
      'IT',
      'Lancia una moneta. Se esce testa, il Pokémon attivo del tuo avversario viene paralizzato. debolezza resistenza ritirata',
    ],
    [
      'PT',
      'Jogue uma moeda. Se sair cara, o Pokémon Ativo do seu oponente agora está Paralisado. fraqueza resistência recuo',
    ],
    ['EN', 'Whenever this creature attacks, draw a card, then discard a card from your hand.'],
    [
      'ES',
      'Siempre que esta criatura ataque, roba una carta y luego descarta una carta de tu mano.',
    ],
  ];
  for (const [language, text] of texts) {
    it(`${language}: ${text.slice(0, 30)}`, () => expect(cardTextLanguage(text)).toBe(language));
  }

  it('el código impreso junto al de la colección', () => {
    expect(cardTextLanguage('SVI ES 025/198')).toBe('ES');
    expect(cardTextLanguage('R 0284\nFDN • JP  Ana Artist')).toBe('JA');
  });

  it('sin nada claro, ninguno', () => {
    expect(cardTextLanguage('')).toBeNull();
    expect(cardTextLanguage('w ~ iil 23 rn')).toBeNull();
    expect(cardTextLanguage('carta')).toBeNull();
  });
});
