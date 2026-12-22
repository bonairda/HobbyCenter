import { itemFact, sourceScore } from './item-facts';

describe('datos de la tarjeta de un item', () => {
  it('enseña cuántos episodios, tomos o temporadas tiene', () => {
    expect(itemFact({ episodes: 25, seasons: 2 })).toEqual({
      key: 'items.facts.episodes',
      count: 25,
    });
    expect(itemFact({ volumes: 24, chapters: 232 })?.key).toBe('items.facts.volumes');
    expect(itemFact({ episodes: 0 })).toBeNull();
    expect(itemFact(null)).toBeNull();
  });

  it('solo da por buena una nota de 0 a 100', () => {
    expect(sourceScore({ score: 84.6 })).toEqual({ key: 'score', value: 85 });
    expect(sourceScore({ rating: 77 })?.value).toBe(77);
    expect(sourceScore({ rating: 1200 })).toBeNull();
    expect(sourceScore({ rating: 'B' })).toBeNull();
  });
});
