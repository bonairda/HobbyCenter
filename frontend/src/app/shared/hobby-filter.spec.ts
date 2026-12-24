import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, Router } from '@angular/router';
import { BehaviorSubject } from 'rxjs';
import { NavigationService } from '../core/navigation/navigation.service';
import { AppearanceService } from '../core/theme/appearance.service';
import { GENERAL, hobbyFilter, HobbyTally, NO_SECTION, tallyBy } from './hobby-filter';

const HOBBIES = [
  { slug: 'gaming', name: 'Videojuegos' },
  { slug: 'tcg', name: 'Cartas', sections: [{ code: 'POKEMON', label: 'Pokémon' }] },
  { slug: 'books', name: 'Libros' },
  { slug: 'music', name: 'Música', hidden: true },
];

describe('hobbyFilter', () => {
  const params = new BehaviorSubject(convertToParamMap({}));
  const counts = signal<HobbyTally[] | null>(null);
  const go = (query: Record<string, string>) => params.next(convertToParamMap(query));

  function create(options: Partial<Parameters<typeof hobbyFilter>[0]> = {}) {
    return TestBed.runInInjectionContext(() =>
      hobbyFilter({ remember: 'test', counts, ...options }),
    );
  }

  beforeEach(() => {
    localStorage.clear();
    go({});
    counts.set(null);
    TestBed.configureTestingModule({
      providers: [
        { provide: Router, useValue: { navigate: vi.fn() } },
        {
          provide: ActivatedRoute,
          useValue: { queryParamMap: params, snapshot: { queryParamMap: params.value } },
        },
        {
          provide: NavigationService,
          useValue: { loaded: signal(true), nav: signal({ hobbies: HOBBIES }) },
        },
        { provide: AppearanceService, useValue: { hobbyColor: () => null } },
      ],
    });
  });

  it('espera a saber cuántos hay y elige el primero que tiene algo', () => {
    const filter = create();
    expect(filter.hobby()).toBeNull();
    expect(filter.ready()).toBe(false);
    counts.set([{ hobby: 'books', count: 3 }]);
    expect(filter.hobby()).toBe('books');
    expect(filter.hobbies().map((h) => h.code)).toEqual(['books']);
  });

  it('uno que no se ofrece solo sale en la administración, para poder llenarlo', () => {
    counts.set([]);
    const codes = (remember: string) =>
      create({ remember, all: true })
        .hobbies()
        .map((h) => h.code);
    expect(codes('mine')).not.toContain('music');
    expect(codes('admin')).toContain('music');
  });

  it('sin nada en ningún hobby está listo, sin hobby elegido', () => {
    const filter = create();
    counts.set([]);
    expect(filter.hobby()).toBeNull();
    expect(filter.ready()).toBe(true);
  });

  it('manda la dirección y, si no dice nada, el último que se usó', () => {
    counts.set([
      { hobby: 'gaming', count: 1 },
      { hobby: 'books', count: 1 },
    ]);
    localStorage.setItem('hc.hobby.test', 'books');
    expect(create().hobby()).toBe('books');
    go({ hobby: 'gaming' });
    expect(create().hobby()).toBe('gaming');
  });

  it('sin nada en ninguno, empieza por el que diga la pantalla', () => {
    counts.set([{ hobby: 'books', count: 0 }]);
    expect(create({ all: true }).hobby()).toBe('books');
  });

  it('no salta a otro hobby cuando el elegido se queda a cero', () => {
    counts.set([{ hobby: 'gaming', count: 1 }]);
    const filter = create({ all: true });
    expect(filter.hobby()).toBe('gaming');
    counts.set([{ hobby: 'books', count: 1 }]);
    expect(filter.hobby()).toBe('gaming');
  });

  it('lo que no es de ningún hobby va aparte', () => {
    const items = [{ hobby: 'gaming' }, { hobby: undefined }];
    counts.set(tallyBy(items, (i) => i.hobby));
    go({ hobby: GENERAL });
    const filter = create({ general: 'if-any' });
    expect(filter.only(items, (i) => i.hobby)).toEqual([items[1]]);
  });

  it('divide por secciones y enseña las cartas sin juego', () => {
    counts.set([{ hobby: 'tcg', section: undefined, count: 2 }]);
    const filter = create({ sections: true });
    expect(filter.sections().map((s) => s.code)).toEqual(['POKEMON', NO_SECTION]);
    expect(filter.section()).toBe(NO_SECTION);
  });
});
