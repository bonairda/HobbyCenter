// Las esquinas salen de una sola escala (ADR-113): --hc-radius, --hc-radius-sm o --hc-control-radius.
// Falla si un estilo pone una medida suelta (p. ej. «border-radius: 12px»). 50 % solo para círculos.
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { join } from 'node:path';

const ALLOWED = /^(var\(--hc-(radius|radius-sm|control-radius)\)|0|50%|inherit)$/;
const bad = [];

function walk(dir) {
  for (const name of readdirSync(dir)) {
    const path = join(dir, name);
    if (statSync(path).isDirectory()) {
      if (name !== 'api') walk(path);
    } else if (/\.(ts|scss|html)$/.test(name) && !name.endsWith('.spec.ts')) {
      readFileSync(path, 'utf8')
        .split('\n')
        .forEach((line, i) => {
          const m = /border-radius:\s*([^;"'`]+)/.exec(line);
          if (!m) return;
          const parts = m[1].replace('!important', '').trim().split(/\s+(?![^(]*\))/);
          if (!parts.every((p) => ALLOWED.test(p))) bad.push(`${path}:${i + 1}  ${line.trim()}`);
        });
    }
  }
}

walk('src');
if (bad.length) {
  console.error('Esquinas fuera de la escala (usa --hc-radius, --hc-radius-sm o --hc-control-radius):');
  for (const b of bad) console.error('  ' + b);
  process.exit(1);
}
console.log('Esquinas dentro de la escala.');
