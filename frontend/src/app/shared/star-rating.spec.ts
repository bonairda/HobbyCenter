import { byStar, OutOf5, ratingAt } from './star-rating';

describe('stars (ADR-302)', () => {
  it('picks half a star on the left side and a whole one on the right', () => {
    expect(ratingAt(1, 240)).toBe(1);
    expect(ratingAt(47, 240)).toBe(2);
    expect(ratingAt(169, 240)).toBe(8);
    expect(ratingAt(-20, 240)).toBe(1);
    expect(ratingAt(400, 240)).toBe(10);
  });

  it('shows ratings from 1 to 10 as up to five stars', () => {
    const pipe = new OutOf5();
    expect(pipe.transform(8, 'es')).toBe('4');
    expect(pipe.transform(9, 'es')).toBe('4,5');
    expect(pipe.transform(8, 'en', 1)).toBe('4.0');
  });

  it('groups halves with the star above', () => {
    expect(byStar([1, 2, 0, 0, 0, 0, 0, 3, 1, 1])).toEqual([3, 0, 0, 3, 2]);
  });
});
