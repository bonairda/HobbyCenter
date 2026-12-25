import { expect, test } from '@playwright/test';
import { login, memberHeaders, registerVerified } from './support';

/** Pestañas y bloques a gusto de cada persona (ADR-201). */
test('elegir las pestañas y los bloques del inicio de un hobby', async ({ page, request }) => {
  const me = await registerVerified(request);
  await login(page, me);
  await page.goto('/h/gaming');
  const tabs = page.locator('hc-hobby-tabs');
  await expect(tabs.locator('a', { hasText: 'Catálogo' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Lo más popular' })).toBeVisible();

  await page.getByRole('button', { name: 'Opciones del hobby' }).click();
  await page.getByRole('menuitem', { name: 'Personalizar' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByRole('checkbox', { name: 'Catálogo' }).uncheck();
  await dialog.getByRole('checkbox', { name: 'Lo más popular' }).uncheck();
  await dialog.getByRole('button', { name: 'Guardar' }).click();
  await expect(dialog).toBeHidden();
  await expect(tabs.locator('a', { hasText: 'Catálogo' })).toBeHidden();

  // Va con la cuenta
  await page.reload();
  await expect(tabs.locator('a', { hasText: 'Calendario' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Qué puedes registrar' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Lo más popular' })).toBeHidden();
  await expect(tabs.locator('a', { hasText: 'Catálogo' })).toBeHidden();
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
      widgets: [{ widget: 'NOW_PLAYING', w: 6, h: 2, config: {} }],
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

/** Cualquier bloque cabe en una fila, y se elige así en el editor (ADR-253). */
test('un bloque de un dashboard puede medir una fila', async ({ page, request }) => {
  const me = await registerVerified(request);
  const headers = await memberHeaders(request, me);
  const name = 'Bajo ' + Date.now().toString(36);
  const { id } = await (
    await request.post('/api/v1/me/dashboards', { headers, data: { name } })
  ).json();
  await request.put('/api/v1/me/dashboards/' + id, {
    headers,
    data: {
      name,
      visibility: 'PRIVATE',
      widgets: [{ widget: 'RECENTLY_ADDED', w: 6, h: 2, config: { limit: 6 } }],
    },
  });
  await login(page, me);
  await page.goto('/dashboards/' + id);
  await page.getByRole('button', { name: 'Tamaño' }).click();
  await page.locator('.size-menu').getByRole('button', { name: '1', exact: true }).last().click();
  await page.keyboard.press('Escape');
  await page.getByRole('button', { name: 'Guardar' }).click();
  await expect(page.getByText('Dashboard guardado')).toBeVisible();
  await page.goto('/d/' + id);
  expect((await page.locator('.widget').boundingBox())!.height).toBeLessThan(140);
});
