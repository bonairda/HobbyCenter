import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { getConversation } from '../../api/fn/messaging-controller/get-conversation';
import { replyInConversation } from '../../api/fn/messaging-controller/reply-in-conversation';
import { deleteDirectMessage } from '../../api/fn/messaging-controller/delete-direct-message';
import { getMessagingAvailability } from '../../api/fn/messaging-controller/get-messaging-availability';
import { sendDirectMessage } from '../../api/fn/messaging-controller/send-direct-message';
import { resolveLinkCards } from '../../api/fn/links-controller/resolve-link-cards';
import { DirectConversationView } from '../../api/models/direct-conversation-view';
import { MessagesService } from '../../core/messages/messages.service';
import { NotificationService } from '../../core/notifications/notification.service';
import { commonProviders, FakeApi } from '../../../testing/fakes';
import { Conversation } from './conversation';

const msg = (id: string, mine: boolean, body: string) => ({
  id,
  mine,
  body,
  createdAt: '2026-11-30T10:00:00Z',
  deleted: false,
  itemGone: false,
});

interface ConversationInternals {
  c: () => DirectConversationView;
  draft: string;
  attach: (route: string) => void;
  link: () => string | null;
  shown: () => Map<string, { text: string; cards: { route: string }[] }>;
  replyTo: (m: { id: string }) => void;
  loadOlder: () => Promise<void>;
  load: (id: string, scroll: boolean) => Promise<void>;
  send: () => Promise<void>;
  remove: (m: { id: string }) => Promise<void>;
}

describe('Conversation', () => {
  let api: FakeApi;
  let latest: DirectConversationView;

  const chats = signal(0);

  async function create(input: Record<string, string> = { id: 'c1' }) {
    TestBed.configureTestingModule({
      imports: [Conversation],
      providers: [
        provideRouter([]),
        ...commonProviders(api),
        {
          provide: MessagesService,
          useValue: { refresh: () => undefined, touched: signal(0) },
        },
        { provide: NotificationService, useValue: { chats } },
      ],
    }).overrideComponent(Conversation, { set: { template: '', imports: [] } });
    const fixture = TestBed.createComponent(Conversation);
    for (const [k, v] of Object.entries(input)) fixture.componentRef.setInput(k, v);
    fixture.detectChanges();
    await fixture.whenStable();
    return { fixture, c: fixture.componentInstance as unknown as ConversationInternals };
  }

  beforeEach(() => {
    latest = {
      id: 'c1',
      canReply: true,
      hasMore: true,
      messages: [msg('0003', false, 'Hola'), msg('0004', true, 'Que tal')],
    };
    api = new FakeApi()
      .on(getConversation, (p) =>
        p.before
          ? {
              ...latest,
              hasMore: false,
              messages: [msg('0001', false, 'Antiguo'), msg('0002', true, 'Viejo')],
            }
          : latest,
      )
      .on(replyInConversation, (p) => msg('0005', true, p.body.body))
      .on(deleteDirectMessage, () => undefined);
  });

  it('loads older messages first and keeps them when new ones arrive', async () => {
    const { fixture, c } = await create();
    await c.loadOlder();
    expect(c.c().messages.map((m) => m.id)).toEqual(['0001', '0002', '0003', '0004']);
    expect(c.c().hasMore).toBe(false);
    latest = { ...latest, messages: [...latest.messages, msg('0006', false, 'Nuevo')] };
    await c.load('c1', false);
    expect(c.c().messages.map((m) => m.id)).toEqual(['0001', '0002', '0003', '0004', '0006']);
    fixture.destroy();
  });

  it('sends a trimmed reply, appends it and ignores empty ones', async () => {
    const { fixture, c } = await create();
    c.draft = '  Vale  ';
    await c.send();
    expect(api.callsTo(replyInConversation)).toEqual([{ id: 'c1', body: { body: 'Vale' } }]);
    expect(c.c().messages.at(-1)?.body).toBe('Vale');
    expect(c.draft).toBe('');
    await c.send();
    expect(api.callsTo(replyInConversation)).toHaveLength(1);
    fixture.destroy();
  });

  it('sends a link of the app and shows it as a card instead of its address', async () => {
    const own = location.origin + '/c/pokemon';
    api.on(resolveLinkCards, (p) =>
      p.body.urls
        .filter((u: string) => u === '/c/pokemon')
        .map((url: string) => ({ url, route: url, card: { kind: 'COMMUNITY', title: 'Pokémon' } })),
    );
    const { fixture, c } = await create();
    c.attach('/c/pokemon');
    c.draft = 'Mira';
    await c.send();
    expect(api.callsTo(replyInConversation)).toEqual([
      { id: 'c1', body: { body: `Mira\n${own}` } },
    ]);
    expect(c.link()).toBeNull();
    await fixture.whenStable();
    const sent = c.shown().get('0005')!;
    expect(sent.text).toBe('Mira');
    expect(sent.cards.map((x) => x.route)).toEqual(['/c/pokemon']);
    fixture.destroy();
  });

  it('replies to a specific message only once', async () => {
    const { fixture, c } = await create();
    c.replyTo(c.c().messages[0]);
    c.draft = 'A eso voy';
    await c.send();
    c.draft = 'Y otra cosa';
    await c.send();
    expect(api.callsTo(replyInConversation)).toEqual([
      { id: 'c1', body: { body: 'A eso voy', replyTo: '0003' } },
      { id: 'c1', body: { body: 'Y otra cosa' } },
    ]);
    fixture.destroy();
  });

  it('gets new messages as soon as they are announced', async () => {
    const { fixture } = await create();
    const before = api.callsTo(getConversation).length;
    chats.update((n) => n + 1);
    await fixture.whenStable();
    expect(api.callsTo(getConversation)).toHaveLength(before + 1);
    fixture.destroy();
  });

  it('starts empty with someone new and opens the conversation on the first message', async () => {
    const other = { id: 'u2', username: 'bob' };
    api
      .on(getMessagingAvailability, () => ({ other, allowed: true }))
      .on(sendDirectMessage, () => ({ conversationId: 'c9' }));
    const { fixture, c } = await create({ username: 'bob' });
    expect(c.c().messages).toEqual([]);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    c.draft = 'Hola';
    await c.send();
    expect(api.callsTo(sendDirectMessage)).toEqual([{ body: { username: 'bob', body: 'Hola' } }]);
    expect(navigate.mock.calls[0][0]).toEqual(['/messages', 'c9']);
    fixture.destroy();
  });

  it('marks a deleted own message as deleted', async () => {
    const { fixture, c } = await create();
    await c.remove({ id: '0004' });
    expect(c.c().messages.find((m) => m.id === '0004')).toMatchObject({ deleted: true, body: '' });
    fixture.destroy();
  });
});
