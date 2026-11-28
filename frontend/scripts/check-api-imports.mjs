// Impide importar el barrel `api/functions`: cada función generada asigna `.PATH` (efecto
// secundario), así que el barrel arrastra todo el cliente al bundle inicial. Se importa
// cada función desde su fichero de `api/fn/...`.
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { join } from 'node:path';

const offenders = [];
const walk = (dir) => {
  for (const name of readdirSync(dir)) {
    const path = join(dir, name);
    if (statSync(path).isDirectory()) {
      if (!path.endsWith(join('app', 'api'))) walk(path);
    } else if (
      name.endsWith('.ts') &&
      /from '(\.\.?\/)+api\/functions'/.test(readFileSync(path, 'utf8'))
    ) {
      offenders.push(path);
    }
  }
};
['src', 'e2e'].forEach(walk);
if (offenders.length) {
  console.error(
    "Importa desde 'api/fn/...', no desde 'api/functions':\n  " + offenders.join('\n  '),
  );
  process.exit(1);
}
console.log('Imports del cliente API correctos.');
