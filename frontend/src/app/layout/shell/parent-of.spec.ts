import { parentOf } from './shell';

describe('parentOf', () => {
  it.each([
    ['/h/tcg/lists/3?page=2', '/h/tcg/lists'],
    ['/h/tcg/items/1', '/h/tcg'],
    ['/h/tcg', '/'],
    ['/admin/items/pending', '/admin'],
    ['/c/retro/t/5', '/c/retro'],
    ['/c/retro', '/communities'],
    ['/lists', '/'],
    ['/u/ana', '/'],
    ['/u/ana/year/2026', '/u/ana'],
    ['/shop/cromos/team', '/shop/cromos'],
  ])('%s cuelga de %s', (url, parent) => expect(parentOf(url)).toBe(parent));
});
