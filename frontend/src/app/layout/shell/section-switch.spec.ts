import { HobbyNav } from '../../api/models/hobby-nav';
import { placeIn } from './section-switch';

describe('cambiar de juego en la barra (ADR-369)', () => {
  const cards = {
    slug: 'tcg',
    items: ['/h/tcg', '/h/tcg/catalog', '/h/tcg/scan', '/h/tcg/sets'].map((route) => ({ route })),
  } as unknown as HobbyNav;

  it('se queda en el apartado en el que se está, sin los filtros del otro juego', () => {
    expect(placeIn(cards, '/h/tcg/catalog/CARD?attr=set:Base')).toBe('/h/tcg/catalog');
    expect(placeIn(cards, '/h/tcg/scan/history')).toBe('/h/tcg/scan');
  });

  it('desde una carta suelta, al inicio del hobby', () => {
    expect(placeIn(cards, '/h/tcg/items/123')).toBe('/h/tcg');
    expect(placeIn({ slug: 'tcg', items: [] }, '/h/tcg/x')).toBe('/h/tcg');
  });
});
