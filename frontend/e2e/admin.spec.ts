import { expect, test } from '@playwright/test';
import { login, newAccount, PASSWORD, registerVerified } from './support';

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

test('resumen: bandeja «Por hacer», estado del sistema y tendencias', async ({ page, request }) => {
  // Un enlace sospechoso de una cuenta nueva deja algo en la revisión preventiva
  const newbie = await registerVerified(request);
  const token = (
    await (
      await request.post('/api/v1/auth/login', {
        data: { identifier: newbie.email, password: PASSWORD },
      })
    ).json()
  ).accessToken;
  const auth = { Authorization: 'Bearer ' + token };
  const community = await (
    await request.post('/api/v1/communities', {
      headers: auth,
      data: { name: 'Resumen ' + newbie.username, visibility: 'PUBLIC' },
    })
  ).json();
  await request.post(`/api/v1/forums/${community.forums[0].id}/topics`, {
    headers: auth,
    data: { title: 'Mira esto', body: 'https://bit.ly/x-' + newbie.username },
  });

  await page.goto('/admin');
  const todo = page.getByRole('region', { name: 'Por hacer' });
  const preventive = todo.getByRole('listitem').filter({ hasText: 'Revisión preventiva' });
  await expect(preventive).toBeVisible();
  await expect(preventive).toContainText('Lo más antiguo espera desde');
  await expect(page.getByRole('heading', { name: 'Estado del sistema' })).toBeVisible();
  await expect(
    page.getByRole('heading', { name: /Tendencias de los últimos 30 días/ }),
  ).toBeVisible();
  await expect(page.getByText('Cuentas nuevas')).toBeVisible();
  await page.screenshot({ path: 'test-results/admin-overview.png', fullPage: true });

  await page
    .getByRole('region', { name: /Tendencias/ })
    .screenshot({ path: 'test-results/admin-trends.png' });
  await preventive.getByRole('link', { name: 'Atender: Revisión preventiva' }).click();
  await expect(page).toHaveURL(/\/admin\/reports\?origin=automatic/);
  await expect(page.getByRole('radio', { name: 'Revisión preventiva' })).toBeChecked();
});

test('tablas: ordenar, columnas, exportar y suspender varias cuentas a la vez', async ({
  page,
  request,
}) => {
  const tag = 'blk' + Date.now().toString(36);
  const a = await registerVerified(request, newAccount(tag + 'a'));
  const b = await registerVerified(request, newAccount(tag + 'b'));

  await page.goto(`/admin/users?q=${tag}`);
  const table = page.getByRole('table');
  await expect(table.getByRole('row')).toHaveCount(3);
  // Orden por email desde la cabecera, guardado en la URL
  await table.getByRole('button', { name: 'Email' }).click();
  await expect(page).toHaveURL(/sort=email,asc/);
  await expect(table.getByRole('row').nth(1)).toContainText(a.email);
  // Ocultar una columna
  await page.getByRole('button', { name: 'Columnas' }).click();
  await page.getByRole('checkbox', { name: 'Id' }).uncheck();
  await page.keyboard.press('Escape');
  await expect(table.getByRole('columnheader', { name: 'Id' })).toBeHidden();
  // Exportar CSV
  const download = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Exportar CSV' }).click();
  expect((await download).suggestedFilename()).toMatch(/^users-\d{4}-\d{2}-\d{2}\.csv$/);

  // Suspender las dos de golpe y reactivarlas
  await table.getByRole('checkbox', { name: 'Marcar todos los de esta página' }).check();
  await expect(page.getByText('2 marcados')).toBeVisible();
  await page.screenshot({ path: 'test-results/admin-table.png' });
  await page.getByRole('button', { name: 'Suspender' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Confirmar' }).click();
  await expect(page.getByText('2 hechos')).toBeVisible();
  await expect(table.getByText('Suspendida')).toHaveCount(2);
  await table.getByRole('checkbox', { name: 'Marcar @' + b.username }).check();
  await table.getByRole('checkbox', { name: 'Marcar @' + a.username }).check();
  await page.getByRole('button', { name: 'Reactivar' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Confirmar' }).click();
  await expect(table.getByText('Activa')).toHaveCount(2);
});
