import { Location } from '@angular/common';
import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { BackService, keepSignals, pagesUpTo } from './back.service';

@Component({ template: '' })
class List {
  readonly q = signal('');
  readonly restored = keepSignals('list', { q: this.q });
}

@Component({ template: '' })
class Page {}

describe('BackService', () => {
  let harness: RouterTestingHarness;
  let back: BackService;
  const path = () => TestBed.inject(Router).url;
  const settled = async (url: string) => {
    for (let i = 0; i < 50 && path() !== url; i++) await new Promise((r) => setTimeout(r, 5));
    expect(path()).toBe(url);
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'list', component: List },
          { path: '**', component: Page },
        ]),
      ],
    });
    back = TestBed.inject(BackService);
    TestBed.inject(Router).setUpLocationChangeListener();
    harness = await RouterTestingHarness.create();
  });

  it('recupera los filtros al volver atrás, y no al entrar por un enlace', async () => {
    (await harness.navigateByUrl('/list', List)).q.set('zelda');
    await harness.navigateByUrl('/item');
    TestBed.inject(Location).back();
    await settled('/list');
    expect((harness.routeDebugElement!.componentInstance as List).q()).toBe('zelda');

    await harness.navigateByUrl('/item');
    const fresh = await harness.navigateByUrl('/list', List);
    expect(fresh.restored).toBe(false);
    expect(fresh.q()).toBe('');
  });

  it('tras guardar vuelve a donde se estaba, o abre la ficha si se entró directo', async () => {
    await harness.navigateByUrl('/edit');
    back.leave('/item');
    await settled('/item');

    await harness.navigateByUrl('/list?page=2');
    await harness.navigateByUrl('/edit');
    back.leave('/item');
    await settled('/list?page=2');
  });

  it('una navegación omitida (la misma dirección) no descuadra el historial', async () => {
    await harness.navigateByUrl('/h/tcg/scan');
    await harness.navigateByUrl('/h/tcg/items/1');
    await TestBed.inject(Router).navigateByUrl('/h/tcg/items/1');
    expect(back.origin(/\/items\//)).toBe('/h/tcg/scan');
  });

  it('sabe de qué pantalla se vino, saltando fichas', async () => {
    await harness.navigateByUrl('/h/tcg/scan');
    await harness.navigateByUrl('/h/tcg/items/1');
    await harness.navigateByUrl('/h/tcg/items/2');
    expect(back.origin(/\/items\//)).toBe('/h/tcg/scan');
  });

  it('vuelve a una lista que quedó varias páginas atrás', async () => {
    await harness.navigateByUrl('/h/gaming/catalog/GAME?sort=title');
    await harness.navigateByUrl('/item');
    await harness.navigateByUrl('/edit');
    expect(back.returnTo('/h/gaming/catalog')).toBe(false);
    expect(back.returnTo('/h/gaming/catalog', true)).toBe(true);
    await settled('/h/gaming/catalog/GAME?sort=title');
  });

  it('junta las páginas ya cargadas', async () => {
    const r = await pagesUpTo(2, async (n) => ({ content: [n], totalElements: 10 + n }));
    expect(r).toEqual({ content: [0, 1, 2], totalElements: 12 });
  });
});
