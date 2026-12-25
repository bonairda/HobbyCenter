import { nothingInHand } from './calm';

describe('nothingInHand (ADR-317)', () => {
  const page = (html: string) => {
    const doc = document.implementation.createHTMLDocument();
    doc.body.innerHTML = html;
    return doc;
  };

  it('deja recargar una página en la que solo se lee', () => {
    expect(nothingInHand(page('<main><p>Hola</p><textarea></textarea></main>'))).toBe(true);
  });

  it('el buscador de la barra no estorba', () => {
    const doc = page('<header><input class="ng-dirty"></header><main><input type="search"></main>');
    doc.querySelectorAll('input').forEach((i) => (i.value = 'zelda'));
    expect(nothingInHand(doc)).toBe(true);
  });

  it('espera con un texto a medias', () => {
    const doc = page('<main><textarea></textarea></main>');
    doc.querySelector('textarea')!.value = 'Hola, ¿sigue en venta?';
    expect(nothingInHand(doc)).toBe(false);
  });

  it.each([
    '<div role="dialog"></div>',
    '<main><video></video></main>',
    '<main><div class="save-bar"></div></main>',
    '<main><mat-select class="ng-dirty"></mat-select></main>',
  ])('espera con %s', (html) => {
    expect(nothingInHand(page(html))).toBe(false);
  });
});
