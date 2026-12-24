// Deja al lado de cada fichero de texto su versión en brotli (ADR-290): al máximo tarda demasiado para
// hacerlo en cada petición, y al construir la imagen se hace una vez.
import { readdir, readFile, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { promisify } from 'node:util';
import { brotliCompress, constants } from 'node:zlib';

const compress = promisify(brotliCompress);
const root = process.argv[2];
const files = (await readdir(root, { recursive: true, withFileTypes: true }))
  .filter((f) => f.isFile() && /\.(js|css|html|json|svg|wasm|webmanifest)$/.test(f.name))
  .map((f) => join(f.parentPath, f.name));

let before = 0;
let after = 0;
async function worker() {
  for (let file = files.pop(); file; file = files.pop()) {
    const data = await readFile(file);
    if (data.length < 1024) continue;
    const small = await compress(data, {
      params: { [constants.BROTLI_PARAM_SIZE_HINT]: data.length },
    });
    if (small.length >= data.length) continue;
    await writeFile(file + '.br', small);
    before += data.length;
    after += small.length;
  }
}
await Promise.all(Array.from({ length: 4 }, worker));
console.log(`Comprimido: ${Math.round(before / 1024)} KB -> ${Math.round(after / 1024)} KB`);
