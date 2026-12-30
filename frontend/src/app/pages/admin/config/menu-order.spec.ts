import { moduleOrder, moveModule } from './menu-order';

const menu = (text: string) =>
  text
    .split(' ')
    .map((id) => ({ id, requiredModule: { c: 'COLLECTION', l: 'LISTS', n: 'NEWS' }[id[0]] }));
const ids = (list: { id: string }[]) => list.map((e) => e.id).join(' ');

/** Colocar los módulos de un hobby arrastrando (ADR-381). */
describe('orden de los módulos', () => {
  const entries = menu('inicio c1 catalogo:x l1 c2 n1');
  entries[2].requiredModule = undefined;

  it('es el de la primera sección de cada uno', () => {
    expect(moduleOrder(entries)).toEqual(['COLLECTION', 'LISTS', 'NEWS']);
  });

  it('mueve todas las secciones de un módulo, sin tocar las demás', () => {
    expect(ids(moveModule(entries, 'NEWS', 'COLLECTION'))).toBe('inicio n1 c1 catalogo:x l1 c2');
    expect(ids(moveModule(entries, 'COLLECTION', 'NEWS'))).toBe('inicio catalogo:x l1 c1 c2 n1');
    const last = moveModule(entries, 'COLLECTION', null);
    expect(ids(last)).toBe('inicio catalogo:x l1 n1 c1 c2');
    expect(moduleOrder(last)).toEqual(['LISTS', 'NEWS', 'COLLECTION']);
  });
});
