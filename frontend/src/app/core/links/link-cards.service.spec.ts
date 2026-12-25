import { linkKind, sayLinks } from './link-cards.service';

describe('linkKind', () => {
  it('says what a link of the app is, and nothing about the rest', () => {
    const at = (path: string) => linkKind(location.origin + path);
    expect(at('/marketplace/1')).toBe('LISTING');
    expect(at('/c/pokemon')).toBe('COMMUNITY');
    expect(at('/c/pokemon/t/1?page=2')).toBe('TOPIC');
    expect(at('/h/tcg/items/1')).toBe('ITEM');
    expect(at('/h/tcg/lists/abc')).toBe('LIST');
    expect(at('/u/ana')).toBe('PERSON');
    expect(at('/settings')).toBeNull();
    expect(linkKind('https://example.com/c/pokemon')).toBeNull();
  });

  it('names them inside a text', () => {
    const say = (text: string) => sayLinks(text, (k) => `[${k}]`);
    expect(say(`Mira ${location.origin}/c/x y https://example.com/c/x`)).toBe(
      'Mira [COMMUNITY] y https://example.com/c/x',
    );
  });
});
