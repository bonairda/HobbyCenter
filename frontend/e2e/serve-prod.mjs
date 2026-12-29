// Sirve la build de producción como Caddy (ADR-112): misma política de contenido que el Caddyfile,
// la SPA con su index.html y /api, /actuator y /.well-known al backend. Las violaciones de la
// política que comunica el navegador se anotan en un fichero (el CI falla si hay alguna).
//
//   node e2e/serve-prod.mjs [puerto=4200] [informe=csp-violations.ndjson]
//
// E2E_STORAGE_ORIGIN (por defecto http://localhost:8333) es el almacenamiento S3 local: en
// producción las imágenes vienen de R2 por https, que la política ya admite.
import { createServer, request } from 'node:http';
import { appendFile, mkdir, readFile } from 'node:fs/promises';
import { existsSync, readdirSync, statSync } from 'node:fs';
import { dirname, extname, join, normalize, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const port = Number(process.argv[2] ?? 4200);
const reportFile = resolve(process.argv[3] ?? join(here, '..', 'csp-violations.ndjson'));
const dist = join(here, '..', 'dist');
const root = join(dist, readdirSync(dist)[0], 'browser');
const storage = process.env['E2E_STORAGE_ORIGIN'] ?? 'http://localhost:8333';
const backend = new URL(process.env['E2E_BACKEND'] ?? 'http://127.0.0.1:8080');

const caddy = await readFile(join(here, '..', 'Caddyfile'), 'utf8');
const csp = caddy.match(/Content-Security-Policy "([^"]+)"/)[1];
const policy =
  csp
    .replace('img-src ', `img-src ${storage} `)
    .replace('connect-src ', `connect-src ${storage} `) + '; report-uri /csp-report';

const permissions = caddy.match(/Permissions-Policy "([^"]+)"/)[1];

const types = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript',
  '.mjs': 'text/javascript',
  '.css': 'text/css',
  '.json': 'application/json',
  '.webmanifest': 'application/manifest+json',
  '.png': 'image/png',
  '.svg': 'image/svg+xml',
  '.ico': 'image/x-icon',
  '.woff2': 'font/woff2',
  '.woff': 'font/woff',
  '.wasm': 'application/wasm',
  '.gz': 'application/gzip',
};

await mkdir(dirname(reportFile), { recursive: true });

createServer(async (req, res) => {
  const url = new URL(req.url ?? '/', 'http://localhost');
  if (url.pathname === '/csp-report') {
    let body = '';
    for await (const chunk of req) body += chunk;
    await appendFile(reportFile, body.replace(/\s+/g, ' ') + '\n');
    res.writeHead(204).end();
    return;
  }
  if (/^\/(api|actuator|\.well-known)\//.test(url.pathname)) {
    const upstream = request(
      {
        host: backend.hostname,
        port: backend.port,
        path: req.url,
        method: req.method,
        headers: req.headers,
      },
      (r) => {
        res.writeHead(r.statusCode ?? 502, r.headers);
        r.pipe(res);
      },
    );
    upstream.on('error', () => (res.headersSent ? res.destroy() : res.writeHead(502).end()));
    // Quien deja de escuchar corta también con el backend, como Caddy
    res.on('close', () => upstream.destroy());
    req.pipe(upstream);
    return;
  }
  let file = normalize(join(root, decodeURIComponent(url.pathname)));
  if (!file.startsWith(normalize(root)) || !existsSync(file) || statSync(file).isDirectory()) {
    file = join(root, 'index.html');
  }
  res.writeHead(200, {
    'Content-Type': types[extname(file)] ?? 'application/octet-stream',
    'Content-Security-Policy': policy,
    'Permissions-Policy': permissions,
  });
  res.end(await readFile(file));
}).listen(port, () => console.log(`Build de producción con CSP en http://localhost:${port}`));
