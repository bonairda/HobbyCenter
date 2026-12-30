import { describe, expect, it } from 'vitest';
import { ScanTextView } from '../../api/models/scan-text-view';
import { boxQuad, FoundQuad } from './card-quad';
import { framing, LATE_MS, LATEST_MS, LiveCard } from './live-card';

const at = (w: number, x = (1 - w) / 2): FoundQuad => ({
  corners: boxQuad({ x, y: 0.1, w, h: 0.75 }),
  score: 0.9,
});
const CARD = at(0.7);
const ONE = new Float32Array([1, 0]);
const TWO = new Float32Array([0, 1]);
const is = (id: string) =>
  ({ items: [{ id, title: id }], exactItemId: id, seen: true }) as unknown as ScanTextView;
const unsure = { items: [], seen: false } as unknown as ScanTextView;

describe('framing', () => {
  it('bien colocada, lejos o cortada', () => {
    expect([framing(CARD), framing(at(0.3)), framing(at(0.7, 0.4)), framing(null)]).toEqual([
      'good',
      'far',
      'none',
      'none',
    ]);
  });
});

describe('LiveCard (ADR-218)', () => {
  it('es esa cuando dos imágenes coinciden, aunque no esté quieta', () => {
    const live = new LiveCard();
    expect(live.look(CARD, ONE, 0)).toBe('ask');
    // Una pregunta cada vez
    expect(live.look(CARD, ONE, 300)).toBe('idle');
    live.answer(is('a'), ONE, 300);
    expect(live.look(at(0.7, 0.1), ONE, 310)).toBe('ask');
    live.answer(is('b'), ONE, 400);
    expect(live.known).toBeNull();
    expect(live.look(at(0.7, 0.2), ONE, 600)).toBe('ask');
    live.answer(is('a'), ONE, 700);
    expect(live.look(CARD, ONE, 710)).toBe('known');
  });

  it('la cogida no se repite, tampoco con otra luz; otra encima o la misma retirada, sí', () => {
    const live = new LiveCard();
    live.look(CARD, ONE, 0);
    live.answer(is('a'), ONE, 50);
    live.look(CARD, ONE, 300);
    live.answer(is('a'), ONE, 350);
    live.take(ONE);
    expect(live.look(CARD, ONE, 600)).toBe('idle');
    // Un brillo la hace parecer otra
    expect(live.look(CARD, TWO, 900)).toBe('ask');
    live.answer(is('a'), TWO, 950);
    expect(live.look(CARD, TWO, 1300)).toBe('idle');
    // Otra encima
    expect(live.look(CARD, ONE, 1600)).toBe('ask');
    live.answer(is('b'), ONE, 1650);
    // Retirada
    live.take(ONE);
    live.look(null, TWO, 2000);
    expect(live.look(CARD, ONE, 2500)).toBe('ask');
  });

  it('la misma otra vez es otra copia si antes se ha retirado (ADR-376)', () => {
    const live = new LiveCard();
    expect(live.gone).toBe(true);
    live.look(CARD, ONE, 0);
    live.take(ONE);
    // Se le escapan los bordes pero sigue ahí, o se pierde un momento
    live.look(null, ONE, 2000);
    live.look(null, TWO, 2500);
    live.look(CARD, ONE, 2700);
    expect(live.gone).toBe(false);
    live.look(null, TWO, 3000);
    live.look(null, TWO, 3400);
    expect(live.gone).toBe(true);
    live.look(CARD, ONE, 3500);
    expect(live.gone).toBe(true);
    live.take(ONE);
    expect(live.gone).toBe(false);
  });

  it('si no se reconoce se hace la foto, también con pulso', () => {
    const live = new LiveCard();
    live.look(CARD, ONE, 0);
    live.answer(unsure, ONE, 100);
    live.look(CARD, ONE, LATE_MS - 100);
    expect(live.look(CARD, ONE, LATE_MS)).toBe('late');

    const shaky = new LiveCard();
    shaky.look(CARD, ONE, 0);
    // Un borde perdido un momento no vuelve a empezar la cuenta
    shaky.look(null, ONE, 1000);
    shaky.look(at(0.7, 0.05), ONE, 1100);
    expect(shaky.look(CARD, ONE, LATE_MS + 50)).not.toBe('late');
    expect(shaky.look(at(0.7, 0.05), ONE, LATEST_MS)).toBe('late');
  });

  it('sin ver los bordes también pregunta, pero no hace fotos a ciegas; sin conexión, espera', () => {
    const live = new LiveCard();
    expect(live.look(null, ONE, 0)).toBe('ask');
    live.answer(unsure, ONE, 50);
    expect(live.look(null, ONE, 300)).toBe('idle');
    expect(live.look(null, ONE, 700)).toBe('ask');
    live.answer(null, ONE, 750);
    expect(live.look(null, ONE, 2000)).toBe('idle');
    expect(live.look(null, ONE, 9000)).toBe('ask');
  });
});
