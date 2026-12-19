import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { addReleaseReminder } from '../api/fn/collection-controller/add-release-reminder';
import { listMyItemIds } from '../api/fn/collection-controller/list-my-item-ids';
import { removeReleaseReminder } from '../api/fn/collection-controller/remove-release-reminder';
import { AuthService } from '../core/auth/auth.service';
import { QuickState, QuickTracking } from '../core/collection/quick-tracking.service';
import { ReleaseReminders } from '../core/collection/release-reminders.service';
import { commonProviders, FakeApi } from '../../testing/fakes';
import { QuickTrack } from './quick-track';

interface Internals {
  upcoming: () => boolean;
  states: () => QuickState[] | null;
}

const STATES = [
  { kind: 'IN_PROGRESS', code: 'PLAYING', label: 'Jugando', icon: '' },
  { kind: 'COMPLETED', code: 'COMPLETED', label: 'Completado', icon: '' },
  { kind: 'PLANNED', code: 'BACKLOG', label: 'Pendiente', icon: '' },
] as QuickState[];

describe('QuickTrack', () => {
  function create(releaseDate: string | null) {
    const api = new FakeApi()
      .on(listMyItemIds, () => ({ collection: [], wishlist: [], tracking: {}, reminders: [] }))
      .on(addReleaseReminder, () => undefined)
      .on(removeReleaseReminder, () => undefined);
    TestBed.configureTestingModule({
      imports: [QuickTrack],
      providers: [
        ...commonProviders(api),
        { provide: AuthService, useValue: { isAuthenticated: signal(true) } },
        { provide: QuickTracking, useValue: { forType: () => signal(STATES) } },
      ],
    }).overrideComponent(QuickTrack, { set: { template: '', imports: [] } });
    const fixture = TestBed.createComponent(QuickTrack);
    fixture.componentRef.setInput('itemId', 'i1');
    fixture.componentRef.setInput('hobby', 'gaming');
    fixture.componentRef.setInput('contentType', 'GAME');
    fixture.componentRef.setInput('releaseDate', releaseDate);
    fixture.detectChanges();
    return { api, fixture, c: fixture.componentInstance as unknown as Internals };
  }

  it('only offers planning and a reminder for what is not out yet', async () => {
    const { api, fixture, c } = create('2999-01-01');
    expect(c.upcoming()).toBe(true);
    expect(c.states()?.map((s) => s.code)).toEqual(['BACKLOG']);

    await fixture.whenStable();
    const reminders = TestBed.inject(ReleaseReminders);
    await reminders.toggle('i1');
    expect(reminders.has('i1')).toBe(true);
    await reminders.toggle('i1');
    expect(reminders.has('i1')).toBe(false);
    expect(api.callsTo(addReleaseReminder)).toEqual([{ itemId: 'i1' }]);
    expect(api.callsTo(removeReleaseReminder)).toEqual([{ itemId: 'i1' }]);
  });

  it('offers every state once it is out', () => {
    expect(
      create('2020-01-01')
        .c.states()
        ?.map((s) => s.code),
    ).toEqual(['PLAYING', 'COMPLETED', 'BACKLOG']);
  });
});
