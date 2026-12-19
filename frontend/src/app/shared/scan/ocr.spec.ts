import { describe, expect, it } from 'vitest';
import { commonJs, confidentLines, toReadable, toTone } from './ocr';

describe('commonJs', () => {
  it('saca las exportaciones de `default` cuando el módulo CommonJS llega envuelto (build de producción)', () => {
    const inner = { createWorker: () => 1, OEM: { LSTM_ONLY: 1 } };
    expect(commonJs({ default: inner } as unknown as typeof inner)).toBe(inner);
  });

  it('deja el módulo tal cual cuando ya trae sus exportaciones (desarrollo)', () => {
    const flat = { createWorker: () => 1, OEM: { LSTM_ONLY: 1 }, default: {} };
    expect(commonJs(flat)).toBe(flat);
  });
});

describe('toReadable', () => {
  const pixels = (...grays: number[]) =>
    new Uint8ClampedArray(grays.flatMap((g) => [g, g, g, 255]));
  const grays = (data: Uint8ClampedArray) => Array.from(data).filter((_, i) => i % 4 === 0);

  it('estira el contraste de una foto apagada', () => {
    const data = pixels(150, 150, 150, 150, 100);
    toReadable(data);
    expect(grays(data)).toEqual([255, 255, 255, 255, 0]);
  });

  it('da la vuelta a la letra clara sobre fondo oscuro (el pie de muchas cartas)', () => {
    const data = pixels(20, 20, 20, 20, 230);
    toReadable(data);
    expect(grays(data)).toEqual([255, 255, 255, 255, 0]);
  });
});

describe('toTone (ADR-158)', () => {
  const rgb = (...px: number[][]) => new Uint8ClampedArray(px.flatMap((p) => [...p, 255]));
  const grays = (data: Uint8ClampedArray) => Array.from(data).filter((_, i) => i % 4 === 0);
  // Letra negra, letra blanca y un fondo rojo
  const scene = () => rgb([10, 10, 10], [250, 250, 250], [220, 30, 30]);

  it('letra oscura: el fondo de color se aclara y la letra sigue oscura', () => {
    const data = scene();
    toTone(data, 'dark');
    expect(grays(data)).toEqual([10, 250, 220]);
  });

  it('letra blanca: el dibujo de color se oscurece y la letra sigue clara', () => {
    const data = scene();
    toTone(data, 'light');
    expect(grays(data)).toEqual([10, 250, 30]);
  });
});

describe('confidentLines (ADR-159)', () => {
  const word = (text: string, confidence: number) => ({ text, confidence });

  it('se queda con las palabras leídas con seguridad y quita los renglones de ruido', () => {
    const blocks = [
      {
        paragraphs: [
          { lines: [{ words: [word('Charizard', 92), word('~»', 80), word('lI', 21)] }] },
          { lines: [{ words: [word('Wk', 30), word('rrq', 12)] }, { words: [word('120', 70)] }] },
        ],
      },
    ];
    expect(confidentLines(blocks, 55)).toBe('Charizard\n120');
  });

  it('sin el detalle de Tesseract, null (vale su texto tal cual)', () => {
    expect(confidentLines(null, 55)).toBeNull();
    expect(confidentLines(undefined, 55)).toBeNull();
  });
});
