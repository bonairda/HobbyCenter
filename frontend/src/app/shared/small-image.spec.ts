import { smallImage } from './small-image';

describe('smallImage', () => {
  it('pide la pequeña solo de nuestras miniaturas', () => {
    expect(smallImage('/api/v1/files/abc?size=thumb')).toBe('/api/v1/files/abc?size=small');
    expect(smallImage('/api/v1/files/abc')).toBe('/api/v1/files/abc');
    expect(smallImage('https://otra.web/a.jpg?size=thumb')).toBe(
      'https://otra.web/a.jpg?size=thumb',
    );
    expect(smallImage(undefined)).toBeUndefined();
    expect(smallImage(null)).toBeNull();
  });
});
