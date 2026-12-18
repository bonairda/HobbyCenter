import { primarySections } from './hobby-tabs';

describe('hobby bar sections', () => {
  const items = ['home', 'catalog', 'collection', 'wishlist', 'lists', 'news', 'community'].map(
    (id) => ({ id }),
  );

  it('takes the first five when the administration chose none', () => {
    expect(primarySections(items, []).map((i) => i.id)).toEqual([
      'home',
      'catalog',
      'collection',
      'wishlist',
      'lists',
    ]);
  });

  it('keeps the home and the chosen ones, in menu order', () => {
    expect(primarySections(items, ['community', 'catalog']).map((i) => i.id)).toEqual([
      'home',
      'catalog',
      'community',
    ]);
  });
});
