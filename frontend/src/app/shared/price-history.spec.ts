import { money } from './money';
import { sparkline } from './price-history';

describe('sparkline', () => {
  it('scales the values to the canvas, highest at the top', () => {
    expect(sparkline([100, 300, 200], 200, 50)).toBe('0.0,46.0 100.0,4.0 200.0,25.0');
  });

  it('draws a flat line for one value and nothing for none', () => {
    expect(sparkline([500], 240, 56)).toBe('0,28 240,28');
    expect(sparkline([])).toBe('');
  });

  it('formats money in the language of the person', () => {
    expect(money(1850, 'EUR', 'es')).toMatch(/18,50\s€/);
  });
});
