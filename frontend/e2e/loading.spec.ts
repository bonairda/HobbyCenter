import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

/** Las dos animaciones de espera (ADR-346): la de entrar y la de los datos. */
test('al entrar se ve el logo, y los datos que tardan se anuncian', async ({ page, request }) => {
  await login(page, await registerVerified(request));

  // El logo está desde el primer momento y se va cuando la pantalla ya está
  await page.goto('/h/gaming', { waitUntil: 'commit' });
  await expect(page.locator('.hc-splash')).toBeVisible();
  await expect(page.locator('.hc-splash')).toHaveCount(0);
  await expect(page.locator('hc-hobby-home h1')).toBeVisible();

  // Con los datos del catálogo en camino, la pantalla no se queda en blanco
  let release = () => undefined as void;
  const held = new Promise<void>((done) => (release = done));
  await page.route('**/api/v1/hobbies/gaming*', async (route) => {
    await held;
    await route.continue();
  });
  await page.goto('/h/gaming/catalog');
  const loading = page.locator('hc-catalog hc-loading').getByRole('progressbar');
  await expect(loading).toBeVisible();
  await expect(page.locator('.hc-splash')).toHaveCount(0);
  release();
  await expect(page.locator('hc-catalog h1')).toBeVisible();
  await expect(loading).toHaveCount(0);
});
