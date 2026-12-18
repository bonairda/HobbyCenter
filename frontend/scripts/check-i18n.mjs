// Los textos en español y en inglés tienen las mismas claves y ninguna repetida: con una clave dos
// veces gana la última y los textos de la primera desaparecen sin avisar.
import { readFileSync } from 'node:fs';

const keys = (o, p = '') =>
  Object.entries(o).flatMap(([k, v]) => (typeof v === 'object' ? keys(v, `${p}${k}.`) : [p + k]));
const read = (lang) => {
  const raw = readFileSync(`public/i18n/${lang}.json`, 'utf8').replaceAll('\r\n', '\n');
  const data = JSON.parse(raw);
  if (JSON.stringify(data, null, 2).split('\n').length !== raw.trimEnd().split('\n').length) {
    bad.push(`${lang}.json: hay claves repetidas (o no tiene una por línea)`);
  }
  return new Set(keys(data));
};
const bad = [];
const es = read('es');
const en = read('en');
for (const k of es) if (!en.has(k)) bad.push(`falta en en.json: ${k}`);
for (const k of en) if (!es.has(k)) bad.push(`falta en es.json: ${k}`);
if (bad.length) {
  console.error(bad.join('\n'));
  process.exit(1);
}
console.log('Textos iguales en los dos idiomas.');
