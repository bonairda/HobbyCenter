import { readStates, writeStates } from './tracking-states-editor';

describe('tracking states editor', () => {
  it('reads what the hobby has configured', () => {
    const states = readStates({
      states: [
        { code: 'IN_PROGRESS', label: { es: 'En curso' }, labels: { ANIME: { es: 'Viendo' } } },
        { code: 'ON_HOLD', label: { es: 'En pausa' }, types: ['MANGA'] },
      ],
    });
    expect(states.map((s) => s.code)).toEqual(['IN_PROGRESS', 'ON_HOLD']);
    expect(states[0].labels['ANIME']).toEqual({ es: 'Viendo' });
    expect(states[1].types).toEqual(['MANGA']);
    expect(readStates({})).toEqual([]);
  });

  it('saves only what is filled in and the names of the types it applies to', () => {
    expect(
      writeStates([
        {
          code: ' playing ',
          label: { es: 'Jugando', en: ' ' },
          types: ['GAME'],
          labels: { GAME: { es: 'Jugando' }, ANIME: { es: 'Viendo' }, DLC: { es: '' } },
        },
        { code: 'DONE', label: { es: 'Hecho' }, types: [], labels: {} },
      ]),
    ).toEqual([
      {
        code: 'PLAYING',
        label: { es: 'Jugando' },
        types: ['GAME'],
        labels: { GAME: { es: 'Jugando' } },
      },
      { code: 'DONE', label: { es: 'Hecho' } },
    ]);
  });
});
