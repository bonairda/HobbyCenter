import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatSnackBar } from '@angular/material/snack-bar';
import { NavigationEnd, provideRouter, Router } from '@angular/router';
import { Subject } from 'rxjs';
import { commonProviders, FakeApi } from '../../../testing/fakes';
import { updateMyPreferences } from '../../api/fn/me-controller/update-my-preferences';
import { StartView } from '../../api/models/start-view';
import { AuthService } from '../auth/auth.service';
import { HobbySections } from './hobby-sections.service';
import { NavigationService } from './navigation.service';
import { MAX_SHORTCUTS, ShortcutsService } from './shortcuts.service';
import { StartService } from './start.service';

describe('StartService', () => {
  const me = signal<unknown>(null);
  let api: FakeApi;
  let events: Subject<unknown>;
  const said = vi.fn();

  function open(start: StartView): StartService {
    me.set({ id: 'u1', settings: { start } });
    api = new FakeApi().on(updateMyPreferences, () => ({}));
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        ...commonProviders(api),
        { provide: AuthService, useValue: { me, isAuthenticated: () => true } },
        { provide: NavigationService, useValue: { nav: signal({ hobbies: [{ slug: 'tcg' }] }) } },
        {
          provide: HobbySections,
          useValue: { current: (s: string) => (s === 'tcg' ? { code: 'POKEMON' } : null) },
        },
        { provide: MatSnackBar, useValue: { open: said } },
      ],
    });
    events = new Subject();
    vi.spyOn(TestBed.inject(Router), 'events', 'get').mockReturnValue(events as never);
    return TestBed.inject(StartService);
  }
  const visit = (url: string) => events.next(new NavigationEnd(1, url, url));

  beforeEach(() => {
    sessionStorage.clear();
    localStorage.clear();
    said.mockClear();
  });

  it('abre con el hobby elegido solo la primera vez', () => {
    const start = open({ open: 'HOBBY', hobby: 'tcg', section: 'POKEMON', shortcuts: [] });
    expect(start.opening()).toEqual({ slug: 'tcg', section: 'POKEMON' });
    visit('/h/tcg?section=POKEMON');
    expect(start.opening()).toBeNull();
  });

  it('quien entra por un enlace y pulsa Inicio va a Inicio', () => {
    const start = open({ open: 'HOBBY', hobby: 'tcg', shortcuts: [] });
    visit('/messages');
    expect(start.opening()).toBeNull();
  });

  it('recuerda el último hobby y su sección, no la pantalla de elegirla', () => {
    const start = open({ open: 'LAST', shortcuts: [] });
    expect(start.opening()).toBeNull();
    visit('/h/tcg/catalog');
    visit('/h/anime/choose');
    expect(JSON.parse(localStorage.getItem('hc.last-hobby')!)).toEqual({
      slug: 'tcg',
      section: 'POKEMON',
    });
  });

  it('pone y quita una pantalla, sin pasar del máximo', async () => {
    open({ open: 'HOME', shortcuts: [] });
    const start = TestBed.inject(ShortcutsService);
    const here = start.shortcutOf('/h/tcg/catalog?q=x');
    expect(here).toEqual({ route: '/h/tcg/catalog', section: 'POKEMON' });
    start.toggle(here);
    expect(start.pinned(here)).toBe(true);
    start.toggle(here);
    expect(start.shortcuts()).toEqual([]);

    for (let i = 0; i < MAX_SHORTCUTS; i++) start.toggle({ route: '/lists/' + i });
    expect(start.toggle({ route: '/otra' })).toBe(false);
    expect(start.shortcuts()).toHaveLength(MAX_SHORTCUTS);
    expect(said).toHaveBeenCalledOnce();
  });

  it('si no se puede guardar, vuelve a lo que había', async () => {
    open({ open: 'HOME', shortcuts: [] });
    const start = TestBed.inject(ShortcutsService);
    api.on(updateMyPreferences, () => {
      throw new Error('sin red');
    });
    start.toggle({ route: '/lists' });
    expect(start.shortcuts()).toHaveLength(1);
    await vi.waitFor(() => expect(start.shortcuts()).toHaveLength(0));
  });
});
