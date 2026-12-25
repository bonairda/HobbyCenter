import { APIRequestContext, expect, test } from '@playwright/test';
import { login, PASSWORD, registerVerified } from './support';

const ITEM_ID = process.env['E2E_ITEM_ID']!;

async function bearer(request: APIRequestContext, email: string): Promise<Record<string, string>> {
  const res = await request.post('/api/v1/auth/login', {
    data: { identifier: email, password: PASSWORD },
  });
  return { Authorization: 'Bearer ' + (await res.json()).accessToken };
}

/** ADR-183: con el catálogo ya abierto, el buscador de arriba también busca en él. */
test('el buscador de arriba filtra el catálogo abierto', async ({ page, request }) => {
  const ana = await registerVerified(request);
  const headers = await bearer(request, ana.email);
  const item = await (await request.get(`/api/v1/items/${ITEM_ID}`, { headers })).json();
  await login(page, ana);
  await page.goto('/h/gaming/catalog');
  const search = page.locator('hc-global-search input');
  await search.fill('zzzz nada se llama así');
  await search.press('Enter');
  await expect(page).toHaveURL(/q=zzzz/);
  await expect(page.locator('hc-item-card')).toHaveCount(0);
  await search.fill(item.title);
  await search.press('Enter');
  await expect(page.locator('hc-item-card').first()).toContainText(item.title);
});

test('la colección se filtra por copias', async ({ page, request }) => {
  const ana = await registerVerified(request);
  const headers = await bearer(request, ana.email);
  await request.put(`/api/v1/me/items/${ITEM_ID}`, {
    headers,
    data: { inCollection: true, quantity: 3 },
  });
  await login(page, ana);
  await page.goto('/h/gaming/collection');
  const cards = page.locator('hc-item-card');
  const copies = async (option: RegExp) => {
    await page.getByRole('combobox', { name: 'Copias' }).click();
    await page.getByRole('option', { name: option }).click();
    // La lista se cierra con una animación: abrirla otra vez antes la dejaba a medias
    await expect(page.getByRole('listbox')).toHaveCount(0);
  };
  await expect(cards).toHaveCount(1);
  await copies(/Repetidos/);
  await expect(cards).toHaveCount(1);
  await copies(/Menos de/);
  await expect(cards).toHaveCount(0);
  await page.getByLabel('Cantidad').fill('4');
  await expect(cards).toHaveCount(1);
  await copies(/Más de/);
  await expect(cards).toHaveCount(0);
});

test('cada hobby enseña el dashboard que se elige para él', async ({ page, request }) => {
  const ana = await registerVerified(request);
  const headers = await bearer(request, ana.email);
  await request.get('/api/v1/me/dashboards/default', { headers });
  await request.post('/api/v1/me/dashboards', {
    headers,
    data: { name: 'Mis juegos', hobby: 'gaming' },
  });
  // El hueco del dashboard sale con algo ya apuntado (ADR-306)
  await request.put('/api/v1/me/items/' + ITEM_ID, { headers, data: { inCollection: true } });
  await login(page, ana);
  await page.goto('/h/gaming');
  const panel = page.locator('hc-hobby-dashboard');
  await panel.getByRole('button', { name: 'Elegir dashboard' }).click();
  await page.getByRole('menuitem', { name: /Mis juegos/ }).click();
  await expect(panel.getByRole('heading', { name: 'Mis juegos' })).toBeVisible();
  await page.reload();
  await expect(panel.getByRole('heading', { name: 'Mis juegos' })).toBeVisible();
  await page.goto('/h/lego');
  await expect(page.getByRole('heading', { name: 'Empieza por aquí' })).toBeVisible();
  await expect(panel).toHaveCount(0);

  // En el inicio solo se ve el dashboard; cambiar a otro va en su menú, por hobbies (ADR-288)
  await page.goto('/');
  const home = page.locator('hc-home');
  await expect(home.locator('mat-form-field, hc-part-chips hc-pick-one')).toHaveCount(0);
  await home.locator('.switch').click();
  await page
    .getByRole('group', { name: 'Videojuegos' })
    .getByRole('menuitem', { name: /Mis juegos/ })
    .click();
  await expect(home.locator('.switch')).toContainText('Mis juegos');
  await home.locator('.switch').click();
  await page.getByRole('menuitem', { name: /Editar/ }).click();
  await expect(page).toHaveURL(/\/dashboards\/.+/);
});

/** Un dashboard de todas las cartas enseña solo las del juego en el que se está (ADR-256). */
test('un dashboard sigue el juego elegido', async ({ page, request }) => {
  const me = await registerVerified(request);
  const headers = await bearer(request, me.email);
  for (const game of ['MAGIC', 'POKEMON']) {
    const found = await request.get('/api/v1/items', {
      headers,
      params: { hobby: 'tcg', q: `Carta ${game} E2E` },
    });
    const id = (await found.json()).content[0].id;
    await request.put('/api/v1/me/items/' + id, { headers, data: { inCollection: true } });
  }
  const { id } = await (
    await request.post('/api/v1/me/dashboards', {
      headers,
      data: { name: 'Mis cartas', hobby: 'tcg' },
    })
  ).json();
  await request.put('/api/v1/me/dashboards/' + id, {
    headers,
    data: {
      name: 'Mis cartas',
      hobby: 'tcg',
      visibility: 'PRIVATE',
      widgets: [{ widget: 'RECENTLY_ADDED', w: 6, h: 2, config: { limit: 6 } }],
    },
  });
  await request.put('/api/v1/me/preferences', {
    headers,
    data: { hobbyDashboard: { hobby: 'tcg', dashboardId: id } },
  });
  await login(page, me);
  const widget = page.locator('hc-dashboard-view .widget');
  // Suelto, con todas, y se puede elegir
  await page.goto('/d/' + id);
  await expect(widget).toContainText('Carta MAGIC E2E');
  await expect(widget).toContainText('Carta POKEMON E2E');
  await page.getByRole('option', { name: 'Magic' }).click();
  await expect(widget).not.toContainText('Carta POKEMON E2E');
  await expect(widget).toContainText('Carta MAGIC E2E');
  // Dentro de un juego, solo el suyo y sin elegir otra vez
  await page.goto('/h/tcg?section=POKEMON');
  await expect(widget).toContainText('Carta POKEMON E2E');
  await expect(widget).not.toContainText('Carta MAGIC E2E');
  await expect(page.locator('hc-dashboard-view hc-part-chips mat-chip-listbox')).toHaveCount(0);
});
