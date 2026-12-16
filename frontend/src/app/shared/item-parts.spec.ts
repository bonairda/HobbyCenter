import { partRanges } from './item-parts';

describe('partRanges', () => {
  it('splits the parts in ranges and closes the last one', () => {
    expect(partRanges(120, 50)).toEqual(['1–50', '51–100', '101–120']);
    expect(partRanges(51, 50)).toEqual(['1–50', '51']);
    expect(partRanges(0, 50)).toEqual([]);
  });
});
