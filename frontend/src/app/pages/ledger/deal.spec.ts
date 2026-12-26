import { cashFor, dealKind, percentOf, tradePercent } from './deal';

describe('a qué porcentaje sale (ADR-295)', () => {
  it('vale 100 y paga 80: al 80 %', () => {
    expect(percentOf(8000, 10000)).toBe(80);
    expect(percentOf(8000, null)).toBeNull();
    expect(percentOf(8000, 0)).toBeNull();
    expect(percentOf(900, 5)).toBeNull();
    expect(percentOf(null, 10000)).toBeNull();
  });

  it('en un intercambio cuenta lo que se pone, con el dinero', () => {
    const table = { given: 5000, received: 10000, cashGiven: 3000, cashReceived: 0 };
    expect(tradePercent(table)).toBe(80);
  });

  it('si me dan dinero, estoy vendiendo: cuenta lo que me llevo, con el dinero (ADR-323)', () => {
    const table = { given: 24425, received: 10, cashGiven: 0, cashReceived: 18500 };
    expect(tradePercent(table)).toBe(76);
    expect(dealKind(table)).toBe('sold');
    expect(
      tradePercent({ given: 10000, received: 5000, cashGiven: 1000, cashReceived: 4000 }),
    ).toBe(80);
  });

  it('con un lado solo de dinero, la venta o la compra', () => {
    expect(tradePercent({ given: 10000, received: 0, cashGiven: 0, cashReceived: 7000 })).toBe(70);
    expect(tradePercent({ given: 0, received: 10000, cashGiven: 6500, cashReceived: 0 })).toBe(65);
    expect(tradePercent({ given: 0, received: 0, cashGiven: 0, cashReceived: 0 })).toBeNull();
  });

  it('dice el dinero que falta para llegar a uno', () => {
    expect(cashFor(80, 5000, 10000)).toEqual({ cashGiven: 3000, cashReceived: 0 });
    expect(cashFor(80, 10000, 3000)).toEqual({ cashGiven: 0, cashReceived: 5000 });
    expect(cashFor(100, 9000, 10000)).toEqual({ cashGiven: 1000, cashReceived: 0 });
    // Ya se lleva más de lo que pide: sin dinero
    expect(cashFor(80, 9000, 10000)).toEqual({ cashGiven: 0, cashReceived: 0 });
  });
});
