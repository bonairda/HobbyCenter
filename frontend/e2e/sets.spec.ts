import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

const ITEM_ID = process.env['E2E_ITEM_ID']!;
const ITEM_TITLE = process.env['E2E_ITEM_TITLE']!;
const EXPANSION_TITLE = process.env['E2E_EXPANSION_TITLE']!;

/**
 * Fase 27 (ADR-116): el juego base y su expansión forman un set; se marca con el botón de debajo (tocar la carta abre su ficha), se completa y
 * lo que falta va a la wishlist. Y un set propio al que se le añade algo.
 */
test('sets: marcar con su botón, abrir la ficha, completar y lo que falta a la wishlist', async ({
  page,
  request,
}) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto(`/h/gaming/items/${ITEM_ID}`);
  await page.getByRole('button', { name: /Añadir a mi colección/ }).click();
  await expect(page.getByRole('button', { name: /Detalles de mi ejemplar/ })).toBeVisible();

  // «Mis series» y «Mis sets» llevan ahora a «Listas» (ADR-177)
  await page.goto('/h/gaming/series');
  await expect(page).toHaveURL(/\/h\/gaming\/lists$/);
  const card = page.locator('hc-set-card', { hasText: ITEM_TITLE });
  await expect(card).toContainText('1 de 2');
  await card.click();

  // Tocar la carta abre su ficha, sin añadir nada (ADR-219)
  const tile = page.locator('li.tile', { hasText: EXPANSION_TITLE });
  await tile.getByRole('link').click();
  await expect(page.getByRole('heading', { name: EXPANSION_TITLE }).first()).toBeVisible();
  await page.goBack();
  await expect(page.locator('.progress')).toContainText('1 de 2');

  await tile.getByRole('button', { name: `Añadir ${EXPANSION_TITLE} a mi colección` }).click();
  await expect(page.getByText('¡Completa!').first()).toBeVisible();

  // Una copia más: cuenta como repetida
  await page.getByRole('button', { name: `Una copia más de ${EXPANSION_TITLE}` }).click();
  await expect(page.locator('li.tile', { hasText: EXPANSION_TITLE })).toContainText('2 copias');
  await page.getByRole('radio', { name: 'Repetidas' }).click();
  await expect(page.locator('li.tile')).toHaveCount(1);
  await page.getByRole('radio', { name: 'Todas' }).click();

  // Sin copias sale de la colección; lo que falta, a la wishlist
  await page.getByRole('button', { name: `Una copia menos de ${EXPANSION_TITLE}` }).click();
  await page.getByRole('button', { name: `Quitar ${EXPANSION_TITLE} de mi colección` }).click();
  await expect(page.locator('.progress')).toContainText('1 de 2');
  await page.getByRole('button', { name: 'Lo que falta, a la lista de deseos' }).click();
  await page
    .getByRole('dialog')
    .getByRole('button', { name: /Confirmar|Aceptar|Añadir|Sí/ })
    .click();
  await expect(page.getByText('1 añadido a la lista de deseos')).toBeVisible();
  await expect(
    page.getByRole('button', { name: 'Lo que falta, a la lista de deseos' }),
  ).toBeHidden();

  // Seguirlo como objetivo: sale en «Mis objetivos»
  await page.getByRole('button', { name: 'Ponerlo como objetivo' }).click();
  await expect(page.getByRole('switch', { name: 'Es un objetivo' })).toBeChecked();
  await page.screenshot({ path: 'test-results/set-detail.png', fullPage: true });
  await page.goto('/h/gaming/lists');
  await expect(page.getByRole('heading', { name: 'Mis objetivos' })).toBeVisible();
  await expect(page.locator('hc-set-card', { hasText: ITEM_TITLE })).toContainText('Objetivo');
});

test('listas: crear una para completar y añadirle algo', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.goto('/h/gaming/lists');
  await page.getByRole('button', { name: 'Crear lista' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Nombre de la lista').fill('Favoritos E2E');
  await dialog.getByRole('button', { name: 'Crear lista' }).click();
  await expect(page).toHaveURL(/\/h\/gaming\/lists\/list:/);
  await expect(page.getByRole('heading', { name: 'Favoritos E2E' })).toBeVisible();
  await expect(page.getByText('Tu lista aún no tiene nada')).toBeVisible();

  await page.getByLabel('Añadir a la lista').fill(ITEM_TITLE);
  await page.getByRole('option', { name: new RegExp(ITEM_TITLE) }).click();
  const tile = page.locator('li.tile', { hasText: ITEM_TITLE });
  await expect(tile).toBeVisible();
  await tile.getByRole('button', { name: /a mi colección$/ }).click();
  await expect(page.locator('.progress')).toContainText('1 de 1');
  await page.screenshot({ path: 'test-results/own-set.png', fullPage: true });
});
