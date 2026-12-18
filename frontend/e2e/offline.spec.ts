import { expect, test } from '@playwright/test';
import { readFileSync } from 'node:fs';

/**
 * Pantalla «Sin conexión» de la app (ADR-143): dice qué pasa, se nota que reintenta y entra sola.
 * Se sirve como lo hace Capacitor, con la dirección del servidor ya puesta.
 */
test.use({ serviceWorkers: 'block' });

test('app: reintentar dice qué pasa y entra cuando el servidor contesta', async ({ page }) => {
  const html = readFileSync('mobile/www/offline.html', 'utf8').replace(
    'name="hc-server" content=""',
    'name="hc-server" content="https://casa.ejemplo.ts.net/"',
  );
  let up = false;
  await page.route('https://localhost/offline.html', (r) =>
    r.fulfill({ contentType: 'text/html', body: html }),
  );
  await page.route('https://casa.ejemplo.ts.net/**', (r) =>
    up ? r.fulfill({ contentType: 'text/html', body: '<h1>Dentro</h1>' }) : r.abort(),
  );

  await page.goto('https://localhost/offline.html');
  await expect(page.getByRole('heading', { name: 'No llego al servidor' })).toBeVisible();
  await expect(page.getByText('abre la app Tailscale')).toBeVisible();
  await page.getByRole('button', { name: 'Reintentar' }).click();
  await expect(page.getByRole('button', { name: 'Conectando…' })).toBeVisible();
  await expect(page.getByRole('status')).toContainText('Sigue sin contestar');

  await page.context().setOffline(true);
  await expect(page.getByRole('heading', { name: 'Sin conexión a internet' })).toBeVisible();

  // Al volver la red entra sin tocar nada
  up = true;
  await page.context().setOffline(false);
  await expect(page.getByRole('heading', { name: 'Dentro' })).toBeVisible();
});
