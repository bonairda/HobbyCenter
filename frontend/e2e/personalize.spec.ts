import { expect, test } from '@playwright/test';
import { login, memberHeaders, registerVerified } from './support';

/** Los bloques del inicio, a gusto de cada persona; el menú, el de la administración (ADR-201, ADR-321). */
test('elegir los bloques del inicio de un hobby no toca el menú', async ({ page, request }) => {
  const me = await registerVerified(request);
  await login(page, me);
  await page.goto('/h/gaming');
  const tabs = page.locator('hc-hobby-tabs');
  await expect(tabs.locator('a', { hasText: 'Catálogo' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Lo más popular' })).toBeVisible();

  await page.getByRole('button', { name: 'Opciones del hobby' }).click();
  await page.getByRole('menuitem', { name: 'Personalizar' }).click();
  const dialog = page.getByRole('dialog');
  await expect(dialog.getByRole('checkbox', { name: 'Catálogo' })).toHaveCount(0);
  await dialog.getByRole('checkbox', { name: 'Lo más popular' }).uncheck();
  await dialog.getByRole('button', { name: 'Guardar' }).click();
  await expect(dialog).toBeHidden();

  // Va con la cuenta
  await page.reload();
  await expect(tabs.locator('a', { hasText: 'Calendario' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Lo más popular' })).toBeHidden();
  await expect(tabs.locator('a', { hasText: 'Catálogo' })).toBeVisible();
});

/** Un panel público lo puede usar otra persona (ADR-200). */
test('copiar el panel público de otra persona', async ({ page, request }) => {
  const name = 'Panel ' + Date.now().toString(36);
  const headers = await memberHeaders(request);
  const created = await request.post('/api/v1/me/dashboards', { headers, data: { name } });
  const { id, ownerUsername, ownerDisplayName } = await created.json();
  const saved = await request.put('/api/v1/me/dashboards/' + id, {
    headers,
    data: {
      name,
      visibility: 'PUBLIC',
      widgets: [{ widget: 'NOW_PLAYING', config: {} }],
    },
  });
  expect(saved.ok()).toBeTruthy();

  await login(page, await registerVerified(request));
  // Se ve con mis datos, no con los de su dueño, y se puede cambiar (ADR-264)
  const asked = page.waitForRequest((r) => /widgets\/.*\/data\?.*mine=true/.test(r.url()));
  await page.goto('/d/' + id);
  await asked;
  await expect(page.getByRole('radio', { name: 'Con mis datos' })).toBeChecked();
  await expect(page.getByRole('button', { name: 'Guardar en mis dashboards' })).toBeVisible();
  await page.screenshot({ path: 'test-results/public-dashboard.png' });
  // Se valora desde el propio panel y la lista lo enseña y lo filtra por persona (ADR-262)
  await page
    .getByRole('group', { name: 'Tu valoración' })
    .getByRole('button', { name: '5 / 5' })
    .click();
  await expect(page.getByText('5 · 1 voto')).toBeVisible();
  await page.goto('/dashboards');
  await expect(page.locator('mat-card').filter({ hasText: name })).toContainText('1 voto');
  await page.getByRole('combobox', { name: 'Persona' }).click();
  await page.getByRole('option', { name: new RegExp(ownerDisplayName ?? ownerUsername) }).click();
  await expect(page.locator('mat-card').filter({ hasText: name })).toBeVisible();
  await page.screenshot({ path: 'test-results/shared-dashboards.png', fullPage: true });
  await page
    .locator('mat-card')
    .filter({ hasText: name })
    .getByRole('button', { name: 'Usar este dashboard' })
    .click();
  await page.waitForURL(/\/dashboards\/(?!.*shared)[0-9a-f-]{36}/);
  expect(page.url()).not.toContain(id);
  // Ya lo usa: en vez de copiarlo otra vez, abre su copia (ADR-263)
  const copy = page.url();
  await page.goto('/d/' + id);
  await page.getByRole('link', { name: 'Abrir mi copia' }).click();
  await page.waitForURL(copy);
  await page.goto('/dashboards');
  await expect(page.getByRole('button', { name: 'Borrar «' + name + '»' })).toHaveCount(1);
});

/** El balance del día se ve y se descarga (ADR-199). */
test('balance del día en compras y ventas', async ({ page, request }) => {
  const me = await registerVerified(request);
  await login(page, me);
  await page.goto('/ledger');
  await page.getByRole('button', { name: 'Registrar compra' }).click();
  const dialog = page.getByRole('dialog');
  // La ventana pone el cursor al terminar de abrirse: antes, lo escrito iría a parar a otro campo
  const what = dialog.getByRole('combobox', { name: 'Qué es' });
  await expect(what).toBeFocused();
  await what.fill('Caja del día');
  await what.press('Tab');
  await dialog.getByLabel('Pagado en total').fill('30');
  await dialog.getByRole('button', { name: 'Guardar' }).click();
  const report = page.locator('hc-ledger-report');
  await expect(report).toContainText('-30,00');
  const [file] = await Promise.all([
    page.waitForEvent('download'),
    report.getByRole('button', { name: 'Descargar' }).click(),
  ]);
  expect(file.suggestedFilename()).toMatch(/^balance-.*\.csv$/);
  await report.getByRole('option', { name: 'Ayer' }).click();
  await expect(report).toContainText('Nada comprado ni vendido');
});

/** ADR-375: en el ordenador llena la pantalla justa, sin desplazarse ni cortar nada. */
test('un dashboard llena la pantalla', async ({ page, request }) => {
  const me = await registerVerified(request);
  const headers = await memberHeaders(request, me);
  const name = 'Entera ' + Date.now().toString(36);
  const { id } = await (
    await request.post('/api/v1/me/dashboards', { headers, data: { name } })
  ).json();
  const widgets = ['NOTE', 'COLLECTION_SUMMARY', 'TRACKING_STATS', 'WISHLIST_TOP', 'GOALS'].map(
    (widget) => ({ widget, config: widget === 'NOTE' ? { text: 'Pendiente' } : {} }),
  );
  const data = { name, visibility: 'PRIVATE', widgets };
  await request.put('/api/v1/me/dashboards/' + id, { headers, data });
  await login(page, me);
  await page.goto('/d/' + id);
  await expect(page.locator('hc-widget-grid .widget')).toHaveCount(5);
  for (const [width, height] of [
    [1900, 950],
    [1440, 800],
    [2256, 1200],
  ]) {
    await page.setViewportSize({ width, height });
    await expect
      .poll(() =>
        page.evaluate(() => {
          const view = document.querySelector('main')!.parentElement!;
          const grid = document.querySelector('hc-widget-grid')!.getBoundingClientRect();
          const cut = [...document.querySelectorAll('.widget')].some(
            (w) => w.scrollHeight > w.clientHeight + 1,
          );
          const under = Math.round(view.getBoundingClientRect().bottom - grid.bottom);
          return {
            under: under >= 0 && under < 40,
            scroll: view.scrollHeight - view.clientHeight,
            cut,
          };
        }),
      )
      .toEqual({ under: true, scroll: 0, cut: false });
  }
});

/** ADR-370: cada bloque mide lo que tiene, no se pisan, y uno muy largo se recoge con «Ver más». */
test('un dashboard se ajusta a sus datos', async ({ page, request }) => {
  const me = await registerVerified(request);
  const headers = await memberHeaders(request, me);
  const name = 'A medida ' + Date.now().toString(36);
  const { id } = await (
    await request.post('/api/v1/me/dashboards', { headers, data: { name } })
  ).json();
  const note = (text: string) => ({ widget: 'NOTE', config: { text } });
  const saved = await request.put('/api/v1/me/dashboards/' + id, {
    headers,
    data: {
      name,
      visibility: 'PRIVATE',
      widgets: [
        note('Corta'),
        note('Una línea\n'.repeat(60)),
        { widget: 'COLLECTION_SUMMARY', config: {} },
        { widget: 'WISHLIST_TOP', config: { limit: 6 } },
        note('Otra'),
      ],
    },
  });
  expect(saved.ok(), await saved.text()).toBe(true);
  await login(page, me);
  await page.goto('/d/' + id);
  const blocks = page.locator('hc-widget-grid .widget');
  await expect(blocks).toHaveCount(5);
  const long = blocks.nth(1);
  const more = long.getByRole('button', { name: 'Ver más' });
  await expect(more).toBeVisible();
  const height = async () => Math.round((await long.boundingBox())!.height);
  expect(await height()).toBeLessThanOrEqual(600);

  const apart = async () => {
    const all = await blocks.evaluateAll((els) =>
      els.map((e) => e.getBoundingClientRect()).map((r) => [r.left, r.top, r.right, r.bottom]),
    );
    return all.every((a, i) =>
      all.slice(i + 1).every((b) => a[2] <= b[0] || b[2] <= a[0] || a[3] <= b[1] || b[3] <= a[1]),
    );
  };
  await expect.poll(apart).toBe(true);
  // Entre todos llenan el rectángulo: ni un hueco (ADR-373)
  const filled = () =>
    page.locator('hc-widget-grid').evaluate((grid) => {
      const box = grid.getBoundingClientRect();
      const used = [...grid.querySelectorAll('.widget')]
        .map((e) => e.getBoundingClientRect())
        .reduce((sum, r) => sum + (r.width + 16) * (r.height + 16), 0);
      return used / ((box.width + 16) * (box.height + 16));
    });
  for (const width of [1900, 1440, 1280]) {
    await page.setViewportSize({ width, height: 900 });
    await expect.poll(filled).toBeCloseTo(1, 2);
    await expect.poll(apart).toBe(true);
  }
  // Nadie elige tamaños: solo se despliega lo que no cabe
  await more.click();
  await expect(long.getByRole('button', { name: 'Ver menos' })).toBeVisible();
  await expect.poll(height).toBeGreaterThan(900);
  await expect.poll(apart).toBe(true);
  await expect.poll(filled).toBeCloseTo(1, 2);
  await page.goto('/dashboards/' + id);
  await expect(page.locator('.widget')).toHaveCount(5);
  await expect(page.getByRole('button', { name: 'Tamaño' })).toHaveCount(0);
});
