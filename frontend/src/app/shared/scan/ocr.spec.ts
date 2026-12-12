import { describe, expect, it } from 'vitest';
import { commonJs } from './ocr';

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
