import { APIRequestContext, expect, test } from '@playwright/test';
import { login, PASSWORD, registerVerified } from './support';

const ITEM_ID = process.env['E2E_ITEM_ID']!;

async function bearer(request: APIRequestContext, email: string): Promise<Record<string, string>> {
  const res = await request.post('/api/v1/auth/login', {
    data: { identifier: email, password: PASSWORD },
  });
  return { Authorization: 'Bearer ' + (await res.json()).accessToken };
}

/** ADR-180: añadir a una lista desde ella, elegir qué vender y abrir un tema desde la comunidad. */
test('listas, vender y comunidad sin rodeos', async ({ page, request }) => {
  const ana = await registerVerified(request);
  const headers = await bearer(request, ana.email);
  const item = await (await request.get(`/api/v1/items/${ITEM_ID}`, { headers })).json();
  await request.put(`/api/v1/me/items/${ITEM_ID}`, { headers, data: { inCollection: true } });
  const list = await (
    await request.post('/api/v1/me/lists', {
      headers,
      data: { name: 'Para probar', visibility: 'PRIVATE', ranked: false },
    })
  ).json();
  const community = await (
    await request.post('/api/v1/communities', {
      headers,
      data: { name: 'Repaso ' + ana.username, visibility: 'PUBLIC' },
    })
  ).json();

  await login(page, ana);
  await page.goto(`/lists/${list.id}`);
  const search = page.getByLabel('Buscar y añadir a la lista');
  await search.fill(item.title);
  await page.getByRole('option', { name: item.title }).first().click();
  await expect(page.locator('.entry')).toHaveCount(1);
  await expect(search).toHaveValue('');

  await page.goto('/marketplace/me');
  await page.getByRole('link', { name: 'Anunciar algo' }).click();
  await page.locator('hc-sell-pick').getByRole('link', { name: item.title }).click();
  await expect(page).toHaveURL(new RegExp(`item=${ITEM_ID}`));
  await expect(page.getByRole('button', { name: 'Publicar anuncio' })).toBeVisible();

  await page.goto(`/c/${community.slug}`);
  await page.getByRole('link', { name: 'Nuevo tema' }).click();
  await page.locator('form.composer .title-input').fill('Primer tema');
  await page.locator('form.composer textarea').fill('Hola a todo el mundo.');
  await page.getByRole('button', { name: 'Publicar' }).click();
  await expect(page).toHaveURL(/\/t\//);
  await page.goto(`/c/${community.slug}`);
  await expect(page.locator('.topics li')).toHaveCount(1);
  expect(
    await page.evaluate(() => document.documentElement.scrollWidth - innerWidth),
  ).toBeLessThanOrEqual(0);
});
