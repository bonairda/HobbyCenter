import { pick } from './quick-tracking.service';

describe('quick tracking buttons', () => {
  it('takes each hobby own names for in progress, completed and planned', () => {
    const anime = pick([
      { code: 'PLANNED', label: 'Pendiente' },
      { code: 'WATCHING', label: 'Viendo' },
      { code: 'COMPLETED', label: 'Visto' },
      { code: 'DROPPED', label: 'Abandonado' },
    ]);
    expect(anime.map((s) => [s.kind, s.code, s.label])).toEqual([
      ['IN_PROGRESS', 'WATCHING', 'Viendo'],
      ['COMPLETED', 'COMPLETED', 'Visto'],
      ['PLANNED', 'PLANNED', 'Pendiente'],
    ]);
  });

  it('uses the equivalent states and leaves out what the hobby does not have', () => {
    const games = pick([
      { code: 'BACKLOG', label: 'Pendiente' },
      { code: 'PLAYING', label: 'Jugando' },
    ]);
    expect(games.map((s) => s.code)).toEqual(['PLAYING', 'BACKLOG']);
    expect(pick([])).toEqual([]);
  });
});
