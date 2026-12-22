import { cardmarketIn } from './language-prices';

describe('cardmarketIn', () => {
  it('adds the language only where Cardmarket can filter', () => {
    const url = 'https://www.cardmarket.com/en/Pokemon/Products?idProduct=5';
    expect(cardmarketIn(url, 'JA')).toBe(url + '&language=7');
    expect(
      cardmarketIn('https://www.cardmarket.com/en/Magic/Products/Search?q=x', 'JA'),
    ).toBeNull();
    expect(cardmarketIn('https://example.com/?idProduct=5', 'JA')).toBeNull();
    expect(cardmarketIn('javascript:alert(1)', 'JA')).toBeNull();
    expect(cardmarketIn(undefined, 'JA')).toBeNull();
  });
});
