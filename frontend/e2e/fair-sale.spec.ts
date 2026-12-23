import { expect, test } from '@playwright/test';
import { login, memberHeaders, registerVerified } from './support';

/** Vender en modo feria las cartas elegidas de la colección (ADR-232). */
test('modo feria: elegir qué llevo, vender y cobrar @mobile', async ({ page, request }) => {
  const project = test.info().project.name;
  const me = await registerVerified(request);
  const headers = await memberHeaders(request, me);
  const found = await request.get('/api/v1/items?hobby=tcg&size=12', { headers });
  const cards = ((await found.json()) as { content: { id: string; title: string }[] }).content;
  const one = cards[0];
  const two = cards.find((c) => c.title !== one.title) ?? cards[1];
  for (const [card, quantity] of [
    [one, 2],
    [two, 1],
  ] as const) {
    const saved = await request.patch(`/api/v1/me/items/${card.id}`, {
      headers,
      data: { inCollection: true, quantity },
    });
    expect(saved.ok()).toBeTruthy();
  }

  await login(page, me);
  await page.goto('/ledger');
  if (project === 'mobile') {
    // En el móvil está en el menú (ADR-257)
    await page.getByRole('button', { name: 'Más opciones' }).click();
    await page.getByRole('menuitem', { name: 'Modo feria' }).click();
  } else {
    await page.getByRole('button', { name: 'Modo feria' }).click();
  }
  const fair = page.locator('hc-fair-sale');
  await fair.getByRole('button', { name: 'Elegir de mi colección' }).click();
  await expect(fair.locator('.cards li')).toHaveCount(2);
  const taken = page.waitForResponse((r) => r.url().endsWith('/me/items/bulk') && r.ok());
  await fair.getByRole('button', { name: `Llevar ${one.title}` }).click();
  await taken;
  await page.screenshot({ path: `test-results/fair-pick-${project}.png` });

  // Solo lo que llevo, y sigue puesto al volver a entrar
  await page.reload();
  await expect(fair.locator('.cards li')).toHaveCount(1);
  const card = fair.getByRole('button', { name: `Vender ${one.title}` });
  await card.click();
  await card.click();
  await fair.getByRole('spinbutton', { name: 'Cobras' }).fill('12.5');
  await expect(fair.getByRole('button', { name: /^Cobrar/ })).toBeInViewport();
  await page.screenshot({ path: `test-results/fair-sell-${project}.png` });
  await fair.getByRole('button', { name: /^Cobrar 12,50/ }).click();
  await expect(fair.getByText('Hoy: 2 vendidas · 12,50')).toBeVisible();
  await expect(fair.getByText('Elige primero qué cartas llevas')).toBeVisible();
  await expect(page.locator('.lots')).toContainText(one.title);

  const left = await request.get(`/api/v1/me/items/${one.id}`, { headers });
  expect(((await left.json()) as { inCollection: boolean }).inCollection).toBe(false);
});
