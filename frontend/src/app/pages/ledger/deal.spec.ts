import { cashFor, percentOf, tradePercent } from './deal';

describe('a qué porcentaje sale (ADR-295)', () => {
  it('vale 100 y paga 80: al 80 %', () => {
    expect(percentOf(8000, 10000)).toBe(80);
    expect(percentOf(8000, null)).toBeNull();
    expect(percentOf(8000, 0)).toBeNull();
    expect(percentOf(null, 10000)).toBeNull();
  });

  it('en un intercambio cuenta lo que se pone, con el dinero', () => {
    const table = { given: 5000, received: 10000, cashGiven: 3000, cashReceived: 0 };
    expect(tradePercent(table)).toBe(80);
    // El dinero de vuelta se descuenta
    expect(tradePercent({ ...table, given: 9000, cashGiven: 0, cashReceived: 1000 })).toBe(80);
  });

  it('con un lado solo de dinero, la venta o la compra', () => {
    expect(tradePercent({ given: 10000, received: 0, cashGiven: 0, cashReceived: 7000 })).toBe(70);
    expect(tradePercent({ given: 0, received: 10000, cashGiven: 6500, cashReceived: 0 })).toBe(65);
    expect(tradePercent({ given: 0, received: 0, cashGiven: 0, cashReceived: 0 })).toBeNull();
  });

  it('dice el dinero que falta para llegar a uno', () => {
    expect(cashFor(80, 5000, 10000)).toEqual({ cashGiven: 3000, cashReceived: 0 });
    expect(cashFor(80, 9000, 10000)).toEqual({ cashGiven: 0, cashReceived: 1000 });
  });
});
