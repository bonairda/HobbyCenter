import { expect, test } from '@playwright/test';
import { readFileSync } from 'node:fs';
import { login, memberHeaders, registerVerified } from './support';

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

/** ADR-335: sin llegar al servidor no se usa nada: una pantalla lo dice y se quita sola. */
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
  const banner = page.getByRole('heading', { name: 'Sin internet' });
  await expect(page.locator('main')).toBeVisible();
  await expect(banner).toHaveCount(0);

  // El servidor deja de contestar: avisa, y al volver se quita solo sin pedir otra vez la cuenta
  await page.route(/\/(api|actuator)\//, (r) => r.abort());
  await page.evaluate(() => window.dispatchEvent(new Event('offline')));
  await expect(banner).toBeVisible();
  await page.screenshot({ path: 'test-results/offline-screen.png' });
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

/** ADR-251: lo que se cambia sin conexión se guarda en el dispositivo y se envía al volver. */
test('lo cambiado sin conexión se envía solo al volver', async ({ page, request, context }) => {
  const me = await registerVerified(request);
  const headers = await memberHeaders(request, me);
  const found = await request.get('/api/v1/items?hobby=tcg&q=Carta%20MAGIC%20E2E', { headers });
  const card = (await found.json()).content[0].id;
  await login(page, me);
  await page.goto('/h/tcg/items/' + card);
  const add = page.getByRole('button', { name: 'Añadir a mi colección' });
  await expect(add).toBeVisible();
  await context.setOffline(true);
  await add.click();
  await expect(page.getByRole('heading', { name: 'Sin internet' })).toBeVisible();
  await context.setOffline(false);
  await expect(page.getByText('Enviado 1 cambio que faltaba')).toBeVisible({
    timeout: 30_000,
  });
  const mine = await (await request.get('/api/v1/me/items/' + card, { headers })).json();
  expect(mine.inCollection).toBe(true);
});
