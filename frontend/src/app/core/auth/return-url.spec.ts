import { keepReturn, safeReturnUrl } from './return-url';

describe('returnUrl', () => {
  it('keeps only paths of this app', () => {
    expect(safeReturnUrl('/marketplace/1?a=b')).toBe('/marketplace/1?a=b');
    for (const bad of [undefined, '', 'https://x.es', '//x.es', '/\\x.es', 'javascript:alert(1)']) {
      expect(safeReturnUrl(bad)).toBe('/');
      expect(keepReturn(bad)).toEqual({});
    }
    expect(keepReturn('/c/pokemon')).toEqual({ returnUrl: '/c/pokemon' });
  });
});
