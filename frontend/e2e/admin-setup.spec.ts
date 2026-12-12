import AxeBuilder from '@axe-core/playwright';
import { expect, test } from '@playwright/test';
import { Account, login } from './support';

const ADMIN = process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test';

/**
 * Puesta en marcha (ADR-110): la administración ve lo que falta y las fuentes del catálogo con su
 * estado. No se pulsa la carga para no lanzar importaciones reales desde los E2E.
 */
test('puesta en marcha: lo que falta y las fuentes del catálogo', async ({ page }) => {
  await login(page, { email: ADMIN, username: '' } as Account);
  await page.goto('/admin/setup');
  await expect(page.getByRole('heading', { name: 'Puesta en marcha', level: 1 })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Lo que falta' })).toBeVisible();
  await expect(page.getByText('Cuenta de administración')).toBeVisible();
  const sources = page.locator('table.sources');
  await expect(sources).toContainText('IGDB');
  await expect(sources).toContainText('Pide clave');
  await expect(page.getByRole('button', { name: 'Hacer la carga inicial' })).toBeVisible();
  // El correo de prueba llega a la propia cuenta (en local, a Mailpit)
  await page.getByRole('button', { name: 'Enviar correo de prueba' }).click();
  await expect(page.getByRole('status').filter({ hasText: 'Enviado a ' + ADMIN })).toBeVisible();
  const axe = await new AxeBuilder({ page }).include('main').analyze();
  expect(axe.violations).toEqual([]);
  await page.screenshot({ path: 'test-results/admin-setup.png', fullPage: true });
});
