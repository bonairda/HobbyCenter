import { seriesPercent } from './my-series';

describe('seriesPercent', () => {
  it('rounds the share of the series that is owned', () => {
    expect(seriesPercent({ owned: 1, total: 3 })).toBe(33);
    expect(seriesPercent({ owned: 3, total: 3 })).toBe(100);
  });

  it('is zero for an empty series', () => {
    expect(seriesPercent({ owned: 0, total: 0 })).toBe(0);
  });
});
