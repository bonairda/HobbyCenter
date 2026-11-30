import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

const ITEM_ID = process.env['E2E_ITEM_ID']!;
const ITEM_TITLE = process.env['E2E_ITEM_TITLE']!;
const EXPANSION_TITLE = process.env['E2E_EXPANSION_TITLE']!;

/** Fase 26 (ADR-101): con el juego base en la colección, su set muestra la expansión que falta. */
test('series: progreso del set y lo que falta a la wishlist', async ({ page, request }) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto(`/h/gaming/items/${ITEM_ID}`);
  await page.getByRole('button', { name: /Añadir a mi colección/ }).click();
  await expect(page.getByRole('button', { name: /Detalles de mi ejemplar/ })).toBeVisible();

  await page.goto('/h/gaming/series');
  const serie = page.locator('section.serie', { hasText: ITEM_TITLE });
  await expect(serie).toContainText('1 de 2');
  await expect(serie).toContainText(EXPANSION_TITLE);
  await serie.getByRole('button', { name: 'Añadir lo que falta a la wishlist' }).click();
  await expect(page.getByText('Añadidos a la wishlist: 1')).toBeVisible();
  await expect(
    serie.getByRole('button', { name: 'Añadir lo que falta a la wishlist' }),
  ).toBeHidden();
  await page.screenshot({ path: 'test-results/series.png', fullPage: true });
});
