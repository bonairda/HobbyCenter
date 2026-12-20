import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

const ITEM_ID = process.env['E2E_ITEM_ID']!;
const ITEM_TITLE = process.env['E2E_ITEM_TITLE']!;

/** Fase 26 (ADR-102): ponerse un reto, anotar una partida desde la ficha y verlo cumplido. */
test('diario y retos: anotar una partida cumple el reto de sesiones', async ({ page, request }) => {
  const account = await registerVerified(request);
  await login(page, account);

  // Reto: anotar 1 vez en el diario
  await page.goto('/goals');
  await page.getByLabel('Reto').click();
  await page.getByRole('option', { name: 'Anotar en el diario' }).click();
  await page.getByLabel('Meta').fill('1');
  await page.getByRole('button', { name: 'Ponerme el reto' }).click();
  await expect(page.locator('hc-goal-list')).toContainText('0 / 1');

  // Anotar una partida con quién y quién ganó
  await page.goto(`/h/gaming/items/${ITEM_ID}`);
  await page.locator('hc-item-journal').getByRole('button', { name: 'Anotar' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Horas').fill('1');
  await dialog.getByLabel('Minutos').fill('15');
  await dialog.getByRole('button', { name: 'Añadir persona' }).click();
  await dialog.getByRole('textbox', { name: 'Persona 1' }).fill('Luis');
  await dialog.getByRole('checkbox', { name: 'Ganó' }).check();
  await dialog.getByLabel('Notas').fill('Partida reñida');
  await dialog.getByRole('button', { name: 'Guardar' }).click();
  await expect(dialog).toBeHidden();
  await expect(page.locator('hc-item-journal')).toContainText('Lo has jugado 1 vez');
  await expect(page.locator('hc-item-journal')).toContainText('1 h 15 min');

  // En el diario del hobby
  await page.goto('/h/gaming/journal');
  await expect(page.locator('.entries')).toContainText(ITEM_TITLE);
  await expect(page.locator('.entries')).toContainText('Partida reñida');

  // El reto queda cumplido
  await expect(async () => {
    await page.goto('/goals');
    await expect(page.locator('hc-goal-list li.done')).toContainText('1 / 1', { timeout: 1000 });
  }).toPass({ timeout: 15000 });
  await page.screenshot({ path: 'test-results/goals.png', fullPage: true });
});
