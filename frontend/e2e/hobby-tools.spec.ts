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
  await login(page, ana);
  await page.goto('/h/gaming');
  const panel = page.locator('hc-hobby-dashboard');
  await panel.getByRole('button', { name: 'Elegir dashboard' }).click();
  await page.getByRole('menuitem', { name: /Mis juegos/ }).click();
  await expect(panel.getByRole('heading', { name: 'Mis juegos' })).toBeVisible();
  await page.reload();
  await expect(panel.getByRole('heading', { name: 'Mis juegos' })).toBeVisible();
  await page.goto('/h/lego');
  await expect(panel).toContainText('Pon aquí uno de tus dashboards');

  // En el inicio, quedarse con los de un hobby
  await page.goto('/');
  await page.getByRole('combobox', { name: 'Hobby' }).click();
  await page.getByRole('option', { name: 'Videojuegos' }).click();
  await expect(page.locator('.dashboard-bar .tab')).toHaveCount(1);
  await expect(page.locator('.dashboard-bar .tab')).toHaveText(/Mis juegos/);
});
