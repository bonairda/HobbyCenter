import { describe, expect, it } from 'vitest';
import { Pacer, Unpacker } from './camera-film';
import { pack } from './film-sender';

describe('El vídeo por el servidor (ADR-366)', () => {
  it('las piezas salen enteras aunque lleguen cortadas por cualquier sitio', () => {
    const pieces = [
      { kind: 1, at: 1000.5, data: new Uint8Array([1, 2, 3]) },
      { kind: 3, at: 1040, data: new Uint8Array(0) },
      { kind: 2, at: 1080, data: new Uint8Array(300).fill(7) },
    ];
    const bytes = pieces.flatMap((p) => [...pack(p)]);
    for (const size of [1, 14, 1000]) {
      const unpacker = new Unpacker();
      const out = [];
      for (let i = 0; i < bytes.length; i += size) {
        out.push(...unpacker.add(new Uint8Array(bytes.slice(i, i + size))));
      }
      expect(out).toEqual(pieces);
    }
  });

  it('llegando a golpes, las imágenes salen seguidas', () => {
    const pacer = new Pacer();
    const shown: number[] = [];
    // Una cada 40 ms, que llegan de cuatro en cuatro; los relojes no coinciden
    for (let i = 0; i < 200; i++) shown.push(pacer.when(50_000 + i * 40, 160 * Math.ceil(i / 4)));
    const gaps = shown.slice(21).map((t, i) => t - shown[i + 20]);
    expect(Math.max(...gaps)).toBeLessThan(45);
    expect(Math.min(...gaps)).toBeGreaterThan(35);
  });

  it('un parón no deja retraso para siempre', () => {
    const pacer = new Pacer();
    const wait = (i: number, late: number) => pacer.when(i * 40, i * 40 + late) - (i * 40 + late);
    for (let i = 0; i < 50; i++) wait(i, 20);
    expect(wait(50, 500)).toBeLessThan(60);
    let last = 0;
    for (let i = 51; i < 1500; i++) last = wait(i, 20);
    expect(last).toBeLessThan(150);
  });
});
