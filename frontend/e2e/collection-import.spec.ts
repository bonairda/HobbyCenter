import { expect, test } from '@playwright/test';
import { login, memberHeaders, registerVerified } from './support';

/** Fase 24 (ADR-096): traer la colección desde un CSV, revisar las filas e importarlas. */
test('colección: importar un CSV con revisión de filas', async ({ page, request }) => {
  const title = process.env['E2E_ITEM_TITLE']!;
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto('/h/gaming/collection');
  // Con la colección vacía sale también en el centro
  await page.getByRole('main').getByRole('link', { name: 'Importar' }).first().click();
  await expect(page).toHaveURL(/\/h\/gaming\/collection\/import$/);

  const csv = `titulo;cantidad;estado;precio\n${title};2;bueno;12,50\nAlgo que no existe en ningún catálogo;1;;\n`;
  await page.getByLabel('Elegir archivo').setInputFiles({
    name: 'mi-coleccion.csv',
    mimeType: 'text/csv',
    buffer: Buffer.from(csv, 'utf-8'),
  });
  await expect(page.getByText('1 encontrado')).toBeVisible();
  await expect(page.getByText('No está en el catálogo.')).toBeVisible();
  await page.screenshot({ path: 'test-results/collection-import-review.png', fullPage: true });

  await page.getByRole('button', { name: 'Importar 1' }).click();
  await expect(page.getByRole('heading', { name: '1 item importado' })).toBeVisible();
  await page.getByRole('link', { name: 'Ver mi colección' }).click();
  await expect(page.getByText(title).first()).toBeVisible();
});

/** ADR-352: «Ahora no» queda en la cuenta, no en el navegador. */
test('importar: el aviso del inicio no vuelve a quien ha dicho que no', async ({
  page,
  request,
}) => {
  const account = await registerVerified(request);
  await login(page, account);
  const added = await request.put(`/api/v1/me/items/${process.env['E2E_ITEM_ID']}`, {
    headers: await memberHeaders(request, account),
    data: { inWishlist: true },
  });
  expect(added.ok()).toBeTruthy();
  const offer = page.getByRole('heading', { name: '¿Lo tienes ya apuntado en otra web?' });
  await page.goto('/h/gaming');
  await expect(offer).toBeVisible();
  const saved = page.waitForResponse((r) => r.url().endsWith('/import/dismiss') && r.ok());
  await page.getByRole('button', { name: 'Ahora no' }).click();
  await saved;
  await expect(offer).toBeHidden();
  const asked = page.waitForResponse((r) => r.url().includes('/import/pending'));
  await page.reload();
  expect(await (await asked).json()).toEqual([]);
  await expect(offer).toBeHidden();
});
