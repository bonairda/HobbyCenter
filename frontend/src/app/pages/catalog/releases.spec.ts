import { ItemCardView } from '../../api/models/item-card-view';
import { hasContent, reviewYears } from '../profile/year-review';
import { YearReviewView } from '../../api/models/year-review-view';
import { calendarWeeks, groupBySet, shiftMonth } from './releases';

describe('release calendar', () => {
  it('moves across years', () => {
    expect(shiftMonth('2026-12', 1)).toBe('2027-01');
    expect(shiftMonth('2027-01', -1)).toBe('2026-12');
  });

  it('lays a month out in weeks starting on Monday', () => {
    // Febrero de 2027 empieza en lunes y tiene 28 días: cuatro semanas justas
    const item = { id: 'x', releaseDate: '2027-02-10' } as ItemCardView;
    const weeks = calendarWeeks('2027-02', [item]);
    expect(weeks.length).toBe(4);
    expect(weeks[0][0].date).toBe('2027-02-01');
    expect(weeks[1][2].items.map((i) => i.id)).toEqual(['x']);
    // Diciembre de 2026 empieza en martes: un hueco antes del día 1
    expect(calendarWeeks('2026-12', [])[0][0].date).toBeNull();
    expect(calendarWeeks('2026-12', [])[0][1].day).toBe(1);
  });
});

describe('releases by set', () => {
  const card = (id: string, set?: string) =>
    ({ id, contentType: 'CARD', attributes: set ? { set } : {} }) as unknown as ItemCardView;

  it('puts the cards of one set together where the first one was', () => {
    const entries = groupBySet([
      card('a'),
      card('b1', 'Base Set'),
      card('c', 'Jungle'),
      card('b2', 'Base Set'),
      card('b3', 'Base Set'),
    ]);
    expect(entries.map((e) => e.set ?? e.items[0].id)).toEqual(['a', 'Base Set', 'c']);
    expect(entries[1].items.map((i) => i.id)).toEqual(['b1', 'b2', 'b3']);
  });

  it('leaves a couple of cards of a set on their own', () => {
    expect(groupBySet([card('x', 'Promo'), card('y', 'Promo')]).map((e) => e.key)).toEqual([
      'x',
      'y',
    ]);
  });
});

describe('year review', () => {
  it('lists the years from the newest', () => {
    expect(reviewYears(2026, 2024)).toEqual([2026, 2025, 2024]);
  });

  it('knows when there is nothing to tell', () => {
    const empty = {
      added: 0,
      completed: 0,
      sessions: 0,
      reviews: 0,
      achievements: [],
      goalsReached: 0,
    } as unknown as YearReviewView;
    expect(hasContent(empty)).toBe(false);
    expect(hasContent({ ...empty, reviews: 1 })).toBe(true);
  });
});
