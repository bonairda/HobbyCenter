import { APIRequestContext, expect, test } from '@playwright/test';
import { Account, login, PASSWORD, registerVerified } from './support';

const ITEM_ID = process.env['E2E_ITEM_ID']!;
const ITEM_TITLE = process.env['E2E_ITEM_TITLE']!;
const EXPANSION_TITLE = process.env['E2E_EXPANSION_TITLE']!;

async function token(request: APIRequestContext, account: Account): Promise<string> {
  const r = await request.post('/api/v1/auth/login', {
    data: { identifier: account.email, password: PASSWORD },
  });
  return 'Bearer ' + (await r.json()).accessToken;
}

/**
 * Fase 26 (ADR-104): Bea ofrece el juego de pruebas y quiere la expansión; Ana tiene la expansión
 * para intercambiar y quiere el juego. A Ana le sale Bea como intercambio posible. Después Ana
 * presta el juego a Bea y Bea lo ve en «Me han prestado».
 */
test('intercambios sugeridos y préstamos', async ({ page, request }) => {
  const ana = await registerVerified(request);
  const bea = await registerVerified(request);
  const anaAuth = { Authorization: await token(request, ana) };
  const beaAuth = { Authorization: await token(request, bea) };
  const expansion = (
    await (
      await request.get('/api/v1/items', {
        headers: anaAuth,
        params: { hobby: 'gaming', q: EXPANSION_TITLE },
      })
    ).json()
  ).content[0];

  await request.put(`/api/v1/me/items/${ITEM_ID}`, {
    headers: beaAuth,
    data: { inCollection: true, forTrade: true },
  });
  await request.put(`/api/v1/me/items/${expansion.id}`, {
    headers: beaAuth,
    data: { inWishlist: true },
  });
  await request.put(`/api/v1/me/items/${ITEM_ID}`, {
    headers: anaAuth,
    data: { inWishlist: true },
  });
  await request.put(`/api/v1/me/items/${expansion.id}`, {
    headers: anaAuth,
    data: { inCollection: true },
  });

  // Ana marca su expansión «Para intercambiar» desde la ficha
  await login(page, ana);
  await page.goto(`/h/gaming/items/${expansion.id}`);
  await page.getByRole('button', { name: /Detalles de mi ejemplar/ }).click();
  const saved = page.waitForResponse(
    (r) => r.url().includes(`/api/v1/me/items/${expansion.id}`) && r.request().method() === 'PUT',
  );
  await page.getByRole('checkbox', { name: 'Para intercambiar' }).check();
  expect((await saved).ok()).toBe(true);

  await page.goto('/trades');
  const match = page.locator('article.match', { hasText: bea.username });
  await expect(match).toContainText(ITEM_TITLE);
  await expect(match).toContainText(expansion.title);
  await expect(
    match.getByRole('link', { name: /Publicar en el mercado un intercambio/ }),
  ).toHaveAttribute('href', /as=TRADE/);
  await page.screenshot({ path: 'test-results/trades.png', fullPage: true });

  // Ana presta la expansión a Bea
  await page.goto(`/h/gaming/items/${expansion.id}`);
  await page.locator('hc-item-loans').getByRole('button', { name: 'Prestar' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Nombre de usuario').fill(bea.username);
  await dialog.getByRole('button', { name: 'Prestar' }).click();
  await expect(dialog).toBeHidden();
  await expect(page.locator('hc-item-loans')).toContainText(`Prestado a`);

  const borrowed = await (await request.get('/api/v1/me/loans', { headers: beaAuth })).json();
  expect(borrowed.borrowed[0].item.id).toBe(expansion.id);

  await page.goto('/loans');
  await expect(page.locator('article.loan')).toContainText(expansion.title);
  await page.getByRole('button', { name: 'Me lo han devuelto' }).click();
  await expect(page.locator('article.loan.done')).toContainText('devuelto el');
});
