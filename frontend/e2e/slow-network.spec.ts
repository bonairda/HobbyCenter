import { expect, Page, test } from '@playwright/test';
import { login, memberHeaders, registerVerified } from './support';

const ITEM_ID = process.env['E2E_ITEM_ID']!;
const EXPANSION_TITLE = process.env['E2E_EXPANSION_TITLE']!;
const SLOW_MS = 4_000;

test.use({ serviceWorkers: 'block' });

/** El servidor tarda en contestar a los cambios, como con mala cobertura. */
async function slowWrites(page: Page): Promise<string[]> {
  const sent: string[] = [];
  await page.route('**/api/v1/**', async (route) => {
    const r = route.request();
    if (r.method() === 'GET' || /\/auth\//.test(r.url())) return route.continue();
    sent.push(`${r.method()} ${r.postData() ?? ''}`);
    await new Promise((done) => setTimeout(done, SLOW_MS));
    await route.continue();
  });
  return sent;
}

/** ADR-281: cambiar algo de la colección no bloquea nada hasta que conteste el servidor. */
test('con mala red, la ficha y las copias cambian al momento y se guardan', async ({
  page,
  request,
}) => {
  test.slow();
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto(`/h/gaming/items/${ITEM_ID}`);
  const add = page.getByRole('button', { name: /Añadir a mi colección/ });
  await expect(add).toBeVisible();
  const sent = await slowWrites(page);

  const start = Date.now();
  await add.click();
  const details = page.getByRole('button', { name: /Detalles de mi ejemplar/ });
  await expect(details).toBeVisible();
  await details.click();
  const trade = page.getByRole('checkbox', { name: /cambi/i });
  await trade.click();
  await expect(trade).toBeChecked();
  await expect(trade).toBeEnabled();
  expect(Date.now() - start).toBeLessThan(SLOW_MS);

  // Todo llega, en orden, aunque se pulsara antes de que contestara lo anterior
  await expect
    .poll(
      async () => {
        const res = await request.get(`/api/v1/me/items/${ITEM_ID}`, {
          headers: await memberHeaders(request, account),
        });
        const mine = await res.json();
        return [mine.inCollection, mine.forTrade];
      },
      { timeout: 20_000, intervals: [2_000] },
    )
    .toEqual([true, true]);
  expect(sent.length).toBe(2);
  await expect(trade).toBeChecked();
});

test('con mala red, las copias de un set suben a cada pulsación', async ({ page, request }) => {
  test.slow();
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto(`/h/gaming/items/${ITEM_ID}`);
  await page.getByRole('button', { name: /Añadir a mi colección/ }).click();
  await expect(page.getByRole('button', { name: /Detalles de mi ejemplar/ })).toBeVisible();
  await expect(page.getByText('Guardado').first()).toBeVisible();
  await page.goto('/h/gaming/lists');
  await page.locator('hc-set-card').first().click();
  const tile = page.locator('li.tile', { hasText: EXPANSION_TITLE });
  await expect(tile).toBeVisible();
  const sent = await slowWrites(page);

  const start = Date.now();
  await tile.getByRole('button', { name: `Añadir ${EXPANSION_TITLE} a mi colección` }).click();
  const more = page.getByRole('button', { name: `Una copia más de ${EXPANSION_TITLE}` });
  await more.click();
  await more.click();
  await expect(tile).toContainText('3 copias');
  expect(Date.now() - start).toBeLessThan(SLOW_MS);

  // Lo que contesta el servidor por el camino no baja la cuenta
  await page.waitForTimeout(SLOW_MS + 1_000);
  await expect(tile).toContainText('3 copias');
  await page.waitForTimeout(2 * SLOW_MS);
  // Tres pulsaciones, solo el total (ADR-284): meterla en la colección y poner sus copias
  expect(sent.length).toBeLessThanOrEqual(2);
  await page.reload();
  await expect(tile).toContainText('3 copias');
});

/** ADR-284: lo que no llegó a salir se envía al volver a abrir. */
test('cerrar la web con cambios sin enviar no los pierde', async ({ page, request, context }) => {
  test.slow();
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto(`/h/gaming/items/${ITEM_ID}`);
  await page.getByRole('button', { name: /Añadir a mi colección/ }).click();
  const details = page.getByRole('button', { name: /Detalles de mi ejemplar/ });
  await expect(details).toBeVisible();
  await expect(page.getByText('Guardado').first()).toBeVisible();

  // El servidor no llega a contestar a nada
  const hold = async (p: Page) =>
    p.route('**/api/v1/me/**', (route) =>
      route.request().method() === 'GET' ? route.continue() : new Promise<void>(() => undefined),
    );
  await hold(page);
  await details.click();
  await page.getByRole('checkbox', { name: /cambi/i }).click();
  await page
    .getByRole('button', { name: /Lo quiero|deseos|wishlist/i })
    .first()
    .click();

  // En otra pestaña, las copias de un set
  const other = await context.newPage();
  await other.goto('/h/gaming/lists');
  await other.locator('hc-set-card').first().click();
  const tile = other.locator('li.tile', { hasText: EXPANSION_TITLE });
  await expect(tile).toBeVisible();
  await hold(other);
  await tile.getByRole('button', { name: `Añadir ${EXPANSION_TITLE} a mi colección` }).click();
  await other.getByRole('button', { name: `Una copia más de ${EXPANSION_TITLE}` }).click();
  await expect(tile).toContainText('2 copias');

  await page.close();
  await other.close();
  const again = await context.newPage();
  await again.goto('/h/gaming/lists');
  await expect(again.getByText(/cambio/).first()).toBeVisible({ timeout: 15_000 });
  const headers = await memberHeaders(request, account);
  // Cada pestaña se recoge cuando termina de cerrarse: puede haber dos envíos
  await expect
    .poll(async () => {
      const mine = await (await request.get(`/api/v1/me/items/${ITEM_ID}`, { headers })).json();
      return [mine.inCollection, mine.forTrade, mine.inWishlist];
    })
    .toEqual([true, true, true]);
  await again.locator('hc-set-card').first().click();
  await expect(again.locator('li.tile', { hasText: EXPANSION_TITLE })).toContainText('2 copias');
  expect(await again.evaluate(() => localStorage.getItem('hc.unsent'))).toBeNull();
});

/** ADR-282: la segunda vez se ve lo de la última, aunque el servidor tarde. */
test('con mala red, al volver a abrir se ve lo guardado sin esperar', async ({ page, request }) => {
  test.slow();
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto('/h/gaming');
  const title = page.locator('main h1').first();
  await expect(title).toBeVisible();
  await page.waitForTimeout(2_000);
  // Con la letra recortada basta: la entera pesa más de 1 MB
  await expect(page.locator('html')).toHaveClass(/icons-ready/);
  await expect(page.locator('html')).not.toHaveClass(/icons-full/);
  await page.route('**/api/v1/**', async (route) => {
    await new Promise((done) => setTimeout(done, 6_000));
    await route.continue().catch(() => undefined);
  });
  const start = Date.now();
  await page.reload();
  await expect(title).toBeVisible();
  expect(Date.now() - start).toBeLessThan(6_000);
  // Y la sesión sigue siendo buena cuando por fin contesta
  await page.waitForTimeout(14_000);
  await expect(page).toHaveURL(/\/h\/gaming/);
});

/** ADR-286: la consulta de filtros es la más cara del catálogo; se hacía otra vez al llegar los recuentos. */
test('el catálogo de una sección pide los filtros una sola vez', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.goto('/h/tcg?section=MAGIC');
  await expect(page.getByRole('heading').first()).toBeVisible();
  const asked: string[] = [];
  page.on('request', (r) => {
    // Solo las del catálogo: las últimas de la portada del hobby pueden salir todavía
    if (!page.url().includes('/catalog')) return;
    if (/\/api\/v1\/items(\/facets)?\?/.test(r.url())) asked.push(new URL(r.url()).pathname);
  });
  const counts = page.waitForResponse((r) => r.url().includes('/items/type-counts'));
  await page.goto('/h/tcg/catalog');
  await counts;
  await expect(page.locator('hc-item-card').first()).toBeVisible();
  await page.waitForTimeout(500);
  expect(asked.sort()).toEqual(['/api/v1/items', '/api/v1/items/facets']);
});
