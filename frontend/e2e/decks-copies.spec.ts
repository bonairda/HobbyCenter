import { expect, test } from '@playwright/test';
import { login, memberHeaders, registerVerified } from './support';

const PIXEL =
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==';

/** Mazos (ADR-250) y fichas de copias con su sitio (ADR-248, ADR-249). */
test('un mazo desde una lista dice lo que falta', async ({ page, request }) => {
  const me = await registerVerified(request);
  await login(page, me);
  await page.goto('/h/tcg/decks?section=MAGIC');
  await page.getByRole('button', { name: 'Nuevo mazo' }).click();
  await page.getByLabel('Nombre del mazo').fill('Mazo de prueba');
  await page.getByRole('button', { name: 'Crear', exact: true }).click();
  await expect(page.locator('h1')).toHaveText('Mazo de prueba');

  await page.getByRole('button', { name: 'Pegar una lista' }).click();
  await page.locator('textarea').fill('Deck\n3 Carta MAGIC E2E\n2 Esta no existe E2E');
  await page.getByRole('button', { name: 'Añadir al mazo' }).click();
  await expect(page.getByText('2 Esta no existe E2E')).toBeVisible();
  await page.getByRole('button', { name: 'Cerrar' }).click();
  const card = page.locator('.cards > li', { hasText: 'Carta MAGIC E2E' });
  await expect(card).toContainText('Tienes 0 de 3');
  await card.getByRole('button', { name: /^Otra copia/ }).click();
  await expect(card).toContainText('Tienes 0 de 4');
  await page.screenshot({ path: 'test-results/deck.png', fullPage: true });
  await page.getByRole('button', { name: 'Pasar a la lista de deseos' }).click();
  await expect(page.getByText('1 carta añadida a tu lista de deseos')).toBeVisible();

  await page.goto('/h/tcg/decks');
  await expect(page.locator('.deck')).toContainText('4 cartas');
});

test('una copia graduada con foto, y dónde está guardada', async ({ page, request }) => {
  const me = await registerVerified(request);
  const headers = await memberHeaders(request, me);
  const found = await request.get('/api/v1/items?hobby=tcg&q=Carta%20MAGIC%20E2E', { headers });
  const card = (await found.json()).content[0].id;
  await request.patch('/api/v1/me/items/' + card, { headers, data: { inCollection: true } });
  await login(page, me);
  await page.goto('/h/tcg/items/' + card);
  await page.getByRole('button', { name: 'Graduada, con fotos o con su valor' }).click();
  await page.getByRole('combobox', { name: 'Graduada por' }).click();
  await page.getByRole('option', { name: 'PSA' }).click();
  const dialog = page.locator('hc-copy-dialog');
  await dialog.getByLabel('Nota', { exact: true }).fill('9');
  await dialog.getByLabel('Lo que vale').fill('120');
  await dialog.locator('input[type="file"]').setInputFiles({
    name: 'carta.png',
    mimeType: 'image/png',
    buffer: Buffer.from(PIXEL, 'base64'),
  });
  await expect(dialog.locator('.photo')).toHaveCount(1);
  await page.screenshot({ path: 'test-results/copy-dialog.png' });
  await dialog.getByRole('button', { name: 'Guardar' }).click();
  await expect(page.locator('hc-item-copies')).toContainText('PSA 9');
  await expect(page.locator('hc-item-copies')).toContainText('120');

  await page.getByRole('button', { name: 'Detalles de mi ejemplar' }).click();
  const place = page.locator('hc-item-actions').getByLabel('Dónde está');
  await place.fill('Caja 1');
  await page.locator('hc-item-actions').getByRole('button', { name: 'Guardar' }).first().click();
  await expect
    .poll(
      async () =>
        (await (await request.get('/api/v1/me/items/' + card, { headers })).json()).location,
    )
    .toBe('Caja 1');

  await page.goto('/h/tcg/collection?section=MAGIC');
  await page.getByRole('combobox', { name: 'Dónde está' }).click();
  await page.getByRole('option', { name: /Caja 1/ }).click();
  await expect(page.getByText('Carta MAGIC E2E').first()).toBeVisible();
  await page.screenshot({ path: 'test-results/places.png' });
});
