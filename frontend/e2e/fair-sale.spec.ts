import { expect, test } from '@playwright/test';
import { login, memberHeaders, registerVerified } from './support';

/** En la misma mesa se vende: lo que doy sale de mi colección y lo que recibo es dinero (ADR-300). */
test('modo feria: vender de mi colección y cobrar @mobile', async ({ page, request }) => {
  const project = test.info().project.name;
  const me = await registerVerified(request);
  const headers = await memberHeaders(request, me);
  const found = await request.get('/api/v1/items?hobby=tcg&section=MAGIC&size=12', { headers });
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
  await page.goto('/h/tcg/fair?section=MAGIC');
  await page.getByRole('button', { name: 'De mi colección' }).click();
  const mine = page.getByRole('dialog');
  await expect(mine.locator('li')).toHaveCount(2);
  const card = mine.getByRole('button', { name: `Añadir ${one.title}` });
  await card.click();
  await card.click();
  // No más copias de las que tengo
  await expect(card).toBeDisabled();
  await page.screenshot({ path: `test-results/fair-pick-${project}.png` });
  await mine.getByRole('button', { name: 'Listo: 2' }).click();
  await expect(mine).toBeHidden();

  await page.getByRole('spinbutton', { name: 'Me pagan' }).fill('12.5');
  const save = page.getByRole('button', { name: 'Registrar venta' });
  await expect(save).toBeInViewport();
  await page.screenshot({ path: `test-results/fair-sell-${project}.png` });
  await save.click();
  await expect(page.getByText('Hoy: 1 operación')).toBeVisible();
  await expect(page.getByText('+12,50')).toBeVisible();
  await expect(save).toHaveCount(0);

  // Queda en compras y ventas, y de ahí se vuelve a la feria del hobby que se mira
  await page.goto('/ledger');
  await expect(page.locator('.lots')).toContainText(one.title);
  if (project === 'mobile')
    await page.getByRole('button', { name: 'Más opciones', exact: true }).click();
  await page.getByRole(project === 'mobile' ? 'menuitem' : 'link', { name: 'Modo feria' }).click();
  await expect(page).toHaveURL(/\/h\/tcg\/fair/);

  const left = await request.get(`/api/v1/me/items/${one.id}`, { headers });
  expect(((await left.json()) as { inCollection: boolean }).inCollection).toBe(false);
});
