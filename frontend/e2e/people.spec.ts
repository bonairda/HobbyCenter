import AxeBuilder from '@axe-core/playwright';
import { expect, Page, test } from '@playwright/test';
import { login, memberHeaders, newAccount, registerVerified } from './support';

const ITEM_ID = process.env['E2E_ITEM_ID']!;
const PIXEL =
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==';

// Las respuestas cambiadas a mano no llegan si contesta el service worker
test.use({ serviceWorkers: 'block' });

async function accessible(page: Page, where: string): Promise<void> {
  // A medio aparecer, el contraste no es el suyo
  await page.evaluate(() => Promise.allSettled(document.getAnimations().map((a) => a.finished)));
  const axe = await new AxeBuilder({ page }).include(where).analyze();
  expect(axe.violations.flatMap((v) => v.nodes.map((n) => v.id + ' ' + n.html))).toEqual([]);
}

/** ADR-329: una reseña a medias sigue ahí al volver, y al publicarla ya no queda nada. */
test('reseña: lo que se deja a medias se recupera @mobile', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.goto('/h/gaming/items/' + ITEM_ID);
  const review = page.locator('hc-item-reviews');
  const slider = review.getByRole('slider', { name: 'Tu nota en estrellas' });
  const text = review.getByRole('textbox', { name: 'Tu opinión (opcional)' });
  await slider.press('End');
  await text.fill('Lo termino luego');
  await page.reload();
  await expect(text).toHaveValue('Lo termino luego');
  await expect(slider).toHaveAttribute('aria-valuetext', '5 de 5 estrellas');
  await review.getByRole('button', { name: 'Publicar' }).click();
  await expect(review.locator('.mine')).toContainText('Lo termino luego');
  await page.reload();
  await expect(review.locator('.mine')).toContainText('Lo termino luego');
  await expect(text).toHaveCount(0);
});

/** ADR-328: «No me interesa» quita la recomendación, y se puede deshacer. */
test('recomendaciones: quitar una y deshacer @mobile', async ({ page, request }) => {
  const admin = {
    username: '',
    email: process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test',
  };
  const headers = await memberHeaders(request, admin);
  const item = await (await request.get('/api/v1/items/' + ITEM_ID, { headers })).json();
  await page.route('**/me/recommendations?**', (route) =>
    route.fulfill({
      json: [{ id: ITEM_ID, title: item.title, slug: 'x', hobby: 'gaming', contentType: 'GAME' }],
    }),
  );
  await login(page, admin);
  await page.goto('/h/gaming');
  await page.locator('hc-hobby-discover').waitFor();
  const recs = page.locator('.recs');
  await expect(async () => {
    await page.mouse.wheel(0, 3000);
    await expect(recs).toBeVisible({ timeout: 500 });
  }).toPass({ timeout: 20_000 });
  const sent = page.waitForResponse((r) => r.url().endsWith(ITEM_ID + '/dismissed'));
  await recs.getByRole('button', { name: 'No me interesa: ' + item.title }).click();
  expect((await sent).status()).toBe(204);
  await expect(recs).toHaveCount(0);
  const undone = page.waitForResponse((r) => r.request().method() === 'DELETE');
  await page.getByRole('button', { name: 'Deshacer' }).click();
  expect((await undone).status()).toBe(204);
  await expect(recs).toBeVisible();
});

/** ADR-330: las listas públicas de los demás, en su hobby, y se guardan desde ahí. */
test('listas de la gente: se encuentran y se guardan @mobile', async ({ page, request }) => {
  const ana = await registerVerified(request, newAccount('ana'));
  const headers = await memberHeaders(request, ana);
  const name = 'Imprescindibles ' + ana.username;
  const created = await request.post('/api/v1/me/lists', {
    headers,
    data: { name, visibility: 'PUBLIC' },
  });
  const { id } = await created.json();
  await request.put(`/api/v1/me/lists/${id}/items/${ITEM_ID}`, { headers, data: {} });

  await login(page, await registerVerified(request, newAccount('bob')));
  await page.goto('/h/gaming/lists');
  await page.getByRole('radio', { name: 'De la gente' }).click();
  await expect(page).toHaveURL(/tab=people/);
  const card = page.locator('hc-people-lists article', { hasText: name });
  await expect(card).toContainText(ana.username);
  await accessible(page, 'hc-people-lists');
  const save = card.getByRole('button', { name: `Guardar «${name}»` });
  await save.click();
  await expect(card.getByRole('button', { name: `Quitar «${name}»` })).toContainText('1');
  await page.screenshot({ path: `test-results/people-${test.info().project.name}.png` });
  await card.getByRole('link', { name }).click();
  await expect(page).toHaveURL(new RegExp('/lists/' + id));
  await page.goto('/h/books/lists?tab=people');
  await expect(page.locator('hc-people-lists')).toBeVisible();
  await expect(page.getByText(name)).toHaveCount(0);
});

/** ADR-331: quien vende pone el seguimiento y una foto; quien compra los ve. */
test('venta: número de seguimiento y foto del paquete @mobile', async ({
  page,
  browser,
  request,
}) => {
  const seller = await registerVerified(request, newAccount('vende'));
  const buyer = await registerVerified(request, newAccount('compra'));
  const [mine, theirs] = [
    await memberHeaders(request, seller),
    await memberHeaders(request, buyer),
  ];
  await request.put('/api/v1/me/items/' + ITEM_ID, { headers: mine, data: { inCollection: true } });
  const listing = await request.post('/api/v1/marketplace/listings', {
    headers: mine,
    data: { itemId: ITEM_ID, type: 'SALE', priceCents: 1500, shipping: ['SHIPPING'] },
  });
  expect(listing.ok(), await listing.text()).toBeTruthy();
  const offer = await request.post(
    `/api/v1/marketplace/listings/${(await listing.json()).id}/offers`,
    { headers: theirs, data: { amountCents: 1500 } },
  );
  const accepted = await request.post(
    `/api/v1/marketplace/offers/${(await offer.json()).id}/accept`,
    { headers: mine },
  );
  const at = '/marketplace/transactions/' + (await accepted.json()).transactionId;

  await login(page, seller);
  await page.goto(at);
  await page.getByRole('button', { name: 'Marcar como enviado' }).click();
  await page.getByRole('button', { name: 'Añadir datos del envío' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Empresa de transporte').fill('Correos');
  await dialog.getByLabel('Número de seguimiento').fill('PQ4F6E0123456780');
  await dialog.locator('input[type=file]').setInputFiles({
    name: 'paquete.png',
    mimeType: 'image/png',
    buffer: Buffer.from(PIXEL, 'base64'),
  });
  await expect(dialog.locator('.photo')).toHaveCount(1);
  await accessible(page, 'mat-dialog-container');
  await page.screenshot({ path: `test-results/shipment-${test.info().project.name}.png` });
  await dialog.getByRole('button', { name: 'Guardar' }).click();
  await expect(page.locator('hc-shipment')).toContainText('PQ4F6E0123456780');

  const other = await browser.newPage();
  await login(other, buyer);
  await other.goto(at);
  await expect(other.locator('hc-shipment')).toContainText('Correos');
  await expect(other.locator('hc-shipment img')).toHaveCount(1);
  await expect(other.getByRole('button', { name: /datos del envío/ })).toHaveCount(0);
  await other.screenshot({ path: `test-results/shipment-seen-${test.info().project.name}.png` });
  await other.close();
});

/** ADR-332: dentro de un juego, los productos sin abrir van en su propia ficha del catálogo. */
test('catálogo de un juego: cartas y precintado, por separado @mobile', async ({
  page,
  request,
}) => {
  await login(page, await registerVerified(request));
  await page.goto('/h/tcg/catalog?section=POKEMON');
  const types = page.getByRole('listbox', { name: 'Tipo de contenido' });
  await expect(types.getByRole('option', { name: 'Carta', exact: true })).toHaveAttribute(
    'aria-selected',
    'true',
  );
  await types.getByRole('option', { name: 'Precintado' }).click();
  await expect(page).toHaveURL(/\/catalog\/SEALED/);
  await page.getByLabel('Buscar en el catálogo').fill('E2E Booster');
  const box = page.locator('hc-item-card', { hasText: 'E2E Booster Box' }).first();
  await expect(box).toBeVisible();
  await expect(page.getByText('Carta POKEMON E2E')).toHaveCount(0);
  // Volver a tocar el elegido no lo quita
  await types.getByRole('option', { name: 'Precintado' }).click();
  await expect(types.getByRole('option', { name: 'Precintado' })).toHaveAttribute(
    'aria-selected',
    'true',
  );
  await page.screenshot({ path: `test-results/sealed-${test.info().project.name}.png` });
  await box.getByRole('link').first().click();
  await expect(page.getByRole('heading', { level: 1 })).toContainText('E2E Booster Box');
  await page.screenshot({ path: `test-results/sealed-item-${test.info().project.name}.png` });
  await page.goto('/h/tcg/catalog/SEALED');
  await types.getByRole('option', { name: 'Carta', exact: true }).click();
  await expect(page).toHaveURL(/\/h\/tcg\/catalog(\?|$)/);
});
