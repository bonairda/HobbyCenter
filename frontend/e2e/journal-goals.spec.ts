import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

const ITEM_ID = process.env['E2E_ITEM_ID']!;
const ITEM_TITLE = process.env['E2E_ITEM_TITLE']!;

/** Fase 26 (ADR-102): ponerse un reto, anotar una partida desde la ficha y verlo cumplido. */
test('diario y retos: anotar una partida cumple el reto de sesiones', async ({ page, request }) => {
  const account = await registerVerified(request);
  await login(page, account);

  // Reto: anotar 1 vez en el diario
  await page.goto('/goals?hobby=gaming');
  await page.getByLabel('Reto').click();
  await expect(page.getByRole('option', { name: 'Terminar juegos' })).toBeVisible();
  await expect(page.getByRole('option', { name: 'Completar juegos al 100 %' })).toBeVisible();
  await page.getByRole('option', { name: 'Anotar partidas' }).click();
  await page.getByLabel('Meta').fill('1');
  await page.getByRole('button', { name: 'Ponerme el reto' }).click();
  await expect(page.locator('hc-goal-list')).toContainText('0 / 1');

  // Y uno propio, que se cuenta a mano
  await page.getByLabel('Reto', { exact: true }).click();
  await page.getByRole('option', { name: 'Otro, con tu propio nombre' }).click();
  await page.getByLabel('Nombre del reto').fill('Pasarme uno sin morir');
  await page.getByRole('button', { name: 'Ponerme el reto' }).click();
  const own = page.locator('hc-goal-list li', { hasText: 'Pasarme uno sin morir' });
  await expect(own).toContainText('0 / 1');
  await own.getByRole('button', { name: 'Sumar uno' }).click();
  await expect(own).toHaveClass(/done/);
  // Cambiar la meta y borrar, en su menú
  await own.getByRole('button', { name: 'Opciones del reto' }).click();
  await expect(page.getByRole('menuitem', { name: 'Cambiar la meta' })).toBeVisible();
  await page.getByRole('menuitem', { name: 'Borrar el reto' }).click();
  await page.getByRole('dialog').getByRole('button').last().click();
  await expect(own).toHaveCount(0);
  // Y se puede seguir poniendo otros
  await page.getByLabel('Reto', { exact: true }).click();
  await page.getByRole('option', { name: 'Terminar juegos' }).click();
  await page.getByRole('button', { name: 'Ponerme el reto' }).click();
  await expect(page.locator('hc-goal-list li', { hasText: 'Terminar 1 juego' })).toBeVisible();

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
    await expect(
      page.locator('hc-goal-list li.done', { hasText: 'Anotar 1 partida' }),
    ).toContainText('1 / 1', { timeout: 1000 });
  }).toPass({ timeout: 15000 });
  await page.screenshot({ path: 'test-results/goals.png', fullPage: true });
});
