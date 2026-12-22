import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { countMyUnreadThreads } from '../../api/fn/messaging-controller/count-my-unread-threads';
import { markInboxThreadRead } from '../../api/fn/messaging-controller/mark-inbox-thread-read';
import { commonProviders, FakeApi } from '../../../testing/fakes';
import { AuthService } from '../auth/auth.service';
import { NotificationService } from '../notifications/notification.service';
import { MessagesService } from './messages.service';

describe('MessagesService', () => {
  function setup(authenticated: boolean, impersonating = false) {
    let unread = 3;
    const api = new FakeApi()
      .on(countMyUnreadThreads, () => ({ count: unread }))
      .on(markInboxThreadRead, () => {
        unread = 2;
      });
    const auth = {
      isAuthenticated: signal(authenticated),
      impersonating: signal(impersonating ? { username: 'x', until: 0 } : null),
    };
    const notifications = { pushes: signal(0), chats: signal(0) };
    TestBed.configureTestingModule({
      providers: [
        ...commonProviders(api),
        { provide: AuthService, useValue: auth },
        { provide: NotificationService, useValue: notifications },
      ],
    });
    const service = TestBed.inject(MessagesService);
    TestBed.tick();
    return { api, service, auth, notifications };
  }

  it('counts unread threads when signed in and recounts when a thread is read', async () => {
    const { api, service } = setup(true);
    await vi.waitFor(() => expect(service.unread()).toBe(3));
    service.read('MARKETPLACE', 't1');
    await vi.waitFor(() => expect(service.unread()).toBe(2));
    expect(api.callsTo(markInboxThreadRead)).toEqual([
      { body: { source: 'MARKETPLACE', threadId: 't1' } },
    ]);
  });

  it('recounts when something arrives in a chat, with or without a notification', async () => {
    const { api, service, notifications } = setup(true);
    await vi.waitFor(() => expect(service.unread()).toBe(3));
    notifications.chats.set(1);
    TestBed.tick();
    await vi.waitFor(() => expect(api.callsTo(countMyUnreadThreads)).toHaveLength(2));
  });

  it('stays at zero signed out and does not mark reads while viewing as someone else', async () => {
    const out = setup(false);
    expect(out.service.unread()).toBe(0);
    expect(out.api.callsTo(countMyUnreadThreads)).toHaveLength(0);
    TestBed.resetTestingModule();
    const viewing = setup(true, true);
    viewing.service.read('RESERVATION', 'r1');
    expect(viewing.api.callsTo(markInboxThreadRead)).toHaveLength(0);
  });
});
