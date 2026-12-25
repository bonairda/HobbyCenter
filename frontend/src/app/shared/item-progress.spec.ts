import { UserItemView } from '../api/models/user-item-view';
import { achievementsOf, percentOf, reached, remaining } from './item-progress';

const item = (progress: object, total?: number) =>
  ({
    progress,
    units: total === undefined ? [] : [{ key: 'episode', label: '', plural: '', total }],
  }) as unknown as UserItemView;

describe('por dónde va uno', () => {
  it('sale de los episodios si se sabe cuántos tiene', () => {
    const u = item({ episode: 6 }, 24);
    expect([reached(u), percentOf(u), remaining(u)]).toEqual([6, 25, 18]);
  });

  it('en los juegos sale de los logros', () => {
    const u = item({ achievements: 12, achievementsTotal: 48, percent: 25 });
    expect(achievementsOf(u)).toEqual({ unlocked: 12, total: 48 });
    expect(percentOf(u)).toBe(25);
  });

  it('sin nada que contar no hay progreso; un porcentaje de antes vale si hay episodios', () => {
    expect(percentOf(item({ percent: 40 }))).toBe(0);
    expect(achievementsOf(item({ percent: 40 }))).toBeNull();
    expect(percentOf(item({ percent: 40 }, 10))).toBe(40);
    expect(remaining(item({}))).toBeNull();
  });
});
