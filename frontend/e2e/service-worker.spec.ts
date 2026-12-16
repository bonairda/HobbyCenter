import { expect, test } from '@playwright/test';

/**
 * Ir a Google y volver son visitas a /api: el service worker no puede contestarlas con la web, que
 * enseñaba «Página no encontrada». Solo existe en la build de producción (la del CI).
 */
test('service worker: las direcciones de la API llegan al servidor', async ({ page }) => {
  test.setTimeout(90_000);
  await page.goto('/login');
  const present = (await page.request.get('/ngsw-worker.js')).headers()['content-type'];
  test.skip(!present?.includes('javascript'), 'servidor de desarrollo, sin service worker');
  await page.evaluate(async () => {
    await navigator.serviceWorker.register('/ngsw-worker.js');
    await navigator.serviceWorker.ready;
  });
  await page.reload();
  await expect
    .poll(() => page.evaluate(() => !!navigator.serviceWorker.controller), { timeout: 30_000 })
    .toBe(true);
  // Con la web ya instalada, una ruta suya la sirve el service worker y una de la API no
  await page.goto('/register');
  await expect(page.locator('input[formcontrolname="email"]')).toBeVisible();
  const response = await page.goto('/api/v1/auth/providers');
  expect(response!.headers()['content-type']).toContain('application/json');
});
