import { describe, expect, it } from 'vitest';
import { commonJs, toReadable } from './ocr';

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
