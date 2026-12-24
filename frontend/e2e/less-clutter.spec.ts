import { expect, test } from '@playwright/test';
import { login, memberHeaders, registerVerified } from './support';

/** Lo que se recoge en el móvil y lo que se ofrece cuando no hay nada (ADR-257). */
test('en el móvil el hobby se elige con un botón y las acciones caben', async ({
  page,
  request,
}) => {
  await page.setViewportSize({ width: 390, height: 844 });
  const me = await registerVerified(request);
  const headers = await memberHeaders(request, me);
  const card = await request.get('/api/v1/items', {
    headers,
    params: { hobby: 'tcg', q: 'Carta MAGIC E2E' },
  });
  const id = (await card.json()).content[0].id;
  await request.put('/api/v1/me/items/' + id, { headers, data: { inCollection: true } });
  await login(page, me);

  await page.goto('/ledger');
  // Empieza por el hobby de lo que se tiene (ADR-297)
  const hobby = page.getByRole('button', { name: /^Hobby: / });
  await expect(hobby).toContainText('Juegos de cartas coleccionables');
  await hobby.click();
  await page.getByRole('menuitemradio', { name: 'Videojuegos' }).click();
  await expect(page).toHaveURL(/hobby=gaming/);
  await expect(page.getByRole('button', { name: 'Registrar compra' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Registrar venta' })).toBeVisible();
  await page.getByRole('button', { name: 'Más opciones' }).click();
  await expect(page.getByRole('menuitem', { name: 'Traer de mi colección' })).toBeVisible();
  await page.keyboard.press('Escape');

  // La marca de «en tu colección» no se monta sobre los botones de la tarjeta
  await page.goto('/h/tcg/catalog?section=MAGIC&q=Carta%20MAGIC%20E2E');
  await expect(page.locator('hc-item-card .tag').first()).toBeVisible();
  await expect(page.locator('hc-item-card .mark')).toHaveCount(0);

  // En la ficha, lo que se hace con el item se ve sin bajar
  await page.goto('/h/tcg/items/' + id);
  await expect(page.getByRole('button', { name: 'En tu colección' }).first()).toBeInViewport();
});

test('la actividad cuenta lo que enseña y el mercado vacío propone qué vender', async ({
  page,
  request,
}) => {
  const me = await registerVerified(request);
  const headers = await memberHeaders(request, me);
  for (const [hobby, q] of [
    ['tcg', 'Carta MAGIC E2E'],
    ['gaming', 'Juego'],
  ]) {
    const found = await request.get('/api/v1/items', { headers, params: { hobby, q } });
    const id = (await found.json()).content[0].id;
    await request.put('/api/v1/me/items/' + id, { headers, data: { inCollection: true } });
  }
  await login(page, me);
  // De amistades no hay nada: no se ofrece ningún hobby con lo mío
  await page.goto('/feed');
  await expect(page.locator('hc-feed hc-empty-state')).toBeVisible();
  await expect(page.locator('hc-pick-one')).toHaveCount(0);

  // Elegir un hobby en el mercado no quita el selector
  await page.goto('/marketplace');
  const menu = page.locator('hc-market-menu button');
  await menu.click();
  await page.getByRole('menuitemradio', { name: /Anime y manga/ }).click();
  await expect(page).toHaveURL(/hobby=anime-manga/);
  await expect(menu).toContainText('Anime y manga');

  // Las cartas abren un submenú con sus juegos (ADR-270)
  await menu.click();
  await page.getByRole('menuitem', { name: /cartas/ }).press('ArrowRight');
  // Con el teclado: el ratón, al cruzar de un menú a otro, a veces cierra el submenú
  await page.getByRole('menuitemradio', { name: /Magic/ }).press('Enter');
  await expect(page).toHaveURL(/hobby=tcg&section=MAGIC/);
  await expect(menu).toContainText('› Magic');

  // Al vender, un hobby cada vez
  await page.goto('/marketplace/sell?hobby=tcg');
  await expect(page.locator('hc-sell-pick .title')).toHaveText(['Carta MAGIC E2E']);
  await page.getByRole('option', { name: /Videojuegos/ }).click();
  await expect(page.locator('hc-sell-pick .title')).not.toHaveText(['Carta MAGIC E2E']);
});
