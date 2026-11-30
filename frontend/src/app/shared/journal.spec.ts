import { byMonth } from '../pages/collection/journal-page';
import { goalPercent } from '../pages/profile/goals';
import { defaultKind, minutesText, todayIso } from './journal';
import { JournalEntryView } from '../api/models/journal-entry-view';

describe('journal helpers', () => {
  it('picks the usual kind of each hobby', () => {
    expect(defaultKind('books')).toBe('READ');
    expect(defaultKind('screen')).toBe('WATCH');
    expect(defaultKind('juegos-de-mesa')).toBe('PLAY');
    expect(defaultKind('lego')).toBe('SESSION');
  });

  it('writes durations in hours and minutes', () => {
    expect(minutesText(90)).toBe('1 h 30 min');
    expect(minutesText(120)).toBe('2 h');
    expect(minutesText(45)).toBe('45 min');
    expect(minutesText(null)).toBe('');
  });

  it('formats today as an ISO date in local time', () => {
    expect(todayIso(new Date(2027, 0, 5, 23, 30))).toBe('2027-01-05');
  });

  it('groups entries by month keeping their order', () => {
    const e = (id: string, day: string) => ({ id, day }) as JournalEntryView;
    const groups = byMonth([e('a', '2027-03-20'), e('b', '2027-03-02'), e('c', '2027-01-15')]);
    expect(groups.map((g) => [g.month, g.entries.map((x) => x.id)])).toEqual([
      ['2027-03', ['a', 'b']],
      ['2027-01', ['c']],
    ]);
  });

  it('caps the goal progress at 100%', () => {
    expect(goalPercent({ progress: 15, target: 30 })).toBe(50);
    expect(goalPercent({ progress: 40, target: 30 })).toBe(100);
  });
});
