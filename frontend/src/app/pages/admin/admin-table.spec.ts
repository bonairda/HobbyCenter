import { TestBed } from '@angular/core/testing';
import { TranslocoService } from '@jsverse/transloco';
import { commonProviders, FakeApi } from '../../../testing/fakes';
import { AdminTable } from './admin-table';
import { bulkSummary } from './bulk-summary';

interface Row {
  id: string;
  name: string;
}

interface TableInternals {
  selected: () => Map<string, Row>;
  shown: () => string[];
  sortField: () => string;
  sortDir: () => string;
  allSelected: () => boolean;
  toggle: (row: Row, on: boolean) => void;
  toggleAll: (on: boolean) => void;
  toggleColumn: (key: string) => void;
  act: (a: { key: string; label: string }) => void;
}

describe('AdminTable', () => {
  beforeEach(() => localStorage.removeItem('hc-admin-table-people'));

  function create() {
    TestBed.configureTestingModule({
      imports: [AdminTable],
      providers: commonProviders(new FakeApi()),
    }).overrideComponent(AdminTable, { set: { template: '', imports: [] } });
    const fixture = TestBed.createComponent(AdminTable<Row>);
    fixture.componentRef.setInput('name', 'people');
    fixture.componentRef.setInput('columns', [
      { key: 'name', label: 'Nombre', value: (r: Row) => r.name },
      { key: 'id', label: 'Id', value: (r: Row) => r.id },
    ]);
    fixture.componentRef.setInput('rows', [
      { id: 'a', name: 'Ana' },
      { id: 'b', name: 'Bob' },
    ]);
    fixture.componentRef.setInput('actions', [{ key: 'suspend', label: 'Suspender' }]);
    fixture.componentRef.setInput('sort', 'name,asc');
    fixture.detectChanges();
    return { fixture, t: fixture.componentInstance as unknown as TableInternals };
  }

  it('selects rows, emits the action with them and clears the selection on a new page', () => {
    const { fixture, t } = create();
    const emitted: { key: string; rows: Row[] }[] = [];
    fixture.componentInstance.action.subscribe((e) => emitted.push(e));
    t.toggle({ id: 'a', name: 'Ana' }, true);
    expect(t.allSelected()).toBe(false);
    t.toggleAll(true);
    expect(t.allSelected()).toBe(true);
    t.act({ key: 'suspend', label: 'Suspender' });
    expect(emitted[0].rows.map((r) => r.id)).toEqual(['a', 'b']);

    fixture.componentRef.setInput('rows', [{ id: 'c', name: 'Carla' }]);
    fixture.detectChanges();
    expect(t.selected().size).toBe(0);
  });

  it('reads the sort and remembers hidden columns', () => {
    const { t } = create();
    expect(t.sortField()).toBe('name');
    expect(t.sortDir()).toBe('asc');
    expect(t.shown()).toEqual(['select', 'name', 'id']);
    t.toggleColumn('id');
    expect(t.shown()).toEqual(['select', 'name']);
    expect(JSON.parse(localStorage.getItem('hc-admin-table-people')!)).toEqual(['id']);
  });
});

describe('bulkSummary', () => {
  const i18n = {
    translate: (key: string, p?: Record<string, unknown>) =>
      p ? `${key}:${JSON.stringify(p)}` : key,
  } as unknown as TranslocoService;

  it('counts successes and groups failure reasons, unknown ones as generic', () => {
    const text = bulkSummary(i18n, [
      { id: '1', ok: true },
      { id: '2', ok: false, error: 'invalid-status' },
      { id: '3', ok: false, error: 'invalid-status' },
      { id: '4', ok: false, error: 'something-new' },
    ]);
    expect(text).toBe(
      'admin.table.done:{"count":1} · admin.table.failed:{"count":3,"reasons":"errors.invalid-status, errors.generic"}',
    );
  });
});
