import { expect, test } from '@playwright/test';
import { readFileSync } from 'node:fs';
import { login, registerVerified } from './support';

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

/** Con una VPN, Android puede decir que no hay red aunque la haya (ADR-145). */
test('app: la pantalla sin conexión entra aunque el móvil diga que no hay red', async ({
  page,
}) => {
  await page.addInitScript(() =>
    Object.defineProperty(Navigator.prototype, 'onLine', { get: () => false }),
  );
  const html = readFileSync('mobile/www/offline.html', 'utf8').replace(
    'name="hc-server" content=""',
    'name="hc-server" content="https://casa.ejemplo.ts.net/"',
  );
  await page.route('https://localhost/offline.html', (r) =>
    r.fulfill({ contentType: 'text/html', body: html }),
  );
  await page.route('https://casa.ejemplo.ts.net/**', (r) =>
    r.fulfill({ contentType: 'text/html', body: '<h1>Dentro</h1>' }),
  );
  await page.goto('https://localhost/offline.html');
  await expect(page.getByRole('heading', { name: 'Dentro' })).toBeVisible();
});

test('web: «Sin conexión» depende de si el servidor contesta, y la sesión sigue', async ({
  page,
  request,
}) => {
  await page.addInitScript(() =>
    Object.defineProperty(Navigator.prototype, 'onLine', { get: () => false }),
  );
  const account = await registerVerified(request);
  const asked = page.waitForResponse(/actuator\/health/);
  await login(page, account);
  expect((await asked).ok()).toBeTruthy();
  const banner = page.getByText('Sin conexión con HobbyCenter');
  await expect(page.locator('main')).toBeVisible();
  await expect(banner).toHaveCount(0);

  // El servidor deja de contestar: avisa, y al volver se quita solo sin pedir otra vez la cuenta
  await page.route(/\/(api|actuator)\//, (r) => r.abort());
  await page.evaluate(() => window.dispatchEvent(new Event('offline')));
  await expect(banner).toBeVisible();
  await page.unroute(/\/(api|actuator)\//);
  await expect(banner).toHaveCount(0, { timeout: 15_000 });

  // Recargar mientras se reinicia no cierra la sesión
  await page.route('**/api/v1/auth/refresh', (r) => r.fulfill({ status: 503 }));
  await page.reload();
  await expect(page.locator('input[formcontrolname="identifier"]')).toBeVisible();
  await page.unroute('**/api/v1/auth/refresh');
  await page.goto('/lists');
  await expect(page.getByRole('heading', { name: 'Mis listas' })).toBeVisible();
});
