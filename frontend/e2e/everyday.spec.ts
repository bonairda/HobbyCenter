import { expect, test } from '@playwright/test';
import { readFileSync } from 'node:fs';
import { login, memberHeaders, registerVerified } from './support';

const ITEM_ID = process.env['E2E_ITEM_ID']!;

/** ADR-336: propone algo de lo pendiente o en pausa y se empieza desde ahí. */
test('¿Qué toca ahora? propone algo y lo empieza @mobile', async ({ page, request }) => {
  const me = await registerVerified(request);
  const headers = await memberHeaders(request, me);
  await request.put('/api/v1/me/items/' + ITEM_ID, {
    headers,
    data: { trackingStatus: 'ON_HOLD' },
  });
  await login(page, me);
  await page.goto('/h/gaming');
  await page.getByRole('button', { name: '¿Qué toca ahora?' }).click();
  const dialog = page.getByRole('dialog');
  await expect(dialog.getByText('Te toca')).toBeVisible();
  await expect(dialog.locator('.picked .muted')).toContainText('·');
  // La portada de relleno no tapa el título
  await dialog.locator('strong').click({ trial: true });
  await page.screenshot({ path: `test-results/next-up-${page.viewportSize()!.width}.png` });
  await dialog.getByRole('button', { name: 'Empezar' }).click();
  await expect(dialog).toHaveCount(0);
  await expect(page.locator('.going')).toBeVisible();
  const mine = await (await request.get('/api/v1/me/items/' + ITEM_ID, { headers })).json();
  expect(mine.trackingStatus).toBe('PLAYING');
  // Ya no queda nada que proponer
  await expect(page.getByRole('button', { name: '¿Qué toca ahora?' })).toHaveCount(0);
});

/** ADR-338 y ADR-339: varias cosas de la colección al mercado, y el inventario en PDF. */
test('colección: anunciar lo elegido e inventario en PDF @mobile', async ({ page, request }) => {
  const me = await registerVerified(request);
  const headers = await memberHeaders(request, me);
  await request.put('/api/v1/me/items/' + ITEM_ID, {
    headers,
    data: { inCollection: true, quantity: 2, condition: 'GOOD' },
  });
  await login(page, me);
  await page.goto('/h/gaming/collection');
  const options = page.getByRole('button', { name: 'Opciones de la colección' });
  await expect(page.locator('hc-item-card').first()).toBeVisible();
  const download = page.waitForEvent('download');
  if (await options.isVisible()) {
    await options.click();
    await page.getByRole('menuitem', { name: 'Inventario en PDF' }).click();
  } else await page.getByRole('button', { name: 'Inventario en PDF' }).click();
  const file = await download;
  expect(file.suggestedFilename()).toBe('hobbycenter-gaming.pdf');
  await file.saveAs('test-results/inventario.pdf');
  expect(readFileSync('test-results/inventario.pdf').subarray(0, 5).toString()).toBe('%PDF-');

  await page.getByRole('button', { name: 'Seleccionar' }).click();
  await page.getByRole('button', { name: 'Todos', exact: true }).click();
  await page.getByRole('button', { name: 'Cambiar' }).click();
  await page.getByRole('menuitem', { name: 'Anunciar en el mercado' }).click();
  const dialog = page.getByRole('dialog');
  const publish = dialog.getByRole('button', { name: 'Publicar' });
  // Si ya se vendió otro igual, viene con precio
  await dialog.getByLabel(/^Precio de /).fill('');
  await expect(publish).toBeDisabled();
  await dialog.getByLabel(/^Precio de /).fill('12.5');
  await page.screenshot({ path: `test-results/list-many-${page.viewportSize()!.width}.png` });
  await publish.click();
  await expect(page.getByText('1 anuncio publicado')).toBeVisible();
  const mine = await (
    await request.get('/api/v1/marketplace/listings?item=' + ITEM_ID, { headers })
  ).json();
  expect(JSON.stringify(mine)).toContain('1250');
});

/** ADR-340: un enlace privado que lee el calendario del móvil, hasta que se quita. */
test('calendario: crear, leer y quitar el enlace @mobile', async ({
  page,
  request,
  playwright,
}) => {
  const me = await registerVerified(request);
  await login(page, me);
  await page.goto('/h/gaming/releases');
  await page.getByRole('button', { name: 'Verlo en el calendario del móvil' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: 'Crear enlace' }).click();
  const link = (await dialog.locator('code').textContent())!.trim();
  await expect(dialog.getByRole('link', { name: 'Abrir en mi calendario' })).toHaveAttribute(
    'href',
    link.replace(/^http:/, 'webcal:'),
  );
  await page.screenshot({ path: `test-results/calendar-link-${page.viewportSize()!.width}.png` });
  const nobody = await playwright.request.newContext();
  const calendar = await nobody.get(link);
  expect(calendar.headers()['content-type']).toContain('text/calendar');
  expect(await calendar.text()).toContain('BEGIN:VCALENDAR');
  await dialog.getByRole('button', { name: 'Quitar' }).click();
  await expect(dialog.getByRole('button', { name: 'Crear enlace' })).toBeVisible();
  expect((await nobody.get(link)).status()).toBe(404);
});

/** ADR-341: se encuentra un mensaje antiguo y se va a él, aunque aún no estuviera cargado. */
test('mensajes: buscar uno antiguo y abrirlo @mobile', async ({ page, request }) => {
  const ana = await registerVerified(request);
  const bob = await registerVerified(request);
  const headers = await memberHeaders(request, ana);
  const first = await request.post('/api/v1/conversations', {
    headers,
    data: { username: bob.username, body: 'Quedamos junto al camión de los cómics' },
  });
  const { conversationId } = await first.json();
  for (let i = 0; i < 60; i++) {
    const sent = await request.post(`/api/v1/conversations/${conversationId}/messages`, {
      headers,
      data: { body: 'Relleno ' + i },
    });
    if (!sent.ok()) break;
  }
  await login(page, ana);
  await page.goto('/messages');
  await page.getByLabel('Buscar en tus mensajes').fill('CAMION');
  const hit = page.locator('.threads li');
  await expect(hit).toHaveCount(1);
  await expect(hit).toContainText('junto al camión');
  await page.screenshot({ path: `test-results/message-search-${page.viewportSize()!.width}.png` });
  await hit.locator('a').click();
  await expect(page.locator('.msg').filter({ hasText: 'junto al camión' })).toBeInViewport();
  await page.goto('/messages');
  await page.getByLabel('Buscar en tus mensajes').fill('zzzz');
  await expect(page.getByText('Nada con esas palabras')).toBeVisible();
});

/** ADR-334: la descripción se traduce en la propia ficha, sin salir ni mandarla a nadie. */
test('ficha: traducir la descripción en el propio dispositivo', async ({ page, request }) => {
  test.setTimeout(90_000);
  const me = await registerVerified(request);
  await page.route('**/api/v1/items/' + ITEM_ID, async (r) => {
    const answer = await r.fetch();
    const item = await answer.json();
    await r.fulfill({
      response: answer,
      json: {
        ...item,
        description: 'The story of a boy who lives with his dragon in the mountain.',
      },
    });
  });
  // Hay navegadores cuyo traductor no contesta nunca: no se le puede esperar
  await page.addInitScript(() =>
    Object.assign(window, { Translator: { availability: () => new Promise(() => undefined) } }),
  );
  const outside: string[] = [];
  page.on('request', (r) => {
    if (/google/.test(r.url())) outside.push(r.url());
  });
  await login(page, me);
  await page.goto('/h/gaming/items/' + ITEM_ID);
  await page.getByRole('button', { name: 'Traducir' }).click();
  await expect(page.locator('.description')).toContainText('dragón', { timeout: 60_000 });
  await page.screenshot({ path: 'test-results/translated.png' });
  expect(outside).toEqual([]);
});
