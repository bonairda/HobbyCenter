import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { commonProviders, FakeApi } from '../../../testing/fakes';
import { addCardScan } from '../../api/fn/card-scans-controller/add-card-scan';
import { changeCardScans } from '../../api/fn/card-scans-controller/change-card-scans';
import { reviewCardScans } from '../../api/fn/card-scans-controller/review-card-scans';
import { undoCardScan } from '../../api/fn/card-scans-controller/undo-card-scan';
import { getScanSession } from '../../api/fn/scan-sessions-controller/get-scan-session';
import { findItemsByText } from '../../api/fn/item-scan-controller/find-items-by-text';
import { ScanTextView } from '../../api/models/scan-text-view';
import { AuthService } from '../../core/auth/auth.service';
import { MyItems } from '../../core/collection/my-items.service';
import { NotificationService } from '../../core/notifications/notification.service';
import { CardReader } from './card-reader';
import { CardScans, MAX_WAITING, ScanOptions, readSummary } from './card-scans.service';
import { Shot } from './card-shot';

const card = (id: string) => ({ id, title: 'Carta ' + id, hobby: 'tcg' });
const options: ScanOptions = { hobby: 'tcg', section: 'POKEMON', auto: false, language: null };

describe('CardScans (ADR-215)', () => {
  let api: FakeApi;
  let scans: CardScans;
  let language: string | null;
  let pictures: string[];
  let texts: Promise<{ text: string; footer: string }>;
  let reading: Promise<void>;
  const copies = new Map<string, number>();
  const mine = {
    quantity: (id: string) => copies.get(id) ?? 0,
    setQuantity: (id: string, n: number) => copies.set(id, n),
    setToReview: vi.fn(),
    reload: vi.fn(),
  };
  /** Lo que contesta el servidor a cada dibujo o texto. */
  let answers: Record<string, object>;

  beforeEach(() => {
    language = null;
    pictures = ['a'];
    texts = Promise.resolve({ text: '', footer: '25/198' });
    reading = Promise.resolve();
    copies.clear();
    answers = { a: { items: [card('a'), card('b')], exactItemId: 'a', seen: true } };
    api = new FakeApi()
      .on(findItemsByText, ({ body }) => ({
        items: [],
        seen: false,
        nameFound: false,
        sameArt: false,
        reading: {},
        ...(answers[body.footer || body.text || body.picture] ?? {}),
      }))
      .on(addCardScan, ({ body }) => ({
        id: body.id,
        item: body.itemId ? card(body.itemId) : undefined,
        alternatives: body.alternatives.map(card),
        language: body.language,
        sure: body.sure,
        copies: body.itemId ? (copies.get(body.itemId) ?? 0) + 1 : 0,
      }))
      .on(changeCardScans, ({ body }) => [
        {
          ...body,
          id: body.ids[0],
          item: card(body.itemId ?? 'a'),
          alternatives: [],
          copies: 1,
          sure: true,
        },
      ])
      .on(reviewCardScans, () => null)
      .on(undoCardScan, () => null);
    TestBed.configureTestingModule({
      providers: [
        ...commonProviders(api),
        { provide: AuthService, useValue: { isAuthenticated: signal(true) } },
        { provide: MyItems, useValue: mine },
        {
          provide: CardReader,
          useValue: {
            picture: (_: Shot, quad: number) => pictures[quad],
            rules: () => ({ width: 1, height: 1 }),
            texts: () => texts,
            language: async () => (await reading, language),
          },
        },
      ],
    });
    scans = TestBed.inject(CardScans);
  });

  const shot = () =>
    ({ photo: { width: 9, height: 9 }, quads: pictures.map(() => []) }) as unknown as Shot;
  const done = () => vi.waitFor(() => expect(scans.waiting()).toBe(0));
  const states = () => scans.entries().map((e) => e.state + ':' + (e.card?.id ?? ''));

  it('la añade sola, borra la foto y luego apunta su idioma', async () => {
    language = 'EN';
    const s = shot();
    scans.push(s, options);
    await done();
    expect(states()).toEqual(['added:a']);
    expect(s.photo.width).toBe(0);
    expect(copies.get('a')).toBe(1);
    await vi.waitFor(() => expect(scans.entries()[0].language).toBe('EN'));
    expect(api.callsTo(addCardScan)).toHaveLength(1);
  });

  it('con el idioma elegido para todas no se lee ninguno', async () => {
    language = 'EN';
    scans.push(shot(), { ...options, language: 'ES' });
    await done();
    await new Promise((r) => setTimeout(r, 5));
    expect(scans.entries()[0].language).toBe('ES');
    expect(api.callsTo(changeCardScans)).toEqual([]);
  });

  it('si el primer sitio no basta prueba el siguiente', async () => {
    pictures = ['x', 'a'];
    scans.push(shot(), options);
    await done();
    expect(states()).toEqual(['added:a']);
    expect(api.callsTo(findItemsByText)).toHaveLength(2);
  });

  it('con el mismo dibujo en varias, el número dice cuál; si no se lee, la primera y con duda', async () => {
    answers['a'] = { items: [card('a'), card('b')], sameArt: true };
    answers['25/198'] = { items: [card('b'), card('a')], exactItemId: 'b', seen: true };
    scans.push(shot(), options);
    await done();
    expect(states()).toEqual(['added:b']);
    expect(scans.entries()[0].sure).toBe(true);
    delete answers['25/198'];
    scans.push(shot(), options);
    await done();
    expect(states()[0]).toBe('added:a');
    expect(scans.entries()[0].sure).toBe(false);
  });

  it('con dudas no la añade: se elige y entonces entra', async () => {
    answers['a'] = { items: [card('a'), card('b')] };
    scans.push(shot(), options);
    await done();
    expect(states()).toEqual(['choose:']);
    expect(copies.size).toBe(0);
    await scans.choose(scans.entries()[0].id, card('b'));
    expect(states()).toEqual(['added:b']);
  });

  it('la cámara sola no suma dos veces la misma; el botón, sí', async () => {
    scans.push(shot(), { ...options, auto: true });
    scans.push(shot(), { ...options, auto: true });
    await done();
    expect(states()).toEqual(['repeated:a', 'added:a']);
    await scans.another(scans.entries()[0]);
    expect(states()).toEqual(['added:a', 'added:a']);
    scans.push(shot(), options);
    await done();
    expect(copies.get('a')).toBe(3);
    await scans.remove(scans.entries()[2].id);
    expect(copies.get('a')).toBe(2);
  });

  it('sin conexión se queda con la foto y se vuelve a intentar con el mismo id', async () => {
    const ok = vi.fn().mockRejectedValueOnce(new Error('offline'));
    const add = api['handlers'].get(addCardScan)!;
    api.on(addCardScan, (p) => ok().then(() => add(p)));
    ok.mockResolvedValue(null);
    scans.push(shot(), options);
    await done();
    const [entry] = scans.entries();
    expect(entry.state).toBe('failed');
    scans.retry(entry.id);
    await vi.waitFor(() => expect(states()).toEqual(['added:a']));
    const sent = api.callsTo(addCardScan) as { body: { id: string } }[];
    expect(sent[0].body.id).toBe(sent[1].body.id);
  });

  it('la reconocida en directo entra sin volver a preguntar (ADR-218)', async () => {
    const known = { items: [card('a')], exactItemId: 'a', seen: true } as unknown as ScanTextView;
    scans.push(shot(), options, known);
    await done();
    expect(states()).toEqual(['added:a']);
    expect(api.callsTo(findItemsByText)).toEqual([]);
  });

  it('mientras se lee el texto ya se puede elegir, y lo leído no lo cambia', async () => {
    answers['a'] = { items: [card('a'), card('b')] };
    answers['25/198'] = { items: [card('a')], exactItemId: 'a', seen: true };
    let read!: (t: { text: string; footer: string }) => void;
    texts = new Promise((r) => (read = r));
    scans.push(shot(), options);
    await vi.waitFor(() => expect(scans.entries()[0].alternatives).toHaveLength(2));
    await scans.choose(scans.entries()[0].id, card('b'));
    read({ text: '', footer: '25/198' });
    await new Promise((r) => setTimeout(r, 5));
    expect(states()).toEqual(['added:b']);
    expect(api.callsTo(addCardScan)).toHaveLength(1);
  });

  it('confirmarla la da por revisada cuando se ha leído su idioma (ADR-216)', async () => {
    language = 'EN';
    let read!: () => void;
    reading = new Promise((r) => (read = r));
    scans.push(shot(), options);
    await done();
    const { id } = scans.entries()[0];
    scans.confirm(id);
    await new Promise((r) => setTimeout(r, 5));
    expect(api.callsTo(reviewCardScans)).toEqual([]);
    read();
    await vi.waitFor(() => expect(api.callsTo(reviewCardScans)).toEqual([{ body: { ids: [id] } }]));
    expect(scans.entries()[0].language).toBe('EN');
  });

  it('elegida en el ordenador, aquí se da por buena (ADR-377)', async () => {
    answers['a'] = { items: [card('a'), card('b')] };
    answers['25/198'] = { items: [card('a'), card('b')] };
    scans.push(shot(), options);
    await done();
    const { id } = scans.entries()[0];
    expect(states()).toEqual(['choose:']);
    api.on(getScanSession, () => ({ cards: [{ id, item: card('b') }] }));
    const news = TestBed.inject(NotificationService).scans;
    const chosen = { session: 's', hobby: 'tcg', section: 'POKEMON', added: false, chosen: id };
    news.set(chosen);
    TestBed.tick();
    await vi.waitFor(() => expect(states()).toEqual(['added:b']));
    expect(scans.entries()[0].confirmed).toBe(true);
    await vi.waitFor(() => expect(api.callsTo(reviewCardScans)).toEqual([{ body: { ids: [id] } }]));

    // Lo que se elige aquí no hay que ir a buscarlo
    scans.push(shot(), options);
    await done();
    const second = scans.entries()[0];
    await scans.choose(second.id, card('a'));
    news.set({ ...chosen, chosen: second.id });
    TestBed.tick();
    expect(api.callsTo(getScanSession)).toHaveLength(1);
  });

  it('con demasiadas esperando no guarda más fotos', async () => {
    for (let i = 0; i < MAX_WAITING; i++) expect(scans.push(shot(), options)).toBeTruthy();
    expect(scans.full()).toBe(true);
    const extra = shot();
    expect(scans.push(extra, options)).toBeNull();
    expect(extra.photo.width).toBe(0);
    await done();
    expect(states()).toHaveLength(MAX_WAITING);
  });

  it('en un intercambio se reconoce sin tocar la colección (ADR-227)', async () => {
    language = 'EN';
    scans.push(shot(), { ...options, side: 'RECEIVED' });
    await done();
    await vi.waitFor(() => expect(scans.entries()[0].language).toBe('EN'));
    const [e] = scans.entries();
    expect(e.state).toBe('found');
    expect(e.card?.id).toBe('a');
    expect(e.side).toBe('RECEIVED');
    await scans.choose(e.id, card('b'));
    expect(scans.entries()[0].card?.id).toBe('b');
    await scans.remove(e.id);
    expect(scans.entries()).toEqual([]);
    for (const fn of [addCardScan, changeCardScans, undoCardScan]) {
      expect(api.callsTo(fn)).toEqual([]);
    }
  });
});

describe('readSummary (ADR-361)', () => {
  it('se queda con el nombre y el número, sin el ruido', () => {
    const text = 'ae | i\n~ Greninja ex ~\n| . 1';
    expect(readSummary(text, { setCode: 'TWM', number: '106', total: 167 })).toBe(
      'Greninja ex · TWM · 106/167',
    );
    expect(readSummary('a\n|| x', {})).toBe('');
  });
});
