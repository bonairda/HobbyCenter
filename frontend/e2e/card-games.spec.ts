import { expect, test } from '@playwright/test';
import { login, memberHeaders, registerVerified } from './support';

// Las respuestas cambiadas a mano no llegan si contesta el service worker
test.use({ serviceWorkers: 'block' });

/** ADR-124: antes de entrar en las cartas se elige el juego, y dentro solo sale lo suyo. */
test('cartas: se elige el juego antes de entrar y no se mezclan', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.goto('/h/tcg/catalog');
  await expect(page).toHaveURL(/\/h\/tcg\/choose/);
  await expect(page.locator('hc-hobby-tabs')).toHaveCount(0);
  await page.screenshot({ path: 'test-results/card-games.png', fullPage: true });

  // Elegir lleva a donde se iba
  await page.locator('hc-section-picker a', { hasText: 'Pokémon' }).click();
  await expect(page).toHaveURL(/\/h\/tcg\/catalog/);
  await expect(page.locator('h1')).toContainText('Pokémon');
  await page.getByLabel('Buscar en el catálogo').fill('E2E');
  await expect(page.getByText('Carta POKEMON E2E').first()).toBeVisible();
  await expect(page.getByText('Carta MAGIC E2E')).toHaveCount(0);
  await page.screenshot({ path: 'test-results/card-game-catalog.png' });

  // Filtros de la edición sacados de las propias cartas (ADR-139)
  await page.getByRole('option', { name: /Edición E2E/ }).click();
  await expect(page).toHaveURL(/attr=set(:|%3A)Edici/);
  await expect(page.getByText('Carta POKEMON E2E').first()).toBeVisible();
  await page.getByRole('button', { name: 'Quitar filtros' }).click();

  // Se mantiene al recargar y al cambiar de apartado
  await page.reload();
  await expect(page.locator('h1')).toContainText('Pokémon');
  await page.getByRole('tab', { name: 'Lanzamientos' }).click();
  await expect(page).toHaveURL(/\/h\/tcg\/releases/);
  await expect(page.locator('hc-hobby-tabs .section')).toContainText('Pokémon');

  // Cambiar de juego vuelve al mismo apartado
  await page.locator('hc-hobby-tabs .section a').click();
  await page.locator('hc-section-picker a', { hasText: 'Magic' }).click();
  await expect(page).toHaveURL(/\/h\/tcg\/releases/);
  await expect(page.locator('hc-hobby-tabs .section')).toContainText('Magic');
});

test('cartas: el menú lateral lleva a cada juego', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.goto('/explore');
  const menu = page.locator('mat-sidenav');
  // Los juegos salen plegados y lo que se despliega se recuerda
  await expect(menu.getByRole('link', { name: 'Pokémon' })).toHaveCount(0);
  await menu.getByRole('button', { name: /Secciones de Juegos de cartas/ }).click();
  await menu.getByRole('link', { name: 'Pokémon' }).click();
  await expect(page.locator('h1')).toHaveText('Pokémon');
  await page.goto('/h/tcg/collection');
  await expect(page.locator('h1')).toContainText('Pokémon');
  await expect(menu.getByRole('link', { name: 'Pokémon' })).toBeVisible();
  // Un hobby que no se divide no pregunta nada
  await page.goto('/h/gaming/catalog');
  await expect(page).toHaveURL(/\/h\/gaming\/catalog/);
});

test('cartas: todo el hobby es del juego elegido', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  const bar = page.locator('hc-hobby-tabs .section');
  await page.goto('/h/tcg/community?section=POKEMON');
  await expect(bar).toContainText('Pokémon');
  for (const place of ['journal', 'news', 'scan', 'lists', 'wishlist']) {
    await page.goto('/h/tcg/' + place);
    await expect(bar).toContainText('Pokémon');
  }

  // Una comunidad creada en un juego no sale en otro
  const name = 'Club Pokémon ' + Date.now();
  await page.goto('/h/tcg/community');
  await page.getByRole('button', { name: 'Crear una comunidad' }).click();
  await page.locator('.create').getByLabel('Nombre').fill(name);
  await page.locator('.create').getByRole('button', { name: /Crear/ }).click();
  await expect(page).toHaveURL(/\/c\//);
  await page.goto('/h/tcg/community');
  await expect(page.getByText(name).first()).toBeVisible();
  await page.goto('/h/tcg/community?section=MAGIC');
  await expect(bar).toContainText('Magic');
  await expect(page.getByRole('button', { name: 'Crear una comunidad' })).toBeVisible();
  await expect(page.getByText(name)).toHaveCount(0);

  // Abrir una carta de otro juego desde fuera pasa a ese juego
  const found = await request.get('/api/v1/items?hobby=tcg&q=Carta%20POKEMON%20E2E', {
    headers: await memberHeaders(request),
  });
  const card = (await found.json()).content[0].id;
  await page.goto('/h/tcg/items/' + card);
  await expect(bar).toContainText('Pokémon');
});

test('cartas: un juego importado con la app abierta sale sin recargar', async ({
  page,
  request,
}) => {
  await login(page, await registerVerified(request));
  // Al abrir la app, el servidor aún no tenía cartas de Pokémon
  await page.route('**/api/v1/me/navigation', async (route) => {
    const response = await route.fetch();
    const nav = await response.json();
    for (const h of nav.hobbies) {
      h.sections = h.sections.filter((s: { code: string }) => s.code !== 'POKEMON');
    }
    await route.fulfill({ response, json: nav });
  });
  await page.goto('/explore');
  const menu = page.locator('mat-sidenav');
  await menu.getByRole('button', { name: /Secciones de Juegos de cartas/ }).click();
  await expect(menu.getByRole('link', { name: /Magic/ })).toBeVisible();
  await expect(menu.getByRole('link', { name: 'Pokémon' })).toHaveCount(0);

  await page.unroute('**/api/v1/me/navigation');
  await menu.getByRole('link', { name: 'Juegos de cartas coleccionables' }).click();
  await expect(page.locator('hc-section-picker a', { hasText: 'Pokémon' })).toBeVisible();
  await expect(menu.getByRole('link', { name: 'Pokémon' })).toBeVisible();
});
