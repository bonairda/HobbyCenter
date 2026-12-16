import AxeBuilder from '@axe-core/playwright';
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

/** Fase 26 (ADR-105): una exportación de BoardGameGeek se reconoce y se importa. */
test('importar desde BoardGameGeek', async ({ page, request }) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto('/h/gaming/collection/import');
  const csv =
    'objectname,objectid,rating,numplays,own,fortrade,want,wanttobuy,prevowned,wishlist,wishlistpriority,comment\n' +
    `"${ITEM_TITLE}",1,9,4,1,0,0,0,0,0,,Desde BGG\n`;
  await page
    .locator('input[type=file]')
    .setInputFiles({ name: 'collection.csv', mimeType: 'text/csv', buffer: Buffer.from(csv) });
  await expect(page.getByText('Exportación de BoardGameGeek')).toBeVisible();
  await page.getByRole('button', { name: /Importar/ }).click();
  await expect(page.getByText(/1/).first()).toBeVisible();

  const auth = { Authorization: await token(request, account) };
  await expect
    .poll(
      async () =>
        (await (await request.get(`/api/v1/me/items/${ITEM_ID}`, { headers: auth })).json()).notes,
    )
    .toBe('Desde BGG');
});

/** Fase 26 (ADR-105): seleccionar varios items y cambiar su estado y un dato propio a la vez. */
test('edición en bloque de la colección', async ({ page, request }) => {
  const account = await registerVerified(request);
  const auth = { Authorization: await token(request, account) };
  const expansion = (
    await (
      await request.get('/api/v1/items', {
        headers: auth,
        params: { hobby: 'gaming', q: EXPANSION_TITLE },
      })
    ).json()
  ).content[0];
  await request.put(`/api/v1/me/items/${ITEM_ID}`, { headers: auth, data: { inCollection: true } });
  await request.put(`/api/v1/me/items/${expansion.id}`, {
    headers: auth,
    data: { inCollection: true },
  });

  await login(page, account);
  await page.goto('/h/gaming/collection');
  await page.getByRole('button', { name: 'Seleccionar' }).click();
  await page.getByRole('checkbox', { name: `Seleccionar ${ITEM_TITLE}` }).check();
  await page.getByRole('checkbox', { name: `Seleccionar ${EXPANSION_TITLE}` }).check();
  await expect(page.getByRole('toolbar')).toContainText('2 seleccionados');
  // La barra de edición en bloque también tiene que ser accesible (contraste incluido)
  const axe = await new AxeBuilder({ page }).include('hc-bulk-bar').analyze();
  expect(axe.violations).toEqual([]);

  await page.getByRole('toolbar').getByRole('button', { name: 'Cambiar' }).click();
  await page.getByRole('menuitem', { name: 'Estado' }).click();
  await page.getByRole('menuitem', { name: 'Completado' }).click();
  await expect(page.getByText('2 hechos')).toBeVisible();

  // Sigue en modo selección, sin nada marcado
  await expect(page.getByRole('toolbar')).toContainText('0 seleccionados');
  await page.getByRole('toolbar').getByRole('button', { name: 'Todos' }).click();
  await page.getByRole('toolbar').getByRole('button', { name: 'Cambiar' }).click();
  await page.getByRole('menuitem', { name: /Dato propio/ }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Aceptar' }).click();
  await page
    .getByRole('dialog')
    .getByLabel(/Valor de/)
    .fill('Estantería 3');
  await page.getByRole('dialog').getByRole('button', { name: 'Aceptar' }).click();
  await expect(page.getByText('2 hechos')).toBeVisible();
  await page.screenshot({ path: 'test-results/bulk.png', fullPage: true });

  await expect
    .poll(
      async () =>
        (await (await request.get(`/api/v1/me/items/${expansion.id}`, { headers: auth })).json())
          .customAttributes['Ubicación'],
    )
    .toBe('Estantería 3');
  const mine = await (
    await request.get(`/api/v1/me/items/${expansion.id}`, { headers: auth })
  ).json();
  expect(mine.trackingStatus).toBe('COMPLETED');
});
