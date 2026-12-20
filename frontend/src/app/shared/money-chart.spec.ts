import { ticks } from './money-chart';
import { periodLabel, periodShort } from './money-period';

describe('ticks', () => {
  it('da escalones redondos que cubren los datos', () => {
    expect(ticks(0, 8700)).toEqual([0, 5000, 10000]);
    expect(ticks(0, 0)).toEqual([0, 50, 100]);
    const some = ticks(20100, 23400);
    expect(some[0]).toBeLessThanOrEqual(20100);
    expect(some[some.length - 1]).toBeGreaterThanOrEqual(23400);
  });
});

describe('periodLabel', () => {
  it('nombra la semana, el mes y el año', () => {
    expect(periodLabel('2026-12-01', 'MONTH', 'es')).toBe('diciembre de 2026');
    expect(periodLabel('2026-01-01', 'YEAR', 'es')).toBe('2026');
    expect(periodLabel('2026-12-14', 'WEEK', 'es')).toContain('20');
    expect(periodShort('2026-12-14', 'WEEK', 'es')).toBe('14/12');
    expect(periodShort('2026-12-01', 'MONTH', 'en')).toBe('Dec');
  });
});
