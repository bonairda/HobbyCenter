import { matchingOptions, openOptions } from './facet-select';

describe('facet-select', () => {
  it('orders years newest first and other values alphabetically', () => {
    expect(openOptions({ '1999': 3, '2023': 10, '2001': 1 }, []).map((o) => o.value)).toEqual([
      '2023',
      '2001',
      '1999',
    ]);
    expect(
      openOptions({ Pikachu: 9, Charizard: 2 }, ['Bulbasaur']).map((o) => [o.value, o.count]),
    ).toEqual([
      ['Bulbasaur', 0],
      ['Charizard', 2],
      ['Pikachu', 9],
    ]);
  });

  it('finds values without accents or case and hides the chosen ones', () => {
    const options = openOptions({ 'Pokémon GO': 1, 'Base Set': 2, Jungle: 3 }, []);
    expect(matchingOptions(options, [], 'POKEMON').map((o) => o.value)).toEqual(['Pokémon GO']);
    expect(matchingOptions(options, ['Jungle'], '').map((o) => o.value)).toEqual([
      'Base Set',
      'Pokémon GO',
    ]);
  });
});
