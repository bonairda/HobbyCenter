// Recorta la letra de los iconos a los que usa la app (ADR-281): la completa pesa más de 1 MB y, con
// mala conexión, los iconos tardaban más que el resto de la pantalla.
//
//   npm run icons        rehace src/styles/icons.woff2 y src/app/core/theme/icon-names.ts
//   npm run check:icons  falla si se usa un icono que no está (CI)
//
// Busca las palabras del código y de los datos de serie (migraciones) que son el nombre de un icono.
// Sobran algunas («list», «home» como texto), pero no falta ninguna. Lo que se elija en administración
// y no esté aquí carga la letra completa al vuelo (icon-font.ts).
import { existsSync, readdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { createRequire } from 'node:module';
import * as hb from 'harfbuzzjs';

const require = createRequire(import.meta.url);
const fontverter = require('fontverter');
const subsetFont = require('subset-font');

const FULL =
  'node_modules/@fontsource-variable/material-symbols-outlined/files/material-symbols-outlined-latin-fill-normal.woff2';
const FONT = 'src/styles/icons.woff2';
const NAMES = 'src/app/core/theme/icon-names.ts';
const BACKEND = '../backend/src/main';

const words = new Set();
function walk(dir) {
  for (const e of readdirSync(dir, { withFileTypes: true })) {
    const path = join(dir, e.name);
    if (e.isDirectory()) {
      if (e.name !== 'api') walk(path);
    } else if (/\.(ts|html|sql|java)$/.test(e.name) && !/\.spec\.ts$|icon-names\.ts$/.test(e.name)) {
      const text = readFileSync(path, 'utf8');
      // Entre comillas o como contenido de una etiqueta, que es como se escribe un icono
      for (const m of text.matchAll(/(?<=['"`>\s])[a-z][a-z0-9_]{1,40}(?=['"`<\s])/g)) words.add(m[0]);
    }
  }
}
walk('src/app');
// En la imagen de Docker solo está el frontend: allí no se regenera nada
if (!existsSync(BACKEND)) throw new Error('Hace falta el repositorio entero (falta backend)');
walk(BACKEND);

const sfnt = await fontverter.convert(readFileSync(FULL), 'truetype');
const face = new hb.Face(new hb.Blob(sfnt), 0);
const font = new hb.Font(face);
const glyphs = (text) => {
  const buffer = new hb.Buffer();
  buffer.addText(text);
  buffer.guessSegmentProperties();
  hb.shape(font, buffer);
  return buffer.getGlyphInfos().map((g) => g.codepoint);
};
/** De cada dibujo, el carácter propio que tiene en la letra. */
const charOf = new Map();
for (const c of Array.from(face.collectUnicodes())) {
  if (c >= 0xe000) charOf.set(glyphs(String.fromCodePoint(c))[0], c);
}

const names = [...words].sort().filter((w) => {
  const g = glyphs(w);
  return g.length === 1 && charOf.has(g[0]);
});
const list = `// Generado con «npm run icons»: no editar a mano.
/** Iconos que hay en la letra recortada (src/styles/icons.woff2). */
export const ICON_NAMES =
  '${names.join(' ')}';
`;

if (process.argv.includes('--check')) {
  const have = new Set(readFileSync(NAMES, 'utf8').match(/'([^']+)'/)[1].split(' '));
  const missing = names.filter((n) => !have.has(n));
  if (missing.length) {
    console.error('Iconos nuevos sin su dibujo (ejecuta «npm run icons»): ' + missing.join(', '));
    process.exit(1);
  }
  console.log('Los iconos que se usan están en la letra recortada.');
} else {
  const letters = 'abcdefghijklmnopqrstuvwxyz0123456789_ ';
  const text = letters + names.map((n) => String.fromCodePoint(charOf.get(glyphs(n)[0]))).join('');
  const woff2 = await subsetFont(sfnt, text, { targetFormat: 'woff2', noLayoutClosure: true });
  writeFileSync(FONT, woff2);
  writeFileSync(NAMES, list);
  console.log(`${names.length} iconos, ${Math.round(woff2.length / 1024)} KB`);
}
