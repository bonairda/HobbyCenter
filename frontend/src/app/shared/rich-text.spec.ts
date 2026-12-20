import { textParts } from './rich-text';

describe('textParts', () => {
  it('saca los enlaces sin la puntuación que los cierra', () => {
    expect(textParts('Mira (https://www.x.es/a_(b)). Ya')).toEqual([
      { kind: 'text', text: 'Mira (' },
      { kind: 'link', url: 'https://www.x.es/a_(b)', text: 'x.es/a_(b)' },
      { kind: 'text', text: '). Ya' },
    ]);
  });

  it('una mención es un enlace, un correo no', () => {
    expect(textParts('@marta_hc, escribe a a@leo.es')).toEqual([
      { kind: 'mention', text: '@marta_hc', username: 'marta_hc' },
      { kind: 'text', text: ', escribe a a@leo.es' },
    ]);
  });

  it('tapa los spoilers con lo que lleven dentro', () => {
    expect(textParts('Al final ||muere @leo_hc|| y ya')).toEqual([
      { kind: 'text', text: 'Al final ' },
      {
        kind: 'spoiler',
        parts: [
          { kind: 'text', text: 'muere ' },
          { kind: 'mention', text: '@leo_hc', username: 'leo_hc' },
        ],
      },
      { kind: 'text', text: ' y ya' },
    ]);
  });

  it('deja el HTML como texto', () => {
    expect(textParts('<b>hola</b>')).toEqual([{ kind: 'text', text: '<b>hola</b>' }]);
  });
});
