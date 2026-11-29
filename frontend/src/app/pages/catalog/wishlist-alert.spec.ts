import { TestBed } from '@angular/core/testing';
import { getMyWishlistAlert } from '../../api/fn/collection-controller/get-my-wishlist-alert';
import { saveMyWishlistAlert } from '../../api/fn/collection-controller/save-my-wishlist-alert';
import { commonProviders, FakeApi } from '../../../testing/fakes';
import { WishlistAlert } from './wishlist-alert';

interface AlertInternals {
  max: () => number | null;
  draft: number | string | null;
  saveMax: () => void;
}

describe('WishlistAlert', () => {
  it('shows the maximum in euros and saves it in cents', async () => {
    const api = new FakeApi()
      .on(getMyWishlistAlert, () => ({ enabled: true, maxPriceCents: 2050, currency: 'EUR' }))
      .on(saveMyWishlistAlert, (p) => p.body);
    TestBed.configureTestingModule({
      imports: [WishlistAlert],
      providers: commonProviders(api),
    }).overrideComponent(WishlistAlert, { set: { template: '', imports: [] } });
    const fixture = TestBed.createComponent(WishlistAlert);
    fixture.componentRef.setInput('itemId', 'i1');
    fixture.detectChanges();
    await fixture.whenStable();
    const c = fixture.componentInstance as unknown as AlertInternals;
    expect(c.max()).toBe(20.5);

    c.draft = '15.99';
    c.saveMax();
    await fixture.whenStable();
    expect(api.callsTo(saveMyWishlistAlert).at(-1)).toEqual({
      itemId: 'i1',
      body: { enabled: true, maxPriceCents: 1599, currency: 'EUR' },
    });

    // Vaciarlo quita el máximo; un valor no válido no se guarda
    c.draft = '';
    c.saveMax();
    c.draft = '-3';
    c.saveMax();
    await fixture.whenStable();
    expect(api.callsTo(saveMyWishlistAlert)).toHaveLength(2);
    expect(api.callsTo(saveMyWishlistAlert).at(-1)).toMatchObject({
      body: { maxPriceCents: undefined },
    });
  });
});
