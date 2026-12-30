import { expect, test } from '@playwright/test';
import { login, memberHeaders, registerVerified } from './support';

// Las respuestas cambiadas a mano no llegan si contesta el service worker
test.use({ serviceWorkers: 'block' });

/** ADR-124: antes de entrar en las cartas se elige el juego, y dentro solo sale lo suyo. */
test('cartas: se elige el juego antes de entrar y no se mezclan', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.goto('/h/tcg/catalog');
  await expect(page).toHaveURL(/\/h\/tcg\/choose/);
  await expect(page.locator('hc-hobby-tabs, hc-section-switch')).toHaveCount(0);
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
  await page.getByRole('tab', { name: 'Calendario' }).click();
  await expect(page).toHaveURL(/\/h\/tcg\/releases/);
  await expect(page.locator('hc-section-switch button')).toContainText('Pokémon');

  // Se cambia desde la barra de arriba, sin salir del apartado (ADR-369)
  await page.locator('hc-section-switch button').click();
  await expect(page.getByRole('menuitem', { name: 'Pokémon' })).toHaveAttribute(
    'aria-current',
    'true',
  );
  await page.getByRole('menuitem', { name: 'Magic' }).click();
  await expect(page).toHaveURL(/\/h\/tcg\/releases/);
  await expect(page.locator('hc-section-switch button')).toContainText('Magic');

  // Con el nombre largo cabe todo en la barra, y el nombre se lee
  for (const width of [320, 412, 768, 900, 1024, 1280]) {
    await page.setViewportSize({ width, height: 800 });
    // El menú lateral se abre o se cierra con el ancho
    await page.waitForTimeout(500);
    const out = () =>
      page.locator('.shell__toolbar').evaluate((bar) => {
        const right = bar.getBoundingClientRect().right;
        const ends = [...bar.children].map((c) => c.getBoundingClientRect().right);
        const name = bar.querySelector('hc-section-switch .name')!.clientWidth;
        return Math.max(...ends) <= right + 1 && name >= 44;
      });
    await expect.poll(out, { message: `barra a ${width}px` }).toBe(true);
  }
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
  const bar = page.locator('hc-section-switch button');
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

/** ADR-231: en «Todos» también se filtra: se pasa al tipo del que son los filtros. */
test('catálogo: los filtros salen también en «Todos» y llevan a su tipo', async ({
  page,
  request,
}) => {
  const range = (key: string, min: number | null, max: number | null) => ({
    key,
    values: [],
    min,
    max,
  });
  await page.route('**/api/v1/items/type-counts?*', (r) =>
    r.fulfill({ json: { GAME: 5, DLC: 2 } }),
  );
  await page.route('**/api/v1/items/facets?*', (r) =>
    r.fulfill({
      json: [
        { key: 'platforms', values: [{ value: 'PC', count: 5 }], min: null, max: null },
        { key: 'gameModes', values: [{ value: 'COOP', count: 3 }], min: null, max: null },
        range('rating', 41, 97),
      ],
    }),
  );
  await login(page, await registerVerified(request));
  await page.goto('/h/gaming/catalog');
  const filters = page.locator('aside').filter({ hasText: 'Filtros de «Juego»' });
  await expect(filters).toBeVisible();
  // Entre qué valores están, y nada de lo que no hay
  await expect(filters.getByLabel('Desde')).toHaveAttribute('placeholder', '41');
  await expect(filters).not.toContainText('Un jugador');
  await filters.getByRole('option', { name: /Cooperativo/ }).click();
  await expect(page).toHaveURL(/\/h\/gaming\/catalog\/GAME\?attr=gameModes(:|%3A)COOP/);
  await expect(page.getByText('Filtros de «Juego»')).toHaveCount(0);
});
