import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { applyCollectionImport } from '../../api/fn/collection-controller/apply-collection-import';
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
}

describe('CollectionImport', () => {
  it('preselects sure matches and imports only the ticked rows', async () => {
    const api = new FakeApi()
      .on(previewCollectionImport, () => preview)
      .on(applyCollectionImport, (p) => ({ saved: p.body.rows.length, errors: [] }));
    TestBed.configureTestingModule({
      imports: [CollectionImport],
      providers: [
        provideRouter([]),
        ...commonProviders(api),
        { provide: MyItems, useValue: { reload: async () => undefined } },
      ],
    }).overrideComponent(CollectionImport, { set: { template: '', imports: [] } });
    const fixture = TestBed.createComponent(CollectionImport);
    fixture.componentRef.setInput('hobby', 'boardgames');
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
