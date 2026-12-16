import { expect, test } from '@playwright/test';
import { login, PASSWORD, registerVerified } from './support';

const ITEM_ID = process.env['E2E_ITEM_ID']!;

/** ADR-130: sin cuenta no se ve nada de HobbyCenter, ni en pantalla ni por la API. */
test('solo con cuenta: sin ella todo lleva a entrar, y después se llega a donde se iba @mobile', async ({
  page,
  request,
}) => {
  const account = await registerVerified(request);
  for (const url of ['/', '/explore', '/h/gaming/catalog', '/u/' + account.username, '/shops']) {
    await page.goto(url);
    await expect(page, url).toHaveURL(/\/login/);
  }
  await expect(page.locator('mat-sidenav a')).toHaveCount(0);
  await expect(page.locator('.shell__bottom-nav')).toHaveCount(0);
  await expect(page.getByRole('search')).toHaveCount(0);
  await page.screenshot({ path: `test-results/login-required-${test.info().project.name}.png` });
  expect((await request.get('/api/v1/items?hobby=gaming')).status()).toBe(401);

  // Un enlace compartido pide entrar y después lleva a su sitio
  await page.goto(`/h/gaming/items/${ITEM_ID}`);
  await expect(page).toHaveURL(/\/login\?returnUrl=/);
  await page.locator('input[formcontrolname="identifier"]').fill(account.email);
  await page.locator('input[formcontrolname="password"]').fill(PASSWORD);
  await page.locator('button[type="submit"]').click();
  await expect(page).toHaveURL(new RegExp('/items/' + ITEM_ID));

  // Registrarse y leer los textos legales sigue abierto
  const visitor = await page.context().browser()!.newPage();
  await visitor.goto('/register');
  await expect(visitor.locator('input[formcontrolname="email"]')).toBeVisible();
  await visitor.goto('/legal/privacy');
  await expect(visitor.getByRole('heading', { level: 1 })).toBeVisible();
  await visitor.close();
});

test('solo con cuenta: al cerrar sesión se vuelve a entrar', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.goto('/');
  await page.locator('.shell__avatar').click();
  await page.getByRole('menuitem', { name: 'Cerrar sesión' }).click();
  await expect(page).toHaveURL(/\/login/);
});
