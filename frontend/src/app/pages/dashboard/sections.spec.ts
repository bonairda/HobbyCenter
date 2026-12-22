import { groupBySection, scopesOf } from './sections';

const w = (widget: string, config: Record<string, unknown> = {}) => ({ widget, config });

describe('dashboard sections', () => {
  const widgets = [
    w('NOTE'),
    w('SECTION', { hobby: 'tcg' }),
    w('NEWS'),
    w('SECTION', { part: 'POKEMON', level: 2 }),
    w('GOALS'),
    w('SECTION', { part: 'MAGIC', level: 2 }),
    w('SECTION', { title: 'Lo demás' }),
    w('NOTE'),
  ];

  it('groups the widgets under the section above them', () => {
    const groups = groupBySection(widgets);
    expect(groups.map((g) => [g.head?.config['part'] ?? null, g.nested, g.widgets.length])).toEqual(
      [
        [null, false, 1],
        [null, false, 1],
        ['POKEMON', true, 1],
        ['MAGIC', true, 0],
        [null, false, 1],
      ],
    );
    expect(groupBySection([])).toEqual([]);
  });

  it('gives every widget the hobby and category of its section', () => {
    expect(scopesOf(widgets, { hobby: '', part: '' }).map((s) => `${s.hobby}:${s.part}`)).toEqual([
      ':',
      'tcg:',
      'tcg:',
      'tcg:POKEMON',
      'tcg:POKEMON',
      'tcg:MAGIC',
      ':',
      ':',
    ]);
  });

  it('never leaves the hobby of the dashboard', () => {
    const own = scopesOf([w('SECTION', { hobby: 'lego', part: 'MANGA' })], {
      hobby: 'anime-manga',
      part: '',
    });
    expect(own).toEqual([{ hobby: 'anime-manga', part: 'MANGA' }]);
  });
});
