import { TrackingStateView } from '../../api/models/tracking-state-view';
import { otherState, pick } from './quick-tracking.service';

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

  it('finishing a game is the quick button; completing it, only when it is the current state', () => {
    const states = [
      { code: 'PLAYING', label: 'Jugando' },
      { code: 'FINISHED', label: 'Terminado' },
      { code: 'COMPLETED', label: 'Completado' },
    ];
    expect(pick(states).map((s) => s.label)).toEqual(['Jugando', 'Terminado']);
    expect(otherState(states, 'COMPLETED')).toMatchObject({
      label: 'Completado',
      icon: 'emoji_events',
    });
  });

  it('has a button for what is on hold or dropped, only when it is the current state', () => {
    const states = [{ code: 'ON_HOLD', label: 'En pausa' }] as TrackingStateView[];
    expect(otherState(states, 'ON_HOLD')).toEqual({
      kind: 'OTHER',
      code: 'ON_HOLD',
      label: 'En pausa',
      icon: 'pause_circle',
    });
    expect(otherState(states, 'NOPE')).toBeNull();
  });
});
