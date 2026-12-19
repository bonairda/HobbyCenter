import { isUpcoming } from './release';

describe('isUpcoming', () => {
  const now = new Date(2026, 11, 19, 23, 30);

  it('is upcoming until its day in the person calendar', () => {
    expect(isUpcoming('2026-12-20', now)).toBe(true);
    expect(isUpcoming('2027-01-08', now)).toBe(true);
    expect(isUpcoming('2026-12-19', now)).toBe(false);
    expect(isUpcoming('2020-01-01', now)).toBe(false);
  });

  it('counts as released without a date', () => {
    expect(isUpcoming(null, now)).toBe(false);
    expect(isUpcoming(undefined, now)).toBe(false);
  });
});
