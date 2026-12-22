import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { getMyItem } from '../api/fn/collection-controller/get-my-item';
import { listMyItemIds } from '../api/fn/collection-controller/list-my-item-ids';
import { patchMyItem } from '../api/fn/collection-controller/patch-my-item';
import { AuthService } from '../core/auth/auth.service';
import { MyItems } from '../core/collection/my-items.service';
import { QuickTracking } from '../core/collection/quick-tracking.service';
import { commonProviders, FakeApi } from '../../testing/fakes';
import { QuickAdd } from './quick-add';

interface Internals {
  add(step: 1 | -1): void;
  wish(on: boolean): Promise<void>;
  track(code: string | null): Promise<void>;
  copies: () => number;
  wished: () => boolean;
  status: () => string | null;
}

describe('QuickAdd', () => {
  const sent: unknown[] = [];
  let fails = false;

  function create() {
    sent.length = 0;
    fails = false;
    const api = new FakeApi()
      .on(listMyItemIds, () => ({
        collection: [],
        wishlist: ['i1'],
        tracking: {},
        reminders: [],
        quantities: {},
      }))
      .on(getMyItem, () => ({ itemId: 'i1', quantity: 1 }))
      .on(patchMyItem, (p: unknown) => {
        if (fails) throw new Error('sin conexión');
        const { body } = p as { body: { quantity?: number } };
        sent.push(body);
        return { quantity: body.quantity ?? 1 };
      });
    TestBed.configureTestingModule({
      imports: [QuickAdd],
      providers: [
        ...commonProviders(api),
        { provide: AuthService, useValue: { isAuthenticated: signal(true) } },
        {
          provide: QuickTracking,
          useValue: { offer: () => signal({ collect: true, wish: true, states: [] }) },
        },
      ],
    }).overrideComponent(QuickAdd, { set: { template: '', imports: [] } });
    const fixture = TestBed.createComponent(QuickAdd);
    fixture.componentRef.setInput('itemId', 'i1');
    fixture.componentRef.setInput('hobby', 'tcg');
    fixture.componentRef.setInput('contentType', 'CARD');
    fixture.detectChanges();
    return { fixture, c: fixture.componentInstance as unknown as Internals };
  }
  const settle = () => new Promise((r) => setTimeout(r, 0));

  it('añade la primera al momento, la quita de deseos y junta las demás en una sola petición', async () => {
    const { fixture, c } = create();
    await settle();
    expect(c.wished()).toBe(true);
    c.add(1);
    await settle();
    expect(sent).toEqual([{ inCollection: true }]);
    expect(c.copies()).toBe(1);
    expect(c.wished()).toBe(false);
    c.add(1);
    c.add(1);
    c.add(1);
    expect(c.copies()).toBe(4);
    expect(sent.length).toBe(1);
    // La tarjeta desaparece antes de guardar: no se pierde
    fixture.destroy();
    await settle();
    expect(sent[1]).toEqual({ quantity: 4 });
  });

  it('quitar la última la saca de la colección', async () => {
    const { c } = create();
    await settle();
    c.add(1);
    await settle();
    c.add(-1);
    await settle();
    await settle();
    expect(c.copies()).toBe(0);
    expect(sent.at(-1)).toEqual({ inCollection: false });
  });

  it('si falla, deja todo como estaba', async () => {
    const { c } = create();
    await settle();
    fails = true;
    await c.wish(false);
    expect(c.wished()).toBe(true);
    await c.track('PLAYING');
    expect(c.status()).toBeNull();
    c.add(1);
    await settle();
    expect(c.copies()).toBe(0);
    expect(TestBed.inject(MyItems).wishlist().has('i1')).toBe(true);
  });
});
