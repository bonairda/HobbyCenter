import { canAddAt } from './add-menu';

describe('canAddAt', () => {
  it('shows «Añadir» where there are hobbies, items or lists to add', () => {
    for (const url of ['/', '/?x=1', '/search?q=a', '/explore', '/lists', '/lists/1']) {
      expect(canAddAt(url), url).toBe(true);
    }
    for (const end of ['', '/catalog', '/catalog/manga', '/collection', '/lists/list:1']) {
      expect(canAddAt('/h/anime' + end), end).toBe(true);
    }
  });

  it('hides it on item pages, forms and screens about something else', () => {
    for (const url of ['/settings', '/admin/people', '/messages/1', '/support', '/import']) {
      expect(canAddAt(url), url).toBe(false);
    }
    for (const end of [
      '/items/1',
      '/items/new',
      '/scan',
      '/choose',
      '/collection/import',
      '/news',
    ]) {
      expect(canAddAt('/h/anime' + end), end).toBe(false);
    }
  });
});
