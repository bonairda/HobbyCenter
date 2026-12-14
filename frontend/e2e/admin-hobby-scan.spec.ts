import { expect, test } from '@playwright/test';
import { Account, login } from './support';

const ADMIN = process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test';

/**
 * Al crear un hobby se pregunta si sus productos se pueden escanear (ADR-114). Sin marcarlo,
 * «Escanear» queda oculto en su menú y se puede volver a mostrar en la pestaña Menú.
 */
test('hobby nuevo: sin escaneo, «Escanear» sale oculto en su menú', async ({ page }) => {
  await login(page, { email: ADMIN, username: '' } as Account);
  await page.goto('/admin/hobbies');
  await page.getByRole('button', { name: 'Nuevo hobby' }).click();
  const slug = 'e2e-scan-' + Date.now().toString(36);
  await page.getByLabel('Identificador (slug)').fill(slug);
  await page.getByLabel('Nombre (es)').fill('Hobby sin escáner');
  await expect(
    page.getByRole('checkbox', { name: 'Sus productos se pueden escanear' }),
  ).not.toBeChecked();
  await page.getByRole('button', { name: 'Crear' }).click();
  await expect(page).toHaveURL(/\/admin\/hobbies\/[0-9a-f-]+/);

  await page.getByRole('tab', { name: 'Menú' }).click();
  const scan = page.locator('li', { hasText: '/h/:hobby/scan' });
  await expect(scan.getByRole('switch', { name: 'Visible en este hobby' })).not.toBeChecked();
  const catalog = page.locator('li', { hasText: '/h/:hobby/catalog ' });
  await expect(catalog.getByRole('switch', { name: 'Visible en este hobby' })).toBeChecked();

  // Es un borrador: se borra para no dejar un hobby por cada ejecución
  await page.getByRole('button', { name: 'Borrar' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Confirmar' }).click();
  await expect(page).toHaveURL(/\/admin\/hobbies$/);
});
