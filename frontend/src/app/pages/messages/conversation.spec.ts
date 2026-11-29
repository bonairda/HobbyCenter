import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { getConversation } from '../../api/fn/messaging-controller/get-conversation';
import { replyInConversation } from '../../api/fn/messaging-controller/reply-in-conversation';
import { deleteDirectMessage } from '../../api/fn/messaging-controller/delete-direct-message';
import { DirectConversationView } from '../../api/models/direct-conversation-view';
import { MessagesService } from '../../core/messages/messages.service';
import { commonProviders, FakeApi } from '../../../testing/fakes';
import { Conversation } from './conversation';

const msg = (id: string, mine: boolean, body: string) => ({
  id,
  mine,
  body,
  createdAt: '2026-11-30T10:00:00Z',
  deleted: false,
});

interface ConversationInternals {
  c: () => DirectConversationView;
  draft: string;
  loadOlder: () => Promise<void>;
  load: (id: string, scroll: boolean) => Promise<void>;
  send: () => Promise<void>;
  remove: (m: { id: string }) => Promise<void>;
}

describe('Conversation', () => {
  let api: FakeApi;
  let latest: DirectConversationView;

  async function create() {
    TestBed.configureTestingModule({
      imports: [Conversation],
      providers: [
        provideRouter([]),
        ...commonProviders(api),
        { provide: MessagesService, useValue: { refresh: () => undefined } },
      ],
    }).overrideComponent(Conversation, { set: { template: '', imports: [] } });
    const fixture = TestBed.createComponent(Conversation);
    fixture.componentRef.setInput('id', 'c1');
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

  it('marks a deleted own message as deleted', async () => {
    const { fixture, c } = await create();
    await c.remove({ id: '0004' });
    expect(c.c().messages.find((m) => m.id === '0004')).toMatchObject({ deleted: true, body: '' });
    fixture.destroy();
  });
});
