import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { Api } from '../api/api';
import { AttributeView } from '../api/models/attribute-view';
import { BackService } from '../core/navigation/back.service';
import { LanguageService } from '../core/i18n/language.service';
import { FilterEntry, ItemFiltering, mergeAttributes } from './item-filtering';

const attr = (key: string, type: AttributeView['type'], options: string[] = []): AttributeView => ({
  key,
  label: key,
  type,
  options: options.map((value) => ({ value, label: value })),
  filterable: true,
  required: false,
  searchable: false,
  rules: {},
});

const card = (
  id: string,
  title: string,
  facts: Record<string, string[]>,
  cents?: number,
  quantity?: number,
): FilterEntry => ({
  item: {
    id,
    title,
    hobby: 'tcg',
    contentType: 'CARD',
    market: cents ? ({ amountCents: cents, currency: 'EUR' } as never) : undefined,
  },
  facts,
  quantity,
});

const SCHEMA = [
  attr('set', 'ENUM'),
  attr('rarity', 'ENUM', ['COMMON', 'RARE', 'MYTHIC']),
  attr('pokemon', 'MULTI_ENUM'),
  attr('marketPrice', 'MONEY'),
  { ...attr('web', 'URL') },
];

async function filtering(entries: FilterEntry[]) {
  TestBed.configureTestingModule({
    providers: [
      { provide: Api, useValue: { invoke: async () => ({ attributes: SCHEMA }) } },
      { provide: LanguageService, useValue: { current: signal('es') } },
      {
        provide: BackService,
        useValue: { register: () => () => undefined, restored: () => undefined },
      },
    ],
  });
  const f = TestBed.runInInjectionContext(() => new ItemFiltering('x', signal(entries)));
  TestBed.tick();
  await vi.waitFor(() => expect(f.attributes().length).toBeGreaterThan(0));
  return f;
}

const ids = (f: ItemFiltering<FilterEntry>) => f.shown().map((e) => e.item.id);
const one = { set: ['Uno'] };

describe('ItemFiltering', () => {
  const cards = [
    card(
      'a',
      'Pikachu',
      { ...one, rarity: ['RARE'], pokemon: ['Pikachu'], marketPrice: ['1250'] },
      1250,
      1,
    ),
    card(
      'b',
      'Pikachu y Eevee',
      { ...one, rarity: ['COMMON'], pokemon: ['Pikachu', 'Eevee'], marketPrice: ['100'] },
      100,
      0,
    ),
    card('c', 'Energía', { ...one, rarity: ['COMMON'] }, undefined, 0),
  ];

  it('dentro de una expansión no ofrece la expansión; con varias, sí', async () => {
    const f = await filtering(cards);
    expect(f.attributes().map((a) => a.key)).toEqual(['rarity', 'pokemon', 'marketPrice']);
    TestBed.resetTestingModule();
    const mixed = await filtering([...cards, card('d', 'Mew', { set: ['Dos'] })]);
    expect(mixed.attributes().map((a) => a.key)).toContain('set');
  });

  it('filtra por varias cosas a la vez y cada recuento cuenta con las demás', async () => {
    const f = await filtering(cards);
    f.set('pokemon', { values: ['Pikachu'] });
    expect(ids(f)).toEqual(['a', 'b']);
    expect(f.facets()['rarity']).toEqual({ RARE: 1, COMMON: 1 });
    expect(f.owned()?.['rarity']).toEqual({ RARE: 1 });
    f.set('rarity', { values: ['COMMON'] });
    expect(ids(f)).toEqual(['b']);
    // La propia rareza sigue ofreciendo las demás
    expect(f.facets()['rarity']).toEqual({ RARE: 1, COMMON: 1 });
    expect(f.active()).toBe(2);
    f.clear();
    expect(ids(f)).toEqual(['a', 'b', 'c']);
  });

  it('el precio se filtra en euros; se busca sin tildes y lo que no tiene precio va al final', async () => {
    const f = await filtering(cards);
    expect(f.bounds()['marketPrice']).toEqual({ min: 100, max: 1250 });
    f.set('marketPrice', { min: '2' });
    expect(ids(f)).toEqual(['a']);
    f.clear();
    f.q.set('energia');
    expect(ids(f)).toEqual(['c']);
    f.clear();
    f.sort.set('price,asc');
    expect(ids(f)).toEqual(['b', 'a', 'c']);
  });

  it('junta los filtros de dos tipos', () => {
    const merged = mergeAttributes([
      [attr('kind', 'ENUM', ['A'])],
      [attr('kind', 'ENUM', ['A', 'B'])],
    ]);
    expect(merged.length).toBe(1);
    expect(merged[0].options.map((o) => o.value)).toEqual(['A', 'B']);
  });
});
