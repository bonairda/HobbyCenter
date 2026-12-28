import { expect, test } from '@playwright/test';
import { fakeCamera, login, registerVerified } from './support';

/** Abrir sobres leyendo sin parar, su historial (ADR-357) y verlo en otra pantalla a la vez (ADR-358). */
const CARD = ['R 0284', 'EEE • EN   © 2026 Wizards of the Coast'];

test('abrir sobres: lee sola, se ve en la otra pantalla y queda en el historial @mobile', async ({
  page,
  request,
  browser,
}) => {
  const account = await registerVerified(request);
  const other = await browser.newContext({ locale: 'es-ES' });
  const web = await other.newPage();
  await login(web, account);
  await web.goto('/h/tcg/scan/history/live?section=MAGIC');
  await expect(web.getByText('Las cartas saldrán aquí')).toBeVisible();

  await fakeCamera(page, 'Carta MAGIC E2E', CARD, true);
  await login(page, account);
  await page.goto('/h/tcg/scan?section=MAGIC');
  await page.getByRole('button', { name: 'Abrir sobres' }).click();
  // Sin tocar nada más
  await expect(page.locator('.opening')).toContainText('1 carta', { timeout: 45_000 });
  await expect(page.locator('.opening')).toContainText('Sobre 1');
  await page.screenshot({ path: `test-results/packs-${test.info().project.name}.png` });

  await expect(web.locator('.last')).toContainText('Carta MAGIC E2E', { timeout: 10_000 });
  await expect(web.getByText('En directo')).toBeVisible();
  await web.screenshot({ path: `test-results/packs-live-${test.info().project.name}.png` });

  await page.getByRole('button', { name: 'Otro sobre' }).click();
  await expect(page.locator('.opening')).toContainText('Sobre 2');
  await expect(page.getByRole('button', { name: 'Otro sobre' })).toBeDisabled();
  await page.getByRole('button', { name: 'Terminar' }).click();
  await expect(page.getByRole('heading', { name: 'Sobres abiertos' })).toBeVisible();

  await page.getByRole('button', { name: 'Lo que costaron' }).click();
  await page.getByRole('dialog').getByRole('spinbutton').fill('4.5');
  await page.getByRole('dialog').getByRole('button').last().click();
  await expect(page.locator('dl')).toContainText('4,50');
  expect(
    await page.evaluate(() => document.documentElement.scrollWidth - innerWidth),
  ).toBeLessThanOrEqual(0);
  await page.screenshot({ path: `test-results/packs-history-${test.info().project.name}.png` });

  await page.goto('/h/tcg/scan/history?section=MAGIC');
  await expect(page.getByRole('link', { name: /Sobres abiertos/ })).toContainText('1 carta');
  await other.close();
});

test('escaneando con otro dispositivo se ofrece verlo aquí', async ({ page, request, browser }) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto('/h/tcg?section=MAGIC');
  const other = await browser.newContext({ locale: 'es-ES' });
  const phone = await other.newPage();
  await fakeCamera(phone, 'Carta MAGIC E2E', CARD, true);
  await login(phone, account);
  await phone.goto('/h/tcg/scan?section=MAGIC');
  await phone.getByRole('button', { name: 'Abrir sobres' }).click();
  await page.getByRole('button', { name: 'Verlo aquí' }).click({ timeout: 45_000 });
  await expect(page.locator('.last')).toContainText('Carta MAGIC E2E');
  await expect(phone.getByRole('button', { name: 'Verlo aquí' })).toHaveCount(0);
  await other.close();
});
