import { canPayProtected } from './protected-payment';

describe('canPayProtected', () => {
  const tx = { role: 'BUYER', status: 'AGREED', amountCents: 2500 };
  const on = { enabled: true, feePercent: 5, holdDays: 14 };

  it('is hidden while protected payments are disabled', () => {
    expect(canPayProtected({ ...on, enabled: false }, tx, null)).toBe(false);
    expect(canPayProtected(null, tx, null)).toBe(false);
  });

  it('is only for the buyer of an agreed transaction with an amount', () => {
    expect(canPayProtected(on, tx, null)).toBe(true);
    expect(canPayProtected(on, { ...tx, role: 'SELLER' }, null)).toBe(false);
    expect(canPayProtected(on, { ...tx, status: 'SHIPPED' }, null)).toBe(false);
    expect(canPayProtected(on, { ...tx, amountCents: undefined }, null)).toBe(false);
  });

  it('cannot pay twice', () => {
    const p = { id: 'p', status: 'HELD', amountCents: 2500, feeCents: 125, currency: 'EUR' };
    expect(canPayProtected(on, tx, p)).toBe(false);
    expect(canPayProtected(on, tx, { ...p, status: 'FAILED' })).toBe(true);
  });
});
