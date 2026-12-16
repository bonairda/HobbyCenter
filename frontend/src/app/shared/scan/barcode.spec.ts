import { cleanCode, isIsbn, visibleCrop } from './barcode';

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

describe('visibleCrop', () => {
  it('descuenta lo que recorta object-fit: cover', () => {
    // Vídeo vertical 1080×1920 en una caja 300×300: se ve todo el ancho y el centro del alto
    const view = { x: 10, y: 20, w: 300, h: 300 };
    const all = visibleCrop({ w: 1080, h: 1920 }, view, view);
    expect(all.x).toBeCloseTo(0);
    expect(all.w).toBeCloseTo(1);
    expect(all.h).toBeCloseTo(300 / (1920 * (300 / 1080)));
    expect(all.y).toBeCloseTo((1 - all.h) / 2);
  });

  it('una zona dentro del recuadro', () => {
    const view = { x: 0, y: 0, w: 400, h: 300 };
    expect(visibleCrop({ w: 800, h: 600 }, view, { x: 40, y: 30, w: 200, h: 60 })).toEqual({
      x: 0.1,
      y: 0.1,
      w: 0.5,
      h: 0.2,
    });
  });
});
