import { cleanCode, isIsbn } from './barcode';

describe('barcode helpers', () => {
  it('keeps only product codes', () => {
    expect(cleanCode(' 978-0-441-01359-3 ')).toBe('9780441013593');
    expect(cleanCode('044101359x')).toBe('044101359X');
    expect(cleanCode('12345')).toBeNull();
    expect(cleanCode('https://example.com')).toBeNull();
    expect(cleanCode(null)).toBeNull();
  });

  it('recognizes ISBNs', () => {
    expect(isIsbn('9780441013593')).toBe(true);
    expect(isIsbn('0441013597')).toBe(true);
    expect(isIsbn('5010993689637')).toBe(false);
  });
});
