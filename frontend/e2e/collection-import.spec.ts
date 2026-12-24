import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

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
  await page.getByLabel('Elegir archivo CSV').setInputFiles({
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
