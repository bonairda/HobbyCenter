import { validWhen, whenRange } from './release-when';

describe('cuándo salió', () => {
  const today = new Date(2026, 0, 15);

  it('turns the choice into days', () => {
    expect(whenRange('', today)).toEqual({});
    expect(whenRange('d30', today)).toEqual({
      releasedFrom: '2025-12-16',
      releasedTo: '2026-01-15',
    });
    expect(whenRange('2024', today)).toEqual({
      releasedFrom: '2024-01-01',
      releasedTo: '2024-12-31',
    });
    expect(whenRange('2024-02', today)).toEqual({
      releasedFrom: '2024-02-01',
      releasedTo: '2024-02-29',
    });
    expect(whenRange('old', today)).toEqual({ releasedTo: '1949-12-31' });
  });

  it('ignores what it does not know', () => {
    expect(validWhen('2024-13')).toBe('');
    expect(validWhen('ayer')).toBe('');
    expect(validWhen(null)).toBe('');
    expect(validWhen('2024-06')).toBe('2024-06');
  });
});
