import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { applyCollectionImport } from '../../api/fn/collection-controller/apply-collection-import';
import { listImportSources } from '../../api/fn/collection-controller/list-import-sources';
import { previewListImport } from '../../api/fn/collection-controller/preview-list-import';
import { previewCollectionImport } from '../../api/fn/collection-controller/preview-collection-import';
import { ImportPreviewView } from '../../api/models/import-preview-view';
import { MyItems } from '../../core/collection/my-items.service';
import { commonProviders, FakeApi } from '../../../testing/fakes';
import { CollectionImport } from './collection-import';

const preview: ImportPreviewView = {
  total: 4,
  matched: 1,
  doubtful: 1,
  notFound: 1,
  invalid: 1,
  toAdd: 0,
  source: 'CSV',
  rows: [
    {
      line: 2,
      title: 'Catan',
      match: 'MATCHED',
      candidate: { itemId: 'i1', title: 'Catan' },
      data: { quantity: 2 },
    },
    {
      line: 3,
      title: 'Azzul',
      match: 'DOUBTFUL',
      candidate: { itemId: 'i2', title: 'Azul' },
      data: {},
    },
    { line: 4, title: 'Nada', match: 'NOT_FOUND', data: {} },
    { line: 5, title: 'Mal', match: 'NOT_FOUND', error: 'invalid-quantity' },
  ],
};

interface ImportInternals {
  pick: (e: Event) => Promise<void>;
  selected: () => Set<number>;
  toggle: (line: number, on: boolean) => void;
  apply: (p: ImportPreviewView) => Promise<void>;
  result: () => { saved: number } | null;
  readList: () => Promise<void>;
  source: { (): string };
  username: { set: (v: string) => void };
  toCollection: { set: (v: boolean) => void };
  progress: () => { done: number; total: number } | null;
  error: () => string | null;
  waiting: () => boolean;
}

/** Una lista con una obra conocida y 25 que faltan en el catálogo. */
const list: ImportPreviewView = {
  total: 26,
  matched: 1,
  doubtful: 0,
  notFound: 0,
  invalid: 0,
  toAdd: 25,
  source: 'ANILIST',
  rows: [
    {
      line: 1,
      title: 'Frieren',
      match: 'MATCHED',
      candidate: { itemId: 'i1', title: 'Frieren' },
      data: { trackingStatus: 'COMPLETED' },
    },
    ...Array.from({ length: 25 }, (_, i) => ({
      line: i + 2,
      title: `Nueva ${i}`,
      match: 'NEW',
      externalId: String(i),
      data: { trackingStatus: 'PLANNED' },
    })),
  ],
};

const down = new HttpErrorResponse({
  status: 502,
  error: { type: 'https://hobbycenter/errors/list-source-unavailable' },
});

function create(api: FakeApi, hobby: string) {
  TestBed.configureTestingModule({
    imports: [CollectionImport],
    providers: [
      provideRouter([]),
      ...commonProviders(api),
      { provide: MyItems, useValue: { reload: async () => undefined } },
    ],
  }).overrideComponent(CollectionImport, { set: { template: '', imports: [] } });
  const fixture = TestBed.createComponent(CollectionImport);
  fixture.componentRef.setInput('hobby', hobby);
  return fixture;
}

describe('CollectionImport', () => {
  afterEach(() => vi.useRealTimers());

  it('brings a list from another site in small batches and waits when it asks for a pause', async () => {
    vi.useFakeTimers();
    let calls = 0;
    const api = new FakeApi()
      .on(listImportSources, () => [{ code: 'ANILIST', name: 'AniList' }])
      .on(previewListImport, () => list)
      .on(applyCollectionImport, (p) => {
        if (++calls === 2) throw down;
        return { saved: p.body.rows.length, errors: [] };
      });
    const fixture = create(api, 'anime-manga');
    fixture.detectChanges();
    await vi.advanceTimersByTimeAsync(0);
    const c = fixture.componentInstance as unknown as ImportInternals;
    expect(c.source()).toBe('ANILIST');
    c.username.set(' ana ');
    await c.readList();
    expect(api.callsTo(previewListImport)).toEqual([
      { body: { hobby: 'anime-manga', source: 'ANILIST', username: 'ana' } },
    ]);
    expect(c.selected().size).toBe(26);

    const applied = c.apply(list);
    await vi.advanceTimersByTimeAsync(0);
    expect(c.waiting()).toBe(true);
    expect(c.progress()).toEqual({ done: 1, total: 26 });
    await vi.advanceTimersByTimeAsync(30_000);
    await applied;
    const sent = api.callsTo(applyCollectionImport) as {
      body: { rows: unknown[]; source: string; toCollection: boolean };
    }[];
    // La conocida, veinte (cortada y repetida) y las cinco que quedan
    expect(sent.map((s) => s.body.rows.length)).toEqual([1, 20, 20, 5]);
    expect(sent[0].body.source).toBe('ANILIST');
    expect(sent[0].body.toCollection).toBe(false);
    expect(c.result()?.saved).toBe(26);
  });

  it('keeps what is left when it has to stop, so that it can go on', async () => {
    let calls = 0;
    const api = new FakeApi()
      .on(listImportSources, () => [{ code: 'ANILIST', name: 'AniList' }])
      .on(previewListImport, () => list)
      .on(applyCollectionImport, (p) => {
        if (++calls === 3) {
          throw new HttpErrorResponse({ status: 429, error: { type: 'x/list-rate-limited' } });
        }
        return { saved: p.body.rows.length, errors: [] };
      });
    const c = create(api, 'anime-manga').componentInstance as unknown as ImportInternals & {
      source: { set: (v: string) => void };
    };
    c.source.set('ANILIST');
    c.username.set('ana');
    await c.readList();
    await c.apply(list);
    expect(c.error()).toBe('list-rate-limited');
    expect(c.result()).toBeNull();
    expect(c.selected().size).toBe(5);
    await c.apply(list);
    expect(c.result()?.saved).toBe(26);
  });

  it('preselects sure matches and imports only the ticked rows', async () => {
    const api = new FakeApi()
      .on(previewCollectionImport, () => preview)
      .on(applyCollectionImport, (p) => ({ saved: p.body.rows.length, errors: [] }));
    const fixture = create(api, 'boardgames');
    const c = fixture.componentInstance as unknown as ImportInternals;

    const input = { files: [new File(['titulo\nCatan'], 'c.csv')], value: 'c.csv' };
    await c.pick({ target: input } as unknown as Event);
    expect(api.callsTo(previewCollectionImport)).toEqual([
      { body: { hobby: 'boardgames', csv: 'titulo\nCatan', format: 'AUTO' } },
    ]);
    expect([...c.selected()]).toEqual([2]);
    expect(input.value).toBe('');

    // La dudosa se confirma; las que no tienen candidato no se pueden enviar
    c.toggle(3, true);
    await c.apply(preview);
    expect(api.callsTo(applyCollectionImport)).toEqual([
      {
        body: {
          rows: [
            { itemId: 'i1', data: { quantity: 2 } },
            { itemId: 'i2', data: {} },
          ],
        },
      },
    ]);
    expect(c.result()?.saved).toBe(2);
  });
});
