import { UserItemView } from '../api/models/user-item-view';
import { percentOf, reached, remaining } from './item-progress';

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

  it('sin unidades, o sin haberlas apuntado, vale el porcentaje', () => {
    expect(percentOf(item({ percent: 40 }))).toBe(40);
    expect(percentOf(item({ percent: 40 }, 10))).toBe(40);
    expect(remaining(item({}))).toBeNull();
  });
});
