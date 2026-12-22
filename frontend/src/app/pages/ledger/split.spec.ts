import { share, splitPurchase } from './split';

describe('splitPurchase', () => {
  const line = (fixed: number | null, value: number | null, units = 1) => ({ fixed, value, units });

  it('splits by what each thing is worth and always adds up', () => {
    const r = splitPurchase(4000, [line(null, 3000), line(null, 1000), line(null, 1000)], 'VALUE');
    expect(r.cents).toEqual([2400, 800, 800]);
    const odd = splitPurchase(1000, [line(null, 1), line(null, 1), line(null, 1)], 'VALUE');
    expect(odd.cents).toEqual([333, 334, 333]);
    expect(odd.cents.reduce((a, b) => a! + b!, 0)).toBe(1000);
  });

  it('keeps the amounts typed by hand and splits the rest', () => {
    const r = splitPurchase(5000, [line(2000, 9999), line(null, 100, 2), line(null, 400)], 'VALUE');
    expect(r.cents).toEqual([2000, 1000, 2000]);
    expect(splitPurchase(1000, [line(2000, 1), line(null, 1)], 'VALUE').over).toBe(true);
  });

  it('uses the average for what has no price, and equal parts when asked or nothing is priced', () => {
    expect(
      splitPurchase(600, [line(null, 100), line(null, 300), line(null, null)], 'VALUE').cents,
    ).toEqual([100, 300, 200]);
    expect(splitPurchase(600, [line(null, 100), line(null, 500, 2)], 'EQUAL').cents).toEqual([
      200, 400,
    ]);
    expect(splitPurchase(600, [line(null, null), line(null, null)], 'VALUE').cents).toEqual([
      300, 300,
    ]);
  });

  it('spreads shipping or a discount when every amount is typed', () => {
    const r = splitPurchase(1100, [line(600, null), line(400, null)], 'VALUE');
    expect(r).toEqual({ cents: [660, 440], spread: 100, over: false });
    expect(splitPurchase(900, [line(600, null), line(400, null)], 'VALUE').cents).toEqual([
      540, 360,
    ]);
  });

  it('without a total, only what was typed is known', () => {
    expect(splitPurchase(null, [line(500, 1), line(null, 1)], 'VALUE').cents).toEqual([500, null]);
    expect(share(0, [1, 2])).toEqual([0, 0]);
  });
});
