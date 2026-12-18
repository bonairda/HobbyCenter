// Escribe la dirección del servidor en la pantalla «Sin conexión» de la app (ADR-143). Lo llama
// Capacitor al copiar la web («capacitor:copy:after»); solo toca la copia del proyecto de Android.
import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';

const root = process.env.CAPACITOR_ROOT_DIR ?? process.cwd();
const url = JSON.parse(process.env.CAPACITOR_CONFIG ?? '{}').server?.url;
const page = join(root, 'android/app/src/main/assets/public/offline.html');
const EMPTY = '<meta name="hc-server" content="" />';

if (url && existsSync(page)) {
  const html = readFileSync(page, 'utf8');
  if (!html.includes(EMPTY)) throw new Error('offline.html ya no tiene el hueco de hc-server');
  const safe = new URL(url).href.replaceAll('&', '&amp;').replaceAll('"', '&quot;');
  writeFileSync(page, html.replace(EMPTY, `<meta name="hc-server" content="${safe}" />`));
  console.log('Pantalla sin conexión preparada con la dirección del servidor.');
}
