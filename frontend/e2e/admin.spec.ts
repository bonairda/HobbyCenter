import { expect, test } from '@playwright/test';
import { login } from './support';

/** Panel de administración (Fase 23). */
const ADMIN_EMAIL = process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test';

test.beforeEach(async ({ page }) => {
  await login(page, { email: ADMIN_EMAIL, username: '' });
});

test('panel: menú por áreas, migas de pan y buscador con Ctrl+K', async ({ page }) => {
  await page.goto('/admin');
  const menu = page.getByRole('navigation', { name: 'Administración' });
  for (const area of ['Catálogo', 'Comunidad', 'Personas', 'Configuración', 'Sistema']) {
    await expect(menu.getByRole('heading', { name: area })).toBeVisible();
  }
  await menu.getByRole('link', { name: 'Usuarios' }).click();
  await expect(page).toHaveURL(/\/admin\/users/);
  const crumbs = page.getByRole('navigation', { name: 'Estás en' });
  await expect(crumbs).toContainText('Personas');
  await expect(crumbs.getByRole('link', { name: 'Usuarios' })).toHaveAttribute(
    'aria-current',
    'page',
  );
  await page.screenshot({ path: 'test-results/admin-nav.png' });

  // Ctrl+K: buscar una pantalla y abrirla con el teclado
  await page.keyboard.press('Control+k');
  const box = page.getByRole('combobox', { name: 'Buscar pantallas, personas, items o tiendas' });
  await expect(box).toBeFocused();
  await box.fill('audit');
  await expect(page.getByRole('option', { name: /Auditoría/ })).toBeVisible();
  await page.screenshot({ path: 'test-results/admin-command.png' });
  await box.press('Enter');
  await expect(page).toHaveURL(/\/admin\/audit/);

  // Una persona por su usuario lleva a su búsqueda en Usuarios
  await page.keyboard.press('Control+k');
  await box.fill('e2eadmin');
  await page
    .getByRole('option', { name: /@e2eadmin/ })
    .first()
    .click();
  await expect(page).toHaveURL(/\/admin\/users\?q=e2eadmin/);
  await expect(page.getByRole('row', { name: /e2eadmin/ }).first()).toBeVisible();
});

test('panel en el móvil: el menú se abre con «Secciones»', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/admin');
  const menu = page.getByRole('navigation', { name: 'Administración' });
  await expect(menu).toBeHidden();
  await page.getByRole('button', { name: 'Secciones' }).click();
  await expect(menu).toBeVisible();
  await menu.getByRole('link', { name: 'Reportes' }).click();
  await expect(page).toHaveURL(/\/admin\/reports/);
  await expect(menu).toBeHidden();
  await page.screenshot({ path: 'test-results/admin-mobile.png' });
});
