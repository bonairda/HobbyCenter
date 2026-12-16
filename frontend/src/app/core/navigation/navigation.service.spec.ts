import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { myNavigation } from '../../api/fn/navigation-controller/my-navigation';
import { commonProviders, FakeApi } from '../../../testing/fakes';
import { AuthService } from '../auth/auth.service';
import { NavigationService } from './navigation.service';

const menu = (...games: string[]) => ({
  main: [],
  user: [],
  admin: [],
  shop: [],
  hobbies: [{ slug: 'tcg', name: 'Cartas', items: [], sections: games.map((code) => ({ code })) }],
});

describe('NavigationService', () => {
  let answer: () => unknown;
  let service: NavigationService;

  beforeEach(async () => {
    answer = () => menu('MAGIC', 'YUGIOH');
    TestBed.configureTestingModule({
      providers: [
        ...commonProviders(new FakeApi().on(myNavigation, () => answer())),
        {
          provide: AuthService,
          useValue: { me: signal({ id: 'u1' }), isAuthenticated: () => true },
        },
      ],
    });
    service = TestBed.inject(NavigationService);
    TestBed.tick();
    await vi.waitFor(() => expect(service.loaded()).toBe(true));
  });

  const games = () => service.nav().hobbies[0].sections.map((s) => s.code);

  it('picks up a card game imported while the app was open', async () => {
    answer = () => menu('MAGIC', 'POKEMON', 'YUGIOH');
    await service.refresh();
    expect(games()).toEqual(['MAGIC', 'POKEMON', 'YUGIOH']);
  });

  it('keeps the same menu when nothing changed or the request fails', async () => {
    const before = service.nav();
    await service.refresh();
    expect(service.nav()).toBe(before);
    answer = () => {
      throw new Error('offline');
    };
    await service.refresh();
    expect(service.nav()).toBe(before);
  });

  it('refreshes on coming back to the app, but not right away', async () => {
    answer = () => menu('MAGIC', 'POKEMON');
    document.dispatchEvent(new Event('visibilitychange'));
    await Promise.resolve();
    expect(games()).toEqual(['MAGIC', 'YUGIOH']);
    const now = Date.now();
    vi.spyOn(Date, 'now').mockReturnValue(now + 120_000);
    document.dispatchEvent(new Event('visibilitychange'));
    await vi.waitFor(() => expect(games()).toEqual(['MAGIC', 'POKEMON']));
    vi.restoreAllMocks();
  });
});
