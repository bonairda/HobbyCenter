import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

const ITEM_ID = process.env['E2E_ITEM_ID']!;

/** Fase 26 (ADR-099): añadir una edición desde la ficha y elegirla para mi copia. */
test('ediciones: añadir una y elegirla en mi colección', async ({ page, request }) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto(`/h/gaming/items/${ITEM_ID}`);
  const label = 'Edición coleccionista ' + account.username;

  await page.getByRole('button', { name: 'Añadir edición' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Nombre').fill(label);
  await dialog.getByLabel('Año').fill('2024');
  await dialog.getByLabel('Acabado o variante').fill('Caja metálica');
  await dialog.getByRole('button', { name: 'Guardar' }).click();
  await expect(dialog).toBeHidden();
  await expect(page.locator('hc-item-editions')).toContainText(label);

  // Mi copia es esa edición
  await page.getByRole('button', { name: /Añadir a mi colección/ }).click();
  await page.getByRole('button', { name: /Detalles de mi ejemplar/ }).click();
  await page.locator('hc-edition-select mat-select').click();
  const saved = page.waitForResponse(
    (r) => r.url().includes(`/api/v1/me/items/${ITEM_ID}`) && r.request().method() === 'PUT',
  );
  await page.getByRole('option', { name: new RegExp(label) }).click();
  expect((await saved).ok()).toBe(true);
  await page.reload();
  await page.getByRole('button', { name: /Detalles de mi ejemplar/ }).click();
  await expect(page.locator('hc-edition-select')).toContainText(label);
  await page.screenshot({ path: 'test-results/editions.png', fullPage: true });
});
