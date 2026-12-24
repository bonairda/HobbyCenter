import { expect, test } from '@playwright/test';
import { login, memberHeaders, registerVerified } from './support';

/** ADR-295 y ADR-297: vender desde la tarjeta al 80 % y mirar las cuentas de un hobby cada vez. */
test('vender desde la tarjeta al 80 % y las cuentas, por hobby @mobile', async ({
  page,
  request,
}) => {
  const project = test.info().project.name;
  const me = await registerVerified(request);
  const headers = await memberHeaders(request, me);
  const found = await request.get('/api/v1/items?hobby=tcg&size=1', { headers });
  const [card] = ((await found.json()) as { content: { id: string; title: string }[] }).content;
  await request.patch(`/api/v1/me/items/${card.id}`, {
    headers,
    data: { inCollection: true, quantity: 1 },
  });
  // Lo que vale, siempre lo mismo: el precio de verdad cambia
  await page.route('**/api/v1/me/ledger/quotes*', (route) =>
    route.fulfill({
      json: [{ itemId: card.id, currency: 'EUR', unitCents: 10000, languages: {} }],
    }),
  );

  await login(page, me);
  await page.goto(`/h/tcg/items/${card.id}`);
  await page.getByRole('button', { name: 'Vender', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await expect(dialog.getByRole('spinbutton', { name: 'Cobras' })).toHaveValue('100');
  await dialog.getByRole('button', { name: '80 %' }).click();
  await page.screenshot({ path: `test-results/sell-${project}.png` });
  await dialog.getByRole('button', { name: /Vendido por 80,00/ }).click();
  await expect(page.getByText(/Vendido por 80,00.*al 80 %/)).toBeVisible();

  // En las cuentas se abre ese hobby, y no hay forma de verlos todos juntos
  await page.goto('/ledger');
  await expect(page.locator('.lots')).toContainText(card.title);
  await expect(page.getByText('Todo junto')).toHaveCount(0);
  await page.goto('/ledger?hobby=gaming');
  await expect(page.locator('.lots')).not.toContainText(card.title);
});

test('las pantallas que reúnen hobbies piden uno', async ({ page, request }) => {
  const me = await registerVerified(request);
  await login(page, me);
  for (const url of ['/ledger', '/ledger/trades', '/goals', '/communities', '/dashboards']) {
    await page.goto(url);
    const chosen = page
      .locator('main hc-hobby-chips')
      .first()
      .locator('[aria-selected=true], [aria-pressed=true], [aria-current=true]');
    await expect(chosen, url).toHaveCount(1);
  }
});
