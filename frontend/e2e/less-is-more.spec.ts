import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

/** Buscar fuera, cargar al bajar y retos sin repetir (ADR-320). */
test('una búsqueda sin nada ofrece las fuentes de un hobby y proponerlo', async ({
  page,
  request,
}) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await login(page, await registerVerified(request));
  await page.goto('/search?q=zzqxw');
  const elsewhere = page.locator('hc-search-elsewhere');
  await elsewhere.getByRole('button', { name: 'Videojuegos' }).click();
  await page.screenshot({ path: 'test-results/search-elsewhere.png', fullPage: true });
  await elsewhere.getByRole('link', { name: 'Proponer «zzqxw»' }).click();
  await expect(page).toHaveURL(/\/h\/gaming\/items\/new\?title=zzqxw/);
});

test('el inicio de un hobby pide lo de abajo al llegar', async ({ page, request }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await login(page, await registerVerified(request));
  const asked: string[] = [];
  page.on('request', (r) => asked.push(new URL(r.url()).pathname));
  await page.goto('/h/gaming');
  await expect(page.getByRole('heading', { name: 'Lo más popular' })).toBeVisible();
  // Con lo de arriba ya pintado, lo de abajo sigue sin pedirse
  await page.waitForTimeout(1500);
  expect(asked).not.toContain('/api/v1/me/people');
  const scroller = page.locator('.shell__content');
  await expect(async () => {
    await scroller.evaluate((e) => (e.scrollTop = e.scrollHeight));
    expect(asked).toContain('/api/v1/me/people');
  }).toPass({ timeout: 15000 });
});

test('un reto propio no se repite, y lo dice', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.goto('/goals?hobby=gaming');
  const add = async () => {
    await page.getByLabel('Reto', { exact: true }).click();
    await page.getByRole('option', { name: 'Otro, con tu propio nombre' }).click();
    await page.getByLabel('Nombre del reto').fill('Sin morir');
    await page.getByRole('button', { name: 'Ponerme el reto' }).click();
  };
  await add();
  await expect(page.locator('hc-goal-list li')).toHaveCount(1);
  await add();
  await expect(page.getByRole('alert')).toContainText('Ya tienes ese reto');
  await expect(page.locator('hc-goal-list li')).toHaveCount(1);
});
