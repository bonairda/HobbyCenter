import { expect, test } from '@playwright/test';
import { login, memberHeaders, registerVerified } from './support';

test('borrar un dashboard desde la lista, sin editarlo', async ({ page, request }) => {
  const me = await registerVerified(request);
  const headers = await memberHeaders(request, me);
  for (const name of ['Se queda', 'Sobra'])
    await request.post('/api/v1/me/dashboards', { headers, data: { name } });
  await login(page, me);
  await page.goto('/dashboards');
  const remove = page.getByRole('button', { name: 'Borrar «Sobra»' });
  await remove.click();
  await page.getByRole('dialog').getByRole('button', { name: 'Cancelar' }).click();
  await expect(page.getByRole('dialog')).toBeHidden();
  await page.screenshot({ path: 'test-results/dashboard-delete.png' });
  await remove.click();
  await page.getByRole('dialog').getByRole('button', { name: 'Borrar' }).click();
  // Por el DOM: con el diálogo abierto, la página no está para `getByRole`
  await expect(page.locator('mat-card', { hasText: 'Sobra' })).toHaveCount(0);
  await page.reload();
  await expect(page.getByRole('link', { name: 'Se queda' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Sobra' })).toHaveCount(0);
});
