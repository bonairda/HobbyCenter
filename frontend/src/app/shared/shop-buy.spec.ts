import { stageKey } from '../pages/shop/reservations';
import { methodsFor, orderTotal } from './shop-buy';

describe('shop orders', () => {
  it('only offers the payment methods that fit the delivery', () => {
    const all = ['IN_STORE', 'CASH_ON_DELIVERY', 'BIZUM', 'TRANSFER'];
    expect(methodsFor(all, 'PICKUP')).toEqual(['IN_STORE', 'BIZUM', 'TRANSFER']);
    expect(methodsFor(all, 'SHIPPING')).toEqual(['CASH_ON_DELIVERY', 'BIZUM', 'TRANSFER']);
  });

  it('adds shipping only when shipping', () => {
    expect(orderTotal(1500, 2, 'SHIPPING', 400)).toBe(3400);
    expect(orderTotal(1500, 2, 'PICKUP', 400)).toBe(3000);
    expect(orderTotal(1500, 1, 'SHIPPING', null)).toBe(1500);
  });

  it('names the stage of an open order', () => {
    const order = { kind: 'ORDER', status: 'CONFIRMED' };
    expect(stageKey(order)).toBe('shopBuy.stage.UNPAID');
    expect(stageKey({ ...order, paidAt: 'x' })).toBe('shopBuy.stage.PAID');
    expect(stageKey({ ...order, paidAt: 'x', shippedAt: 'y' })).toBe('shopBuy.stage.SHIPPED');
    expect(stageKey({ kind: 'RESERVATION', status: 'PENDING' })).toBe(
      'reservations.status.PENDING',
    );
  });
});
