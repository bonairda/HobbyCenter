import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideTransloco } from '@jsverse/transloco';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { Pager } from './pager';

@Component({
  imports: [Pager],
  template: `<hc-pager [page]="page()" [pages]="pages()" (pageChange)="asked($event)" />`,
})
class Host {
  readonly page = signal(0);
  readonly pages = signal(3);
  readonly asked = vi.fn();
}

describe('Pager', () => {
  let scroller: HTMLElement;
  const scrollTo = vi.fn();

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideTransloco({ config: { availableLangs: ['es'], defaultLang: 'es' } })],
    });
    scrollTo.mockClear();
    scroller = document.createElement('div');
    scroller.className = 'shell__content';
    scroller.scrollTo = scrollTo;
    document.body.append(scroller);
  });
  afterEach(() => scroller.remove());

  async function render() {
    const f = TestBed.createComponent(Host);
    await f.whenStable();
    const next = () =>
      (f.nativeElement as HTMLElement).querySelectorAll('button')[1] as HTMLButtonElement;
    return { f, host: f.componentInstance, next };
  }

  it('sube al principio cuando llega la página pedida, no antes', async () => {
    const { f, host, next } = await render();
    next().click();
    await f.whenStable();
    expect(host.asked).toHaveBeenCalledWith(1);
    expect(scrollTo).not.toHaveBeenCalled();
    host.page.set(1);
    await f.whenStable();
    expect(scrollTo).toHaveBeenCalledExactlyOnceWith({ top: 0, behavior: 'instant' });
  });

  it('no mueve nada si la página cambia por otra cosa', async () => {
    const { f, host } = await render();
    host.page.set(2);
    await f.whenStable();
    expect(scrollTo).not.toHaveBeenCalled();
  });

  it('con una sola página no sale', async () => {
    const { f, host } = await render();
    host.pages.set(1);
    await f.whenStable();
    expect((f.nativeElement as HTMLElement).querySelector('button')).toBeNull();
  });
});
