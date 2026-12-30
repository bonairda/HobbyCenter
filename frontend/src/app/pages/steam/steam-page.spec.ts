import { TestBed } from '@angular/core/testing';
import { MatSnackBar } from '@angular/material/snack-bar';
import { provideRouter, Router } from '@angular/router';
import { addSteamGames } from '../../api/fn/steam-controller/add-steam-games';
import { confirmSteamLink } from '../../api/fn/steam-controller/confirm-steam-link';
import { getMySteam } from '../../api/fn/steam-controller/get-my-steam';
import { listTrackingStates } from '../../api/fn/collection-controller/list-tracking-states';
import { listMySteamGames } from '../../api/fn/steam-controller/list-my-steam-games';
import { SteamAccountView } from '../../api/models/steam-account-view';
import { SteamGameView } from '../../api/models/steam-game-view';
import { hours } from '../../shared/steam';
import { commonProviders, FakeApi } from '../../../testing/fakes';
import { SteamPage } from './steam-page';

const account: SteamAccountView = {
  enabled: true,
  linked: true,
  name: 'Ana',
  autoAdd: false,
  autoStatus: true,
  syncing: false,
  phaseDone: 0,
  phaseTotal: 0,
};
const game = (appId: string, change: Partial<SteamGameView> = {}): SteamGameView => ({
  appId,
  name: 'Juego ' + appId,
  itemId: 'item-' + appId,
  tracked: false,
  minutes: 0,
  minutes2Weeks: 0,
  unlocked: 0,
  achievements: 0,
  ...change,
});

interface Internals {
  ngOnInit: () => Promise<void>;
  error: () => string | null;
  games: () => SteamGameView[];
  canAdd: (g: SteamGameView) => boolean;
  toggle: (appId: string, on: boolean) => void;
  add: (all: boolean) => Promise<void>;
  choose: (g: SteamGameView, code: string) => void;
  chooseAll: (code: string | null) => void;
  statusOf: (g: SteamGameView) => string;
}

describe('SteamPage', () => {
  const messages: string[] = [];

  function create(api: FakeApi, inputs: Record<string, string> = {}): Internals {
    messages.length = 0;
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        ...commonProviders(api),
        { provide: MatSnackBar, useValue: { open: (m: string) => messages.push(m) } },
      ],
    }).overrideComponent(SteamPage, { set: { template: '', imports: [] } });
    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const fixture = TestBed.createComponent(SteamPage);
    for (const [name, value] of Object.entries(inputs)) fixture.componentRef.setInput(name, value);
    return fixture.componentInstance as unknown as Internals;
  }

  const api = () =>
    new FakeApi()
      .on(getMySteam, () => account)
      .on(listTrackingStates, () => [
        { code: 'BACKLOG', label: 'Pendiente' },
        { code: 'PLAYING', label: 'Jugando' },
        { code: 'DROPPED', label: 'Abandonado' },
      ])
      .on(confirmSteamLink, () => account)
      .on(listMySteamGames, () => ({ content: [game('1'), game('2')], totalElements: 2 }));

  it('finishes linking with the code and takes it out of the address', async () => {
    const fake = api();
    const page = create(fake, { steamCode: 'abc' });
    await page.ngOnInit();
    expect(fake.callsTo(confirmSteamLink)).toEqual([{ body: { code: 'abc' } }]);
    expect(TestBed.inject(Router).navigate).toHaveBeenCalledWith(['/h/gaming/steam'], {
      replaceUrl: true,
    });
    await vi.waitFor(() => expect(page.games()).toHaveLength(2));
  });

  it('explains a known error and never shows an unknown one as it comes', async () => {
    const page = create(api(), { steamError: 'steam-cancelled' });
    await page.ngOnInit();
    expect(page.error()).toBe('errors.steam-cancelled');
    TestBed.resetTestingModule();
    const other = create(api(), { steamError: '<b>algo</b>' });
    await other.ngOnInit();
    expect(other.error()).toBe('errors.generic');
  });

  it('adds only what is selected, and says why something was left out', async () => {
    const fake = api().on(addSteamGames, () => ({
      added: 0,
      failed: 1,
      error: 'entitlement-required',
    }));
    const page = create(fake);
    await page.ngOnInit();
    expect(page.canAdd(game('1'))).toBe(true);
    expect(page.canAdd(game('1', { tracked: true }))).toBe(false);
    expect(page.canAdd(game('1', { itemId: undefined }))).toBe(false);
    page.toggle('1', true);
    page.toggle('2', true);
    page.toggle('2', false);
    await page.add(false);
    expect(fake.callsTo(addSteamGames)).toEqual([{ body: { appIds: ['1'] } }]);
    expect(messages).toEqual(['steam.addedSome']);
  });

  it('says which status each game will get and lets me pick another', async () => {
    const fake = api().on(addSteamGames, () => ({ added: 2, failed: 0 }));
    const page = create(fake);
    await page.ngOnInit();
    const [one, two] = [game('1', { status: 'BACKLOG' }), game('2', { status: 'PLAYING' })];
    await vi.waitFor(() => expect(page.statusOf(one)).toBe('Pendiente'));
    page.chooseAll('DROPPED');
    expect(page.statusOf(two)).toBe('Abandonado');
    page.choose(one, 'PLAYING');
    expect(page.statusOf(one)).toBe('Jugando');
    // El que ya tiene no se cambia
    expect(page.statusOf({ ...two, tracked: true })).toBe('Jugando');
    await page.add(true);
    expect(fake.callsTo(addSteamGames)).toEqual([
      { body: { status: 'DROPPED', statuses: { '1': 'PLAYING' } } },
    ]);
  });

  it('writes the time like Steam does', () => {
    expect(hours(45, 'es')).toBe('45 min');
    expect(hours(90, 'es')).toBe('1,5 h');
    expect(hours(123456, 'en')).toBe('2,058 h');
  });
});
