import { describe, expect, it } from 'vitest';
import { photoArea } from './card-photo';

describe('photoArea', () => {
  const close = (a: number, b: number) => expect(a).toBeCloseTo(b, 3);

  it('misma proporción: la misma parte', () => {
    const area = photoArea(
      { w: 1080, h: 1920 },
      { w: 2160, h: 3840 },
      { x: 0.1, y: 0.2, w: 0.5, h: 0.5 },
    )!;
    close(area.x, 0.1);
    close(area.y, 0.2);
    close(area.w, 0.5);
  });

  it('vídeo 9:16 y foto 3:4 (ADR-158): el vídeo es el centro de la foto, a lo alto', () => {
    // La foto es más ancha: el vídeo ocupa (9/16)/(3/4) = 75 % de su ancho
    const area = photoArea({ w: 1440, h: 2560 }, { w: 3000, h: 4000 })!;
    close(area.x, 0.125);
    close(area.w, 0.75);
    close(area.y, 0);
    close(area.h, 1);
  });

  it('una en vertical y otra en horizontal: no se sabe cómo están giradas', () => {
    expect(photoArea({ w: 1440, h: 2560 }, { w: 4000, h: 3000 })).toBeNull();
  });
});
