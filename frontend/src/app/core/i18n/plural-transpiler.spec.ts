import { applyPlurals } from './plural-transpiler';

describe('applyPlurals', () => {
  const veces = 'Lo has jugado {count, plural, one {# vez} other {# veces}}';

  it('chooses singular or plural with the language rules', () => {
    expect(applyPlurals(veces, { count: 1 }, 'es')).toBe('Lo has jugado 1 vez');
    expect(applyPlurals(veces, { count: 3 }, 'es')).toBe('Lo has jugado 3 veces');
    expect(applyPlurals(veces, { count: 0 }, 'es')).toBe('Lo has jugado 0 veces');
  });

  it('supports exact values and keeps Transloco variables untouched', () => {
    const text =
      '{count, plural, =0 {Nada en {{shop}}} one {# pedido en {{shop}}} other {# pedidos en {{shop}}}}';
    expect(applyPlurals(text, { count: 0 }, 'es')).toBe('Nada en {{shop}}');
    expect(applyPlurals(text, { count: 2 }, 'es')).toBe('2 pedidos en {{shop}}');
  });

  it('formats the number in the language and leaves other text as is', () => {
    expect(applyPlurals('{n, plural, one {# item} other {# items}}', { n: 1500 }, 'es')).toBe(
      '1500 items',
    );
    expect(applyPlurals('{n, plural, one {# item} other {# items}}', { n: 1500 }, 'en')).toBe(
      '1,500 items',
    );
    expect(applyPlurals('Hola {{name}}', { name: 'Ana' }, 'es')).toBe('Hola {{name}}');
  });
});
